package io.resttestgen.implementation.interactionprocessor;

import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.ParameterFactory;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.operationdependencygraph.DependencyEdge;
import io.resttestgen.core.testing.TestInteraction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.*;

import static io.resttestgen.core.datatype.parameter.ParameterUtils.getLeaves;
import static org.junit.jupiter.api.Assertions.*;

public class TestGraphInteractionProcessor {

    @Test
    public void testSatisfiedEdges() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
        Set<DependencyEdge> edges = environment.getOperationDependencyGraph().getGraph().edgeSet();
        TestInteraction interaction = getInteraction(environment, "[{\"petId\": 1, \"tags\": [{\"tagId\": 2}, {\"tagId\": 3}]}, {\"petId\": 4}]");

        // Edges with the name of a leaf of the response, and those already satisfied
        Set<DependencyEdge> expected = Collections.newSetFromMap(new IdentityHashMap<>());
        edges.stream().filter(DependencyEdge::isSatisfied).forEach(expected::add);
        int alreadySatisfied = expected.size();
        for (LeafParameter leaf : getLeaves(interaction.getFuzzedOperation().getResponseBody())) {
            edges.stream().filter(e -> e.getNormalizedName().equals(leaf.getNormalizedName())).forEach(expected::add);
        }
        assertTrue(expected.size() > alreadySatisfied);
        assertTrue(expected.size() < edges.size());

        new GraphInteractionProcessor().process(interaction);

        for (DependencyEdge edge : edges) {
            assertEquals(expected.contains(edge), edge.isSatisfied(), edge.getNormalizedName().toString());
        }
    }

    @Test
    public void testEmptyResponses() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
        Set<DependencyEdge> edges = environment.getOperationDependencyGraph().getGraph().edgeSet();
        long satisfied = edges.stream().filter(DependencyEdge::isSatisfied).count();

        for (String body : new String[]{null, "[]", "{}"}) {
            new GraphInteractionProcessor().process(getInteraction(environment, body));
            assertEquals(satisfied, edges.stream().filter(DependencyEdge::isSatisfied).count(), body);
        }
    }

    @Test
    public void testLargeResponse() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("gitlab-3-trimmed"));
        StringJoiner items = new StringJoiner(",", "[", "]");
        for (int i = 0; i < 50000; i++) {
            items.add("{\"id\": " + i + ", \"name\": \"name\"}");
        }
        TestInteraction interaction = getInteraction(environment, items.toString());

        // The time must not depend on the number of leaves multiplied by the number of edges
        assertTimeout(Duration.ofSeconds(2), () -> new GraphInteractionProcessor().process(interaction));
    }

    private static TestInteraction getInteraction(Environment environment, String body) {
        Operation operation = environment.getOpenAPI().getOperations().iterator().next().deepClone();
        operation.setResponseBody(body == null ? null :
                (StructuredParameter) ParameterFactory.getParameter(JsonParser.parseString(body), null));
        return new TestInteraction(operation);
    }
}
