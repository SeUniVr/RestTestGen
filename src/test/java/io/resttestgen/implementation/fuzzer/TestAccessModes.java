package io.resttestgen.implementation.fuzzer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterAccessMode;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.CrudGroup;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.OpenApi;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.operationdependencygraph.DependencyEdge;
import io.resttestgen.core.testing.Fuzzer;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.core.testing.mutator.OperationMutator;
import io.resttestgen.implementation.mutator.operation.AddInvalidParameterOperationMutator;
import io.resttestgen.implementation.mutator.operation.AddParameterOperationMutator;
import io.resttestgen.implementation.mutator.parameter.WrongTypeParameterMutator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Properties declared as readOnly are never sent, except by the mass assignment strategy, that injects them.
 */
public class TestAccessModes {

    private static final int REPETITIONS = 200;
    private static OpenApi openApi;

    @BeforeAll
    public static void setUp() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("access-modes")).getOpenAPI();
    }

    @Test
    public void testAccessModesAreParsed() {
        ObjectParameter item = (ObjectParameter) operation("createItem").getRequestBody();
        assertEquals(ParameterAccessMode.READ_ONLY, get(item, "id").getAccessMode());
        assertEquals(ParameterAccessMode.WRITE_ONLY, get(item, "secret").getAccessMode());
        assertEquals(ParameterAccessMode.READ_WRITE, get(item, "name").getAccessMode());

        // Also the content of read-only properties is excluded
        assertTrue(get((ObjectParameter) get(item, "audit"), "revision").isExcludedFromRequests());
        assertTrue(((ArrayParameter) get(item, "tags")).getReferenceElement().isExcludedFromRequests());
        assertFalse(get(item, "links").isExcludedFromRequests());

        ObjectParameter combined = (ObjectParameter) operation("combined").getRequestBody();
        for (String name : List.of("wrapped", "keywordOnly", "referenced")) {
            assertTrue(get(combined, name).isExcludedFromRequests(), name);
        }
        assertFalse(get(combined, "plain").isExcludedFromRequests());
    }

    @Test
    public void testNotSentByNominalFuzzer() {
        testNotSent(new NominalFuzzer(operation("createItem")), new NominalFuzzer(operation("combined")));
    }

    @Test
    public void testNotSentByExperienceFuzzer() {
        testNotSent(new ExperienceFuzzer(operation("createItem")), new ExperienceFuzzer(operation("combined")));
    }

    private void testNotSent(Fuzzer itemFuzzer, Fuzzer combinedFuzzer) {
        boolean isSecretSent = false;
        for (int i = 0; i < REPETITIONS; i++) {
            JsonObject item = sentBody(generate(itemFuzzer));
            for (String name : List.of("id", "status", "tags", "audit", "onlyReadOnly", "level")) {
                assertFalse(item.has(name), name + " in " + item);
            }
            assertTrue(item.has("name"));
            isSecretSent |= item.has("secret");
            item.getAsJsonArray("links").forEach(link -> assertEquals(Set.of("href"), link.getAsJsonObject().keySet()));

            JsonObject combined = sentBody(generate(combinedFuzzer));
            assertTrue(Set.of("merged", "plain").containsAll(combined.keySet()), combined.toString());
            assertEquals(Set.of("other"), combined.getAsJsonObject("merged").keySet());
        }
        assertTrue(isSecretSent);
    }

    @Test
    public void testParametersOutsideBodiesAreSent() {
        for (int i = 0; i < REPETITIONS; i++) {
            Parameter id = generate(new NominalFuzzer(operation("readItem"))).getPathParameters().iterator().next();
            assertFalse(id.isExcludedFromRequests());
            assertTrue(id.hasValue());
        }
    }

    @Test
    public void testNotAddedByMutators() {
        for (OperationMutator mutator : List.of(new AddParameterOperationMutator(),
                new AddInvalidParameterOperationMutator(new WrongTypeParameterMutator()))) {
            for (int i = 0; i < REPETITIONS; i++) {
                Operation operation = generate(new NominalFuzzer(operation("createItem")));
                if (mutator.isOperationMutable(operation)) {
                    JsonObject item = sentBody(mutator.mutate(operation));
                    assertTrue(Set.of("name", "secret", "links").containsAll(item.keySet()), item.toString());
                }
            }
        }
    }

    @Test
    public void testDependencies() {
        List<DependencyEdge> edges = new ArrayList<>(Environment.getInstance().getOperationDependencyGraph().getGraph().edgeSet());
        Set<String> names = edges.stream().map(edge -> edge.getNormalizedName().toString()).collect(Collectors.toSet());
        String status = get((ObjectParameter) operation("createItem").getRequestBody(), "status").getNormalizedName().toString();
        String name = get((ObjectParameter) operation("createItem").getRequestBody(), "name").getNormalizedName().toString();
        String secret = get((ObjectParameter) operation("createItem").getRequestBody(), "secret").getNormalizedName().toString();
        assertTrue(names.contains(name));
        assertFalse(names.contains(secret), "Write-only properties are not in responses");

        // Still a dependency of the query parameter with the same name
        for (DependencyEdge edge : edges) {
            if (edge.getNormalizedName().toString().equals(status)) {
                assertEquals("search", Environment.getInstance().getOperationDependencyGraph().getGraph().getEdgeSource(edge)
                        .getOperation().getOperationId());
            }
        }
    }

    @Test
    @Timeout(60)
    public void testInjectedByMassAssignment() throws IOException {
        List<JsonObject> bodies = Collections.synchronizedList(new ArrayList<>());
        List<String> rawBodies = Collections.synchronizedList(new ArrayList<>());
        HttpServer server = startServer(bodies, rawBodies);
        URL originalServer = openApi.getServers().get(0);
        try {
            openApi.getServers().set(0, new URL("http://127.0.0.1:" + server.getAddress().getPort()));
            MassAssignmentFuzzer fuzzer = new MassAssignmentFuzzer(new CrudGroup(openApi, "item", false));
            assertTrue(fuzzer.isApplicable());
            List<TestSequence> sequences = fuzzer.generateTestSequences();
            assertTrue(sequences.stream().anyMatch(s -> s.getTags().contains("create-injection")));
            assertTrue(sequences.stream().anyMatch(s -> s.getTags().contains("update-injection")));
        } finally {
            openApi.getServers().set(0, originalServer);
            server.stop(0);
        }

        // Injected one at a time, with different values, and the resource identifier never
        for (String name : List.of("status", "level")) {
            assertTrue(bodies.stream().filter(body -> body.has(name)).map(body -> body.get(name)).distinct().count() > 1, name);
        }
        assertTrue(bodies.stream().noneMatch(body -> body.has("id")));
        assertTrue(bodies.stream().noneMatch(body -> body.has("status") && body.has("level")));
        assertTrue(bodies.stream().anyMatch(body -> body.has("audit") && body.getAsJsonObject("audit").has("createdBy")));
        assertTrue(bodies.stream().noneMatch(body -> body.has("createdBy")), "Injected in the wrong object");
        assertTrue(rawBodies.stream().noneMatch(body -> body.split("\"status\":", -1).length > 2), "Injected twice");
    }

    /**
     * Starts a server that stores and returns the last item it receives.
     */
    private static HttpServer startServer(List<JsonObject> bodies, List<String> rawBodies) throws IOException {
        JsonObject item = JsonParser.parseString("{\"id\": 7, \"name\": \"a\", \"status\": \"new\", \"level\": \"low\"}").getAsJsonObject();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (!exchange.getRequestMethod().equals("GET")) {
                rawBodies.add(body);
                bodies.add(JsonParser.parseString(body).getAsJsonObject());
            }
            byte[] response = item.toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static Operation generate(Fuzzer fuzzer) {
        return (fuzzer instanceof NominalFuzzer ? ((NominalFuzzer) fuzzer).generateTestSequences(1) :
                ((ExperienceFuzzer) fuzzer).generateTestSequences(1)).get(0).getFirst().getFuzzedOperation();
    }

    private static JsonObject sentBody(Operation operation) {
        RequestManager requestManager = new RequestManager(operation);
        requestManager.buildRequest();
        return JsonParser.parseString(requestManager.getOperation().getRequestBody().getJsonString()).getAsJsonObject();
    }

    private static Parameter get(ObjectParameter object, String name) {
        return object.getProperties().stream().filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
    }

    private static Operation operation(String id) {
        return openApi.getOperations().stream().filter(o -> o.getOperationId().equals(id)).findFirst().orElseThrow();
    }
}
