package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.operationdependencygraph.OperationDependencyGraph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The schemas of allOf, oneOf and anyOf have the name of their property, so that all of them are in the dependency graph.
 */
public class TestCombinedSchemaNames {

    private static Environment environment;
    private static OpenApi openApi;

    @BeforeAll
    public static void parse() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-properties"));
        openApi = environment.getOpenAPI();
    }

    @Test
    public void testNames() {
        assertEquals(Set.of("petCode", "id"), operation("/orders").getReferenceLeaves().stream()
                .map(leaf -> leaf.getName().toString()).collect(Collectors.toSet()));
    }

    @Test
    public void testQualifiedNames() {
        Set<String> outputNames = operation("/codes").getOutputParametersSet().stream()
                .map(TestCombinedSchemaNames::normalizedName).collect(Collectors.toSet());
        assertEquals(outputNames, operation("/orders").getReferenceLeaves().stream()
                .map(TestCombinedSchemaNames::normalizedName).collect(Collectors.toSet()));
    }

    @Test
    public void testDependencies() {
        // Two alternatives for each of the two properties
        OperationDependencyGraph graph = environment.getOperationDependencyGraph();
        assertEquals(4, graph.getGraph().edgeSet().stream().filter(edge ->
                graph.getGraph().getEdgeSource(edge).getOperation().equals(operation("/orders")) &&
                        graph.getGraph().getEdgeTarget(edge).getOperation().equals(operation("/codes"))).count());
    }

    private static String normalizedName(Parameter parameter) {
        return parameter.getNormalizedName().toString();
    }

    private static Operation operation(String endpoint) {
        return openApi.getOperations().stream().filter(o -> o.getEndpoint().equals(endpoint)).findFirst().orElseThrow();
    }
}
