package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.NormalizedParameterName;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.ParameterUtils;
import io.resttestgen.core.operationdependencygraph.OperationDependencyGraph;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Generic names (e.g., id) are qualified with the resource in the endpoint, whatever the order of the operations.
 */
public class TestQualifiedNames {

    private OpenApi openApi;

    @BeforeEach
    public void parse() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("resource-paths")).getOpenAPI();
    }

    @Test
    public void testPathParameters() {
        assertEquals("ProjectId", inputName(HttpMethod.GET, "/projects/{id}", "id"));
        assertEquals("ProjectId", inputName(HttpMethod.POST, "/projects/{id}/issues", "id"));
        assertEquals("ProjectId", inputName(HttpMethod.GET, "/projects/{id}/issues/{issueId}", "id"));
    }

    @Test
    public void testLastResource() {
        assertEquals("OwnerId", outputName(HttpMethod.POST, "/owners", "id"));
        assertEquals("PetId", outputName(HttpMethod.POST, "/owners/{ownerId}/pets", "id"));
        assertEquals("PetId", outputName(HttpMethod.GET, "/owners/{ownerId}/pets/{petId}", "id"));
        assertEquals("IssuId", outputName(HttpMethod.POST, "/projects/{id}/issues", "id"));
        assertEquals("PetName", inputName(HttpMethod.POST, "/owners/{ownerId}/pets", "name"));
    }

    @Test
    public void testSegmentsThatAreNotResources() {
        assertEquals("PetId", outputName(HttpMethod.GET, "/pets/findByStatus", "id"));
        assertEquals("PetId", outputName(HttpMethod.POST, "/pets/{petId}/approve", "id"));
        assertEquals("StatuId", outputName(HttpMethod.GET, "/status", "id"));
    }

    /**
     * Names that change if stemmed again (e.g., revision, revis, revi) match, wherever the resource is declared.
     */
    @Test
    public void testRepeatedStemming() {
        List<String> edges = edges(openApi);
        for (String expected : List.of("GET /revisions/{revisionId} -> POST /revisions", "GET /releases/{release_id} -> GET /deployments",
                "GET /statuses/{status_id} -> POST /statuses")) {
            assertTrue(edges.stream().anyMatch(edge -> edge.startsWith(expected + ":")), expected + " not in " + edges);
        }

        // Also for more words, and for the names of objects
        for (String name : List.of("cashPaymentId", "inviteeId")) {
            assertEquals(outputName(HttpMethod.POST, "/cashPayments", "id", name.equals("inviteeId") ? "invitee" : null),
                    inputName(HttpMethod.GET, "/cashPayments/{cashPaymentId}", name));
        }
        assertEquals("ReviId", inputName(HttpMethod.GET, "/revisions/{revisionId}", "revisionId"));
        assertEquals("ReviId", outputName(HttpMethod.POST, "/revisions", "id"));

        // The other names are stemmed once: the status is not a dependency of the statuses
        assertEquals("Statu", inputName(HttpMethod.GET, "/statuses/{status_id}", "status"));
        assertEquals("Status", outputName(HttpMethod.GET, "/deployments", "statuses"));
    }

    @Test
    public void testOrderOfOperations() throws IOException {
        Map<String, String> expectedNames = names(openApi, 0);
        List<String> expectedEdges = edges(openApi);
        for (int seed = 1; seed <= 10; seed++) {
            parse();
            assertEquals(expectedNames, names(openApi, seed));
            assertEquals(expectedEdges, edges(openApi));
        }
    }

    /**
     * Computes the names visiting the operations in a random order.
     */
    private static Map<String, String> names(OpenApi openApi, int seed) {
        List<Operation> operations = new ArrayList<>(openApi.getOperations());
        Collections.shuffle(operations, new Random(seed));
        Map<String, String> names = new TreeMap<>();
        for (Operation operation : operations) {
            // Computed again, ignoring the names stored by the graph
            List<Parameter> leaves = new ArrayList<>(operation.getReferenceLeaves());
            operation.getOutputParameters().values().forEach(b -> leaves.addAll(ParameterUtils.getReferenceLeaves(b)));
            for (Parameter leaf : leaves) {
                names.put(operation + " " + leaf.getLocation() + " " + leaf.getName(),
                        NormalizedParameterName.computeParameterNormalizedName(leaf).toString());
            }
        }
        return names;
    }

    private static List<String> edges(OpenApi openApi) {
        var graph = new OperationDependencyGraph(openApi).getGraph();
        return graph.edgeSet().stream().map(edge -> graph.getEdgeSource(edge).getOperation() + " -> " +
                graph.getEdgeTarget(edge).getOperation() + ": " + edge).sorted().toList();
    }

    private String inputName(HttpMethod method, String endpoint, String name) {
        return name(operation(method, endpoint).getReferenceLeaves(), name);
    }

    private String outputName(HttpMethod method, String endpoint, String name) {
        return name(operation(method, endpoint).getOutputParametersSet(), name);
    }

    /**
     * Finds the property of the object with the given name, or of the body.
     * @return the name of the property.
     */
    private String outputName(HttpMethod method, String endpoint, String name, String parent) {
        return operation(method, endpoint).getOutputParametersSet().stream().filter(p -> p.getName().toString().equals(name) &&
                (parent == null ? "" : parent).equals(p.getParent().getName().toString())).findFirst().orElseThrow().getNormalizedName().toString();
    }

    private static String name(Iterable<? extends Parameter> parameters, String name) {
        for (Parameter parameter : parameters) {
            if (parameter.getName().toString().equals(name)) {
                return parameter.getNormalizedName().toString();
            }
        }
        throw new IllegalArgumentException("No parameter " + name);
    }

    private Operation operation(HttpMethod method, String endpoint) {
        return openApi.getOperations().stream().filter(o -> o.getMethod() == method && o.getEndpoint().equals(endpoint))
                .findFirst().orElseThrow();
    }
}
