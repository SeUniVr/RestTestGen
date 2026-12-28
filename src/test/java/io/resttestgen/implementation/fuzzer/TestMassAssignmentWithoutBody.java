package io.resttestgen.implementation.fuzzer;

import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.helper.CrudGroup;
import io.resttestgen.core.openapi.OpenApi;
import io.resttestgen.core.testing.TestSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Read-only parameters are only injected in bodies: operations without body are not tested.
 */
@Timeout(60)
public class TestMassAssignmentWithoutBody {

    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private HttpServer server;
    private OpenApi openApi;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = "{\"id\": 7, \"name\": \"a\", \"status\": \"new\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("mass-assignment")).getOpenAPI();
        openApi.getServers().clear();
        openApi.addServer(new URL("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort()));
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void testWithoutBodies() {
        assertTrue(generate("session").isEmpty());
        assertEquals(List.of(), requests);
    }

    /**
     * The create operation has no body, but it is still used to test the update.
     */
    @Test
    public void testUpdateWithBody() {
        List<TestSequence> sequences = generate("cart");
        assertFalse(sequences.isEmpty());
        assertTrue(sequences.stream().allMatch(s -> s.getTags().contains("update-injection")));
        assertTrue(requests.stream().anyMatch(r -> r.startsWith("PUT") && r.contains("\"status\"")), requests.toString());
    }

    private List<TestSequence> generate(String resourceType) {
        MassAssignmentFuzzer fuzzer = new MassAssignmentFuzzer(new CrudGroup(Environment.getInstance().getOpenAPI(), resourceType, false));
        assertTrue(fuzzer.isApplicable());
        return fuzzer.generateTestSequences();
    }
}
