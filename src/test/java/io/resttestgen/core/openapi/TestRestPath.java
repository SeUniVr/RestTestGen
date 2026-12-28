package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.ParameterUtils;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.implementation.interactionprocessor.JsonParserInteractionProcessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class TestRestPath {

    private static Environment e;

    @BeforeAll
    public static void setUp() throws IOException {
        e = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
    }

    @Test
    public void testRestPathForRequestParameters() {
        for (Operation operation: e.getOpenAPI().getOperations()) {
            for (Parameter parameter : operation.getAllRequestParameters()) {
                String restPath = parameter.getRestPath();
                Parameter retrievedParameter = operation.getParameterByRestPath(restPath);
                assertEquals(parameter, retrievedParameter);
            }
        }
    }

    @Test
    public void testRestPathForResponseSchemas() {
        for (Operation operation: e.getOpenAPI().getOperations()) {
            for (Parameter schema : operation.getOutputParameters().values()) {
                for (Parameter parameter : schema.getAllParameters()) {
                    String restPath = parameter.getRestPath();
                        Parameter retrievedParameter = operation.getParameterByRestPath(restPath);
                    assertEquals(parameter, retrievedParameter);
                }
            }
        }
    }

    @Test
    public void testRestPathForResponseBody() {
        Operation operation = operation("GET /pet/{petId}");
        assertNull(operation.getParameterByRestPath("$[\"response\"][\"actual\"][\"body\"][\"id\"]"));

        TestInteraction interaction = new TestInteraction(operation);
        interaction.setResponseBody("{\"id\": 1, \"tags\": [{\"id\": 2}, {\"id\": 3}], \"urls[]\": [\"a\", \"b\"]}");
        new JsonParserInteractionProcessor().process(interaction);
        List<String> restPaths = new ArrayList<>();
        for (LeafParameter leaf : ParameterUtils.getLeaves(operation.getResponseBody())) {
            restPaths.add(leaf.getRestPath());
            assertSame(leaf, operation.getParameterByRestPath(leaf.getRestPath()));
        }
        String prefix = "$[\"response\"][\"actual\"][\"body\"]";
        assertEquals(Set.of(prefix + "[\"id\"]", prefix + "[\"tags\"][0][\"id\"]", prefix + "[\"tags\"][1][\"id\"]",
                prefix + "[\"urls[]\"][0]", prefix + "[\"urls[]\"][1]"), Set.copyOf(restPaths));
        assertNull(operation.getParameterByRestPath(prefix + "[\"tags\"][2][\"id\"]"));
        assertNull(operation.getParameterByRestPath(prefix + "[\"tags\"][\"id\"]"));

        // Without request body
        assertNull(operation.getParameterByRestPath("$[\"request\"][\"body\"][\"id\"]"));
    }

    /**
     * The schemas of a combined schema have its same REST path, that returns the combined schema.
     */
    @Test
    public void testEveryParameterIsFound() throws IOException {
        try {
            for (String api : List.of("exavault", "billingo", "justeat-uk")) {
                Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile(api));
                for (Operation operation : environment.getOpenAPI().getOperations()) {
                    for (Parameter parameter : operation.getAllRequestParameters()) {
                        Parameter retrievedParameter = operation.getParameterByRestPath(parameter.getRestPath());
                        assertNotNull(retrievedParameter, operation + " " + parameter.getRestPath());
                        assertEquals(parameter.getRestPath(), retrievedParameter.getRestPath());
                    }
                }
            }
        } finally {
            setUp();
        }
    }

    private static Operation operation(String name) {
        return e.getOpenAPI().getOperations().stream()
                .filter(o -> o.toString().equals(name)).findFirst().orElseThrow().deepClone();
    }
}
