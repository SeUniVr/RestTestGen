package io.resttestgen.core.testing;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.HttpStatusCode;
import io.resttestgen.core.datatype.rule.RequiresRule;
import io.resttestgen.core.helper.CrudGroup;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.implementation.fuzzer.MassAssignmentFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.strategy.NominalAndIntensificationStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Requests are replayed after invalid status codes, waiting for the time requested by the server, and after
 * connection errors, only if safe. They are not after timeouts.
 */
@Timeout(60)
public class TestRetries {

    private static final HttpStatusCode TOO_MANY_REQUESTS = new HttpStatusCode(429);
    private static final HttpStatusCode UNAVAILABLE = new HttpStatusCode(503);
    private static final long MILLIS_IN_SECOND = 30;
    private static final int TIMEOUT = 11;

    private final List<Long> requestTimes = Collections.synchronizedList(new ArrayList<>());
    private TestRunner runner;
    private HttpServer server;
    private ExecutorService executor;
    private Operation operation;

    // Behavior of the server: number of invalid responses, their status code and header
    private int invalidResponses;
    private int invalidStatusCode;
    private String retryAfter;
    private int hangs;
    private int interruptions;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();

        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("values-in-description"));
        environment.getOpenAPI().getServers().clear();
        environment.getOpenAPI().addServer(new URL("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort()));
        operation = environment.getOpenAPI().getOperations().iterator().next();
        runner = TestRunner.getInstance();
        runner.setMillisInSecond(MILLIS_IN_SECOND);
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
        executor.shutdownNow();
        runner.setMillisInSecond(1000);
        runner.addInvalidStatusCode(TOO_MANY_REQUESTS);
        runner.removeInvalidStatusCode(UNAVAILABLE);
    }

    private void handle(HttpExchange exchange) throws IOException {
        requestTimes.add(System.nanoTime());

        // Do not answer before the timeout
        if (requestTimes.size() <= hangs) {
            try {
                Thread.sleep(TIMEOUT * MILLIS_IN_SECOND * 3);
            } catch (InterruptedException ignored) {}
        }

        // Close the connection without a response
        if (requestTimes.size() <= interruptions) {
            exchange.close();
            return;
        }
        boolean isInvalid = requestTimes.size() <= invalidResponses;
        if (isInvalid && retryAfter != null) {
            exchange.getResponseHeaders().add("Retry-After", retryAfter);
        }
        exchange.sendResponseHeaders(isInvalid ? invalidStatusCode : 200, -1);
        exchange.close();
    }

    @Test
    public void testRetryAfterFormats() {
        assertEquals(Optional.of(3L), TestRunner.getRetryAfter("Date: x\nRetry-After: 3\nServer: y\n"));
        assertEquals(Optional.of(3L), TestRunner.getRetryAfter("retry-after: 3\n"));
        assertEquals(Optional.of(0L), TestRunner.getRetryAfter("retry-after: 0\n"));
        assertEquals(Optional.of(60L), TestRunner.getRetryAfter("Retry-After: 99999999999999999999\n"));
        assertEquals(Optional.empty(), TestRunner.getRetryAfter("X-Retry-After: 3\n"));
        assertEquals(Optional.empty(), TestRunner.getRetryAfter("Retry-After: soon\n"));
        assertEquals(Optional.empty(), TestRunner.getRetryAfter(""));

        long seconds = TestRunner.getRetryAfter("Retry-After: " + DateTimeFormatter.RFC_1123_DATE_TIME
                .format(ZonedDateTime.now(ZoneOffset.UTC).plusSeconds(30)) + "\n").orElseThrow();
        assertTrue(seconds >= 28 && seconds <= 30, "" + seconds);
        assertEquals(Optional.of(0L), TestRunner.getRetryAfter("Retry-After: Wed, 21 Oct 2015 07:28:00 GMT\n"));
    }

    @Test
    public void testWaits() {
        assertWaits("3", 2, 3, 3);
        assertWaits(null, 3, 1, 2, 4);

        // No longer than the maximum
        assertWaits("3600", 1, 60);
    }

    @Test
    public void testMaximumAttempts() {
        TestInteraction interaction = run(429, "0", 100);
        assertEquals(10, requestTimes.size());
        assertEquals(TOO_MANY_REQUESTS, interaction.getResponseStatusCode());
    }

    @Test
    public void testOtherStatusCodes() {
        assertEquals(UNAVAILABLE, run(503, null, 1).getResponseStatusCode());
        assertEquals(1, requestTimes.size());

        runner.addInvalidStatusCode(UNAVAILABLE);
        runner.removeInvalidStatusCode(TOO_MANY_REQUESTS);
        assertEquals(new HttpStatusCode(200), run(503, null, 1).getResponseStatusCode());
        assertEquals(2, requestTimes.size());
        assertEquals(TOO_MANY_REQUESTS, run(429, null, 1).getResponseStatusCode());
        assertEquals(1, requestTimes.size());
    }

    @Test
    public void testNoReplayAfterTimeout() {
        for (HttpMethod method : new HttpMethod[]{HttpMethod.GET, HttpMethod.PUT, HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE}) {
            assertEquals(TestStatus.ERROR, runWithHangs(method, 1).getTestStatus());
            assertEquals(1, requestTimes.size(), method.toString());
        }
    }

    /**
     * The first replay is immediate, the second one is not.
     */
    @Test
    public void testInterruptedConnection() {
        runner.setMillisInSecond(200);
        for (HttpMethod method : new HttpMethod[]{HttpMethod.GET, HttpMethod.PUT}) {
            interruptions = 2;
            assertEquals(TestStatus.EXECUTED, runWithHangs(method, 0).getTestStatus());
            assertEquals(3, requestTimes.size());
            assertTrue(requestTimes.get(1) - requestTimes.get(0) < 300_000_000L);
            assertTrue(requestTimes.get(2) - requestTimes.get(1) >= 800_000_000L);

            // The HTTP client could also repeat requests by itself, on a connection used before
            interruptions = 100;
            int previous = TestRunner.globalTestSequenceForDebug.size();
            assertEquals(TestStatus.ERROR, runWithHangs(method, 0).getTestStatus());
            assertEquals(3, TestRunner.globalTestSequenceForDebug.size() - previous);
        }
        interruptions = 1;
        assertEquals(TestStatus.ERROR, runWithHangs(HttpMethod.POST, 0).getTestStatus());
        assertEquals(1, requestTimes.size());
    }

    @Test
    public void testConnectionRefused() {
        server.stop(0);
        for (HttpMethod method : new HttpMethod[]{HttpMethod.GET, HttpMethod.POST, HttpMethod.DELETE}) {
            int previous = TestRunner.globalTestSequenceForDebug.size();
            assertEquals(TestStatus.ERROR, runWithHangs(method, 0).getTestStatus());
            assertEquals(3, TestRunner.globalTestSequenceForDebug.size() - previous, method.toString());
        }
    }

    @Test
    public void testUsersOfInteractionsWithoutResponse() throws Exception {
        server.stop(0);
        runner.setMillisInSecond(1);
        assertDoesNotThrow(() -> new NominalAndIntensificationStrategy().start());

        TestSequence sequence = new NominalFuzzer(operation).generateTestSequences(1).get(0);
        assertTrue(new RequiresRule("singleQuotes", "doubleQuotes")
                .performFineValidationRoutine(sequence, new HashSet<>()).isEmpty());

        // The expected exception is the one that is handled by the fuzzer
        Method fuzzUntilSuccessful = MassAssignmentFuzzer.class.getDeclaredMethod("fuzzUntilSuccessful", Operation.class, Object.class);
        fuzzUntilSuccessful.setAccessible(true);
        Throwable cause = assertThrows(InvocationTargetException.class, () -> fuzzUntilSuccessful.invoke(
                new MassAssignmentFuzzer(new CrudGroup(Environment.getInstance().getOpenAPI(), "item", false)), operation, null)).getCause();
        assertEquals(RuntimeException.class, cause.getClass());
    }

    private TestInteraction runWithHangs(HttpMethod method, int hangs) {
        requestTimes.clear();
        invalidResponses = 0;
        this.hangs = hangs;
        TestSequence sequence = new NominalFuzzer(operation).generateTestSequences(1).get(0);
        sequence.getFirst().getFuzzedOperation().setMethod(method);
        runner.run(sequence);
        return sequence.getFirst();
    }

    private void assertWaits(String retryAfter, int invalidResponses, long... seconds) {
        assertEquals(new HttpStatusCode(200), run(429, retryAfter, invalidResponses).getResponseStatusCode());
        assertEquals(seconds.length + 1, requestTimes.size());
        for (int i = 0; i < seconds.length; i++) {
            double waited = (requestTimes.get(i + 1) - requestTimes.get(i)) / 1e6 / MILLIS_IN_SECOND;
            assertTrue(waited >= seconds[i] * 0.95 && waited < seconds[i] + 20, waited + " instead of " + seconds[i]);
        }
    }

    private TestInteraction run(int statusCode, String retryAfter, int invalidResponses) {
        requestTimes.clear();
        this.invalidStatusCode = statusCode;
        this.retryAfter = retryAfter;
        this.invalidResponses = invalidResponses;
        this.hangs = 0;
        TestSequence sequence = new NominalFuzzer(operation).generateTestSequences(1).get(0);
        runner.run(sequence);
        return sequence.getFirst();
    }
}
