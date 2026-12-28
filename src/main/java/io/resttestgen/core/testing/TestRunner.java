package io.resttestgen.core.testing;

import io.resttestgen.boot.AuthenticationInfo;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.HttpStatusCode;
import io.resttestgen.core.helper.MultipartRequestBody;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.testing.coverage.CoverageManager;
import io.resttestgen.implementation.interactionprocessor.*;
import okhttp3.Call;
import okhttp3.EventListener;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.Buffer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Executes a test sequence by issuing all the requests of the test interactions composing the test sequence.
 */
public class TestRunner {


    public static final TestSequence globalTestSequenceForDebug = new TestSequence();

    private static final Logger logger = LogManager.getLogger(TestRunner.class);

    private static TestRunner instance = null;
    private OkHttpClient client;
    private final List<InteractionProcessor> interactionProcessors = new LinkedList<>();
    private final Set<HttpStatusCode> invalidStatusCodes = new HashSet<>();
    private static final int MAX_ATTEMPTS = 10;
    private static final int TIMEOUT = 11; // Seconds
    private static final long MAX_DELAY = 60; // Seconds
    private static final Pattern RETRY_AFTER = Pattern.compile("(?im)^retry-after:[ \\t]*(.*?)[ \\t]*$");
    private static final int MAX_REPLAYS_AFTER_ERROR = 2;
    private static final int DELAY_AFTER_ERROR = 2; // Seconds, multiplied by the number of errors
    private long millisInSecond = 1000;

    // Methods that can be repeated also if the server received the request
    private static final Set<HttpMethod> REPEATABLE_METHODS = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.PUT);

    // Without a response, the server could have processed the request, if sent
    private enum Outcome { EXECUTED, NOT_SENT, INTERRUPTED, TIMED_OUT }

    // Marks the requests that have been sent, at least partially
    private static final EventListener SENT_REQUESTS_MARKER = new EventListener() {
        @Override
        public void requestHeadersStart(Call call) {
            AtomicBoolean isSent = call.request().tag(AtomicBoolean.class);
            if (isSent != null) {
                isSent.set(true);
            }
        }
    };
    private AuthenticationInfo authenticationInfo = Environment.getInstance().getApiUnderTest().getDefaultAuthenticationInfo();
    private final CoverageManager coverage = new CoverageManager();

    /**
     * Constructor in which response processors are initialized and invalid status codes are defined. An invalid status
     * code is a status code that suggests a replay of the test interaction is required. Method is private to prevent
     * external initializations.
     */
    private TestRunner() {
        OkHttpClient client1;
        try {
            SSLContext sslContext = SSLContext.getInstance("SSL");
            X509TrustManager TRUST_ALL_CERTS = new X509TrustManager() {
                @Override
                public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) {
                }

                @Override
                public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[]{};
                }
            };
            sslContext.init(null, new TrustManager[]{TRUST_ALL_CERTS}, new java.security.SecureRandom());

            client1 = new OkHttpClient.Builder()
                    .hostnameVerifier((hostname, session) -> true)
                    .sslSocketFactory(sslContext.getSocketFactory(), TRUST_ALL_CERTS)
                    .connectTimeout(TIMEOUT, TimeUnit.SECONDS)
                    .writeTimeout(TIMEOUT, TimeUnit.SECONDS)
                    .readTimeout(TIMEOUT, TimeUnit.SECONDS)
                    .build();

        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            client1 = new OkHttpClient();
            logger.warn("Could not instantiate OkHttp client to accept self-signed certificates. Using default client.");
        }
        client = client1.newBuilder().eventListener(SENT_REQUESTS_MARKER).build();
        addInteractionProcessor(new JsonParserInteractionProcessor());
        addInteractionProcessor(new RequestDictionaryInteractionProcessor());
        addInteractionProcessor(new ResponseDictionaryInteractionProcessor());
        addInteractionProcessor(new GraphInteractionProcessor());
        addInteractionProcessor(new ExperienceUpdaterInteractionProcessor());
        addInvalidStatusCode(new HttpStatusCode(429));
    }

    /**
     * Singleton instance management.
     * @return the TestRunner instance.
     */
    public static TestRunner getInstance() {
        if (instance == null) {
            instance = new TestRunner();
        }
        return instance;
    }

    /**
     * Discards the instance, that holds the authentication, the coverage and the graph of the current environment.
     */
    public static void reset() {
        instance = null;
        globalTestSequenceForDebug.clear();
    }

    /**
     * Runs a test sequence.
     * @param testSequence test sequence to run.
     */
    public void run(TestSequence testSequence) {
        testSequence.forEach(this::tryTestInteractionExecution);
    }

    /**
     * Try to execute a test interaction with the API. Execution is retried in the case the server returned an invalid
     * status code (e.g., 429 too many requests), for a maximum number of attempts. Re-executions are delayed according
     * to the "Retry-After" header of the response or, if missing, by 1 second, doubled at each attempt. Without a
     * response, execution is retried fewer times, and only if repeating the request is safe. It is not after a
     * timeout: the server would probably not answer in time again.
     * @param testInteraction the test interaction to execute.
     */
    private void tryTestInteractionExecution(TestInteraction testInteraction) {

        long defaultDelay = 1;
        int errors = 0;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {

            // Resets the information about the HTTP request and response (they could be filled with data from a
            // previous execution)
            testInteraction.reset();

            // Execute test interaction
            Outcome outcome = executeTestInteraction(testInteraction);

            // Without a response, do not repeat requests that could have been processed
            if (testInteraction.getTestStatus() != TestStatus.EXECUTED) {
                errors++;
                if (attempt == MAX_ATTEMPTS || errors > MAX_REPLAYS_AFTER_ERROR || outcome == Outcome.TIMED_OUT ||
                        (outcome == Outcome.INTERRUPTED && !REPEATABLE_METHODS.contains(testInteraction.getRequestMethod())) ||
                        isTimeOver()) {
                    break;
                }

                // The first time, the server probably closed an old connection: do not wait
                long delay = outcome == Outcome.INTERRUPTED && errors == 1 ? 0 : DELAY_AFTER_ERROR * errors;
                logger.warn("The request will be replayed in {} seconds.", delay);
                if (!sleep(delay)) {
                    break;
                }
                continue;
            }

            if (!invalidStatusCodes.contains(testInteraction.getResponseStatusCode())) {
                break;
            }
            if (attempt == MAX_ATTEMPTS) {
                logger.warn("Execution of test interaction aborted after " + MAX_ATTEMPTS + " attempts.");
                break;
            }

            if (isTimeOver()) {
                break;
            }

            long delay = Math.min(getRetryAfter(testInteraction.getResponseHeaders()).orElse(defaultDelay), MAX_DELAY);
            defaultDelay *= 2;
            logger.warn("Status code {} detected. The request will be replayed in {} seconds. (Attempt {}/" + MAX_ATTEMPTS + ")",
                    testInteraction.getResponseStatusCode(), delay, attempt);
            if (!sleep(delay)) {
                break;
            }
        }

        // Process response if the interaction could be executed correctly
        processInteraction(testInteraction);
    }

    private static boolean isTimeOver() {
        return Environment.getInstance().getTimeBudget().isOver();
    }

    /**
     * Reads the "Retry-After" header, that contains a number of seconds or a date.
     * @return the seconds to wait, empty if the header is missing or not valid.
     */
    static Optional<Long> getRetryAfter(String headers) {

        // Look for the header
        Matcher matcher = RETRY_AFTER.matcher(headers);
        if (!matcher.find()) {
            return Optional.empty();
        }

        // Number of seconds
        String value = matcher.group(1);
        if (value.matches("\\d+")) {
            return Optional.of(value.length() > 9 ? MAX_DELAY : Long.parseLong(value));
        }

        // Date
        try {
            ZonedDateTime date = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME);

            // Round up, to not replay the request too early
            long millis = Duration.between(ZonedDateTime.now(date.getZone()), date).toMillis();
            return Optional.of(Math.max(0, (millis + 999) / 1000));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    /**
     * Waits for the given number of seconds.
     * @return false if the wait was interrupted, true otherwise.
     */
    private boolean sleep(long seconds) {
        try {
            Thread.sleep(seconds * millisInSecond);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Makes the waits and the timeouts shorter, for tests.
     */
    void setMillisInSecond(long millisInSecond) {
        this.millisInSecond = millisInSecond;
        Duration timeout = Duration.ofMillis(TIMEOUT * millisInSecond);
        client = client.newBuilder().connectTimeout(timeout).writeTimeout(timeout).readTimeout(timeout).build();
    }

    /**
     * Executes a test interaction and fills the attributes with information about the performed request and the
     * received response.
     * @param testInteraction the test interaction to execute.
     * @return how the execution ended.
     */
    private Outcome executeTestInteraction(TestInteraction testInteraction) {

        // Build request with RequestManager
        RequestManager requestManager = new RequestManager(testInteraction.getFuzzedOperation());
        requestManager.setAuthenticationInfo(authenticationInfo);
        AtomicBoolean isSent = new AtomicBoolean();
        Request request = requestManager.buildRequest().newBuilder().tag(AtomicBoolean.class, isSent).build();

        // Update test interaction with request info
        String requestBody = null;
        try {
            if (request.body() instanceof MultipartBody) {
                requestBody = MultipartRequestBody.toText((MultipartBody) request.body());
            } else if (request.body() != null) {
                final Buffer buffer = new Buffer();
                request.body().writeTo(buffer);
                requestBody = MultipartRequestBody.decode(buffer.readByteArray());
            }
        } catch (IOException ignored) {}

        testInteraction.setRequestInfo(HttpMethod.getMethod(request.method()), request.url().toString(),
                request.headers().toString(), requestBody);

        // Update test interaction with response info
        Call call = this.client.newCall(request);
        Outcome outcome;
        try {
            Response response = call.execute();
            String responseBody = response.body() != null ? response.body().string() : "";
            testInteraction.setResponseInfo(response.protocol().toString(), new HttpStatusCode(response.code()),
                    response.headers().toString(), responseBody,
                    new Timestamp(response.sentRequestAtMillis()),
                    new Timestamp(response.receivedResponseAtMillis()));
            testInteraction.setTestStatus(TestStatus.EXECUTED);
            coverage.updateAllCoverage(testInteraction);
            logger.info("Executed test interaction: {} [{}]", testInteraction.getFuzzedOperation(), testInteraction.getResponseStatusCode());
            outcome = Outcome.EXECUTED;
        } catch (IOException e) {
            logger.warn("Request execution failed: connectivity problem or timeout.");
            call.cancel();
            testInteraction.setTestStatus(TestStatus.ERROR);
            if (!isSent.get()) {
                outcome = Outcome.NOT_SENT;
            } else if (e instanceof SocketTimeoutException) {
                outcome = Outcome.TIMED_OUT;
            } else {
                outcome = Outcome.INTERRUPTED;
            }
        }

        // Append executed interaction to global test sequence for debug
        globalTestSequenceForDebug.append(testInteraction);
        return outcome;
    }

    /**
     * Process interaction with interaction processors, only with compatible interaction processors.
     * @param testInteraction the test interaction to process.
     */
    private void processInteraction(TestInteraction testInteraction) {
        interactionProcessors.stream()
                .filter(ip -> ip.canProcess(testInteraction))
                .forEachOrdered(ip -> ip.process(testInteraction));
    }

    public void addInteractionProcessor(InteractionProcessor interactionProcessor) {
        interactionProcessors.add(interactionProcessor);
    }

    public void removeInteractionProcessor(InteractionProcessor interactionProcessor) {
        interactionProcessors.remove(interactionProcessor);
    }

    public List<InteractionProcessor> getInteractionProcessors() {
        return Collections.unmodifiableList(interactionProcessors);
    }

    public List<InteractionProcessor> getInteractionProcessorsByType(Class<? extends InteractionProcessor> responseProcessorClass) {
        return interactionProcessors.stream().filter(responseProcessorClass::isInstance).collect(Collectors.toList());
    }

    public void addInvalidStatusCode(HttpStatusCode statusCode) {
        invalidStatusCodes.add(statusCode);
    }

    public void removeInvalidStatusCode(HttpStatusCode statusCode) {
        invalidStatusCodes.remove(statusCode);
    }

    public void setAuthenticationInfo(AuthenticationInfo authenticationInfo) {
        this.authenticationInfo = authenticationInfo;
    }

    public CoverageManager getCoverage(){
        return this.coverage;
    }
}
