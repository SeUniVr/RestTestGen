package io.resttestgen.core.helper;

import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The body of DELETE operations is sent, if declared in the specification.
 */
public class TestDeleteBody {

    private HttpServer server;

    // Last request received by the server
    private String method;
    private String contentType;
    private String body;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            method = exchange.getRequestMethod();
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            body = new String(exchange.getRequestBody().readAllBytes());
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();

        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("delete-body"));
        environment.getOpenAPI().getServers().clear();
        environment.getOpenAPI().addServer(new URL("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort()));
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void testJsonBody() {
        TestInteraction interaction = run(HttpMethod.DELETE, "/albums");
        assertReceived("DELETE", "application/json; charset=utf-8", "{\"ids\": \"a\"}");
        assertEquals(body, interaction.getRequestBody());
    }

    @Test
    public void testFormBody() {
        run(HttpMethod.DELETE, "/tracks");
        assertReceived("DELETE", "application/x-www-form-urlencoded; charset=utf-8", "ids=a");
    }

    @Test
    public void testWithoutBody() {
        assertEquals("", run(HttpMethod.DELETE, "/shows").getRequestBody());
        assertReceived("DELETE", null, "");
    }

    @Test
    public void testGetBodyNotSent() {
        assertNull(run(HttpMethod.GET, "/shows").getRequestBody());
        assertReceived("GET", null, "");
    }

    private void assertReceived(String method, String contentType, String body) {
        assertEquals(method, this.method);
        assertEquals(contentType, this.contentType);
        assertEquals(body, this.body);
    }

    private static TestInteraction run(HttpMethod method, String endpoint) {
        Operation operation = Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getMethod() == method && o.getEndpoint().equals(endpoint)).findFirst().orElseThrow().deepClone();
        operation.getLeaves().forEach(l -> l.setValueManually("a"));
        TestSequence sequence = new TestSequence();
        sequence.append(new TestInteraction(operation));
        TestRunner.getInstance().run(sequence);
        return sequence.getFirst();
    }
}
