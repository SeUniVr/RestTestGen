package io.resttestgen.boot;

import com.sun.net.httpserver.HttpServer;
import io.resttestgen.core.Environment;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import okhttp3.Request;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Authentication commands print the parameter to add to each request. If they fail, requests are sent without it.
 */
public class TestAuthentication {

    @TempDir
    private Path directory;

    private HttpServer server;
    private ApiUnderTest api;

    // Last request received by the server
    private String query;
    private String authorization;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            query = exchange.getRequestURI().getRawQuery();
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        api = ApiUnderTest.loadApiFromFile("bookstore");
        api.setHost("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void testHeader() throws IOException {
        authenticateWith("{\"name\": \"Authorization\", \"value\": \"Bearer a+b\", \"in\": \"header\", \"duration\": 600}");
        run();
        run();
        assertEquals("Bearer a+b", authorization);
        assertNull(query);
        assertEquals(1, countExecutions());
    }

    @Test
    public void testQuery() throws IOException {
        authenticateWith("{\"name\": \"key\", \"value\": \"a+b&c d\", \"in\": \"query\", \"duration\": 600}");
        run();
        assertNull(authorization);
        assertEquals("key=a%2Bb%26c%20d", query);
    }

    @Test
    public void testRequestVariants() throws IOException {
        authenticateWith("{\"name\": \"Authorization\", \"value\": \"valid\", \"in\": \"header\", \"duration\": 600}");
        RequestManager requestManager = new RequestManager(getBooks());
        assertEquals("valid", requestManager.buildRequest().header("Authorization"));
        assertEquals("other", requestManager.buildRequest("other").header("Authorization"));
        for (Request request : List.of(requestManager.buildRequestDroppingAuth(), requestManager.buildRequestAsFuzzed())) {
            assertNull(request.header("Authorization"));
        }
    }

    @Test
    public void testExpiration() throws IOException, InterruptedException {
        authenticateWith("{\"name\": \"Authorization\", \"value\": \"first\", \"in\": \"header\", \"duration\": 5}");
        run();
        assertEquals("first", authorization);
        write("{\"name\": \"Authorization\", \"value\": \"second\", \"in\": \"header\", \"duration\": 600}");
        for (int i = 0; i < 100 && "first".equals(authorization); i++) {
            Thread.sleep(200);
            run();
        }
        assertEquals("second", authorization);
        assertEquals(2, countExecutions());
    }

    @Test
    public void testNumbers() throws IOException {
        authenticateWith("{\"name\": \"Authorization\", \"value\": 12345678901, \"in\": \"header\", \"duration\": \"600\"}");
        run();
        assertEquals("12345678901", authorization);
        assertEquals(600, api.getDefaultAuthenticationInfo().getDuration());
    }

    @Test
    public void testInvalidOutputs() throws IOException {
        for (String output : List.of("", "null", "error", "[]", "{}",
                "{\"name\": \"Authorization\", \"value\": \"a\", \"in\": \"header\"}",
                "{\"name\": null, \"value\": \"a\", \"in\": \"header\", \"duration\": 600}",
                "{\"name\": \"Authorization\", \"value\": null, \"in\": \"header\", \"duration\": 600}",
                "{\"name\": \"Authorization\", \"value\": \"a\", \"in\": \"header\", \"duration\": \"long\"}",
                "{\"name\": \"Authorization\", \"value\": \"a\", \"in\": \"header\", \"duration\": null}",
                "{\"name\": \"Authorization\", \"value\": \"a\", \"in\": \"nowhere\", \"duration\": 600}")) {
            authenticateWith(output);
            assertFalse(api.getDefaultAuthenticationInfo().authenticate(), output);
            assertFalse(api.getDefaultAuthenticationInfo().isAuthenticated(), output);
            assertSentWithoutAuthentication(output);
        }
    }

    @Test
    public void testInvalidCommands() {
        for (String command : new String[]{null, "", " ", "/not/a/command", "cat " + directory.resolve("missing.json")}) {
            api.addAuthenticationCommand("default", command);
            Starter.initEnvironment(api);
            assertSentWithoutAuthentication(command);
        }
    }

    @Test
    public void testQuotedArguments() throws IOException {
        assertArrayEquals(new String[]{"python3", "auth.py", "Mario Rossi", "a b", "", "c"},
                AuthenticationInfo.splitCommand(" python3 auth.py  \"Mario Rossi\" 'a b'\t\"\" c "));
        assertArrayEquals(new String[]{"it's", "a \"b\" c"}, AuthenticationInfo.splitCommand("\"it's\" 'a \"b\" c'"));

        // As before: quotes in the middle of an argument, or not closed
        for (String command : List.of("python3 auth.py admin", "a --data={\"a\":1} b", "sh /home/o'brien/auth.sh it's",
                "a \"b c", "a 'b'c d", "C:\\auth\\auth.exe x")) {
            assertArrayEquals(command.split(" "), AuthenticationInfo.splitCommand(command), command);
        }

        Path script = Files.createDirectory(directory.resolve("with spaces")).resolve("auth.sh");
        Files.writeString(script, "printf '{\"name\": \"Authorization\", \"value\": \"%s\", \"in\": \"header\", \"duration\": 600}' \"$1\"\n");
        api.addAuthenticationCommand("default", "sh \"" + script + "\" 'Mario Rossi'");
        Starter.initEnvironment(api);
        run();
        assertEquals("Mario Rossi", authorization);
    }

    @Test
    public void testDefaultCommand() {
        assertNull(api.getDefaultAuthenticationInfo());
        api.addAuthenticationCommand("admin", "a");
        api.addAuthenticationCommand("user", "b");
        assertEquals("a", api.getDefaultAuthenticationInfo().getCommand());
        api.addAuthenticationCommand("default", "c");
        assertEquals("c", api.getDefaultAuthenticationInfo().getCommand());
        api.removeAuthenticationCommand("default");
        assertEquals("a", api.getDefaultAuthenticationInfo().getCommand());
    }

    /**
     * The authentication is that of the API under test, also after testing another API.
     */
    @Test
    public void testAnotherApi() throws IOException {
        authenticateWith("{\"name\": \"Authorization\", \"value\": \"valid\", \"in\": \"header\", \"duration\": 600}");
        run();
        assertEquals("valid", authorization);
        api.removeAuthenticationCommand("default");
        Starter.initEnvironment(api);
        assertSentWithoutAuthentication("other API");
    }

    /**
     * Uses a command that prints the given output, and counts its executions.
     */
    private void authenticateWith(String output) throws IOException {
        write(output);
        Files.writeString(directory.resolve("auth.sh"),
                "echo >> " + directory.resolve("executions") + "\ncat " + directory.resolve("output.json") + "\n");
        api.addAuthenticationCommand("default", "sh " + directory.resolve("auth.sh"));
        Starter.initEnvironment(api);
    }

    private void write(String output) throws IOException {
        Files.writeString(directory.resolve("output.json"), output);
    }

    private long countExecutions() throws IOException {
        return Files.readAllLines(directory.resolve("executions")).size();
    }

    private void assertSentWithoutAuthentication(String message) {
        authorization = null;
        assertEquals(204, run().getResponseStatusCode().getCode(), message);
        assertNull(authorization, message);
        assertNull(query, message);
    }

    private static Operation getBooks() {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getEndpoint().equals("/books")).findFirst().orElseThrow().deepClone();
    }

    private static TestInteraction run() {
        TestSequence sequence = new TestSequence();
        sequence.append(new TestInteraction(getBooks()));
        TestRunner.getInstance().run(sequence);
        return sequence.getFirst();
    }
}
