package io.resttestgen.implementation.fuzzer;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.OperationSemantics;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.operationdependencygraph.DependencyEdge;
import io.resttestgen.core.operationdependencygraph.OperationNode;
import okio.Buffer;
import org.jgrapht.Graph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bodies that are combined schemas are resolved when generating requests, and all their schemas are used.
 */
public class TestCombinedBodies {

    private static final int DRAWS = 100;
    private static Environment environment;

    @BeforeAll
    public static void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-bodies"));
    }

    @Test
    public void testAllAlternativesAreUsed() throws IOException {
        // The alternative that is a string is not supported as a body
        assertEquals(Set.of("[emails]", "array"), generatedBodies("addEmails"));
        assertEquals(Set.of("[a]", "[b, c]"), generatedBodies("addNested"));
    }

    @Test
    public void testOneOfInAllOf() throws IOException {
        assertEquals(Set.of("[date, petId]", "[date, ownerId]"), generatedBodies("addVisit"));
    }

    @Test
    public void testUnsupportedBodies() {
        assertNull(operation("addConflict").getRequestBody());
        assertNull(operation("addName").getRequestBody());
    }

    @Test
    public void testDependenciesOnAllAlternatives() {
        assertEquals(Set.of("petId", "ownerId"), operation("getPets").getOutputParametersSet().stream()
                .map(p -> p.getName().toString()).collect(Collectors.toSet()));
        Graph<OperationNode, DependencyEdge> graph = environment.getOperationDependencyGraph().getGraph();
        assertEquals(2, graph.edgeSet().stream()
                .filter(edge -> graph.getEdgeSource(edge).getOperation().getOperationId().equals("addVisit") &&
                        graph.getEdgeTarget(edge).getOperation().getOperationId().equals("getPets")).count());
    }

    @Test
    public void testSemanticsOfTheFirstAlternative() {
        assertEquals(OperationSemantics.READ_MULTI, OperationSemantics.inferSemantics(operation("getLists")));
    }

    @Test
    public void testRestPaths() {
        for (LeafParameter leaf : operation("addVisit").getReferenceLeaves()) {
            assertEquals("$[\"request\"][\"body\"][\"" + leaf.getName() + "\"]", leaf.getRestPath());
            Parameter found = operation("addVisit").getParameterByRestPath(leaf.getRestPath());
            assertSame(leaf, found);
        }
    }

    private static Set<String> generatedBodies(String operationId) throws IOException {
        Set<String> bodies = new HashSet<>();
        for (int i = 0; i < DRAWS; i++) {
            Operation operation = (i % 2 == 0 ? new NominalFuzzer(operation(operationId)).generateTestSequences(1) :
                    new ExperienceFuzzer(operation(operationId)).generateTestSequences(1)).get(0).getFirst().getFuzzedOperation();
            Buffer buffer = new Buffer();
            new RequestManager(operation).buildRequest().body().writeTo(buffer);
            JsonElement body = JsonParser.parseString(buffer.readUtf8());
            bodies.add(body.isJsonArray() ? "array" : body.getAsJsonObject().keySet().stream().sorted()
                    .collect(Collectors.toList()).toString());
        }
        return bodies;
    }

    private static Operation operation(String operationId) {
        return environment.getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals(operationId)).findFirst().orElseThrow();
    }
}
