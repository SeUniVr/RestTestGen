package io.resttestgen.core.datatype.parameter;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.implementation.interactionprocessor.JsonParserInteractionProcessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JSON paths identify exactly one parameter in a body, also if it is an element of an array.
 */
public class TestJsonPath {

    private static Environment environment;

    @BeforeAll
    public static void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
    }

    @Test
    public void testSchemas() {
        int count = 0;
        for (Operation operation : environment.getOpenAPI().getOperations()) {
            if (operation.getRequestBody() != null) {
                count += checkReferenceLeaves(operation.getRequestBody());
            }
            for (Parameter responseBody : operation.getOutputParameters().values()) {
                count += checkReferenceLeaves(responseBody);
            }
        }
        assertTrue(count > 0);
    }

    @Test
    public void testElementsOfArrays() {
        StructuredParameter body = parse("{\"id\": 1, \"tags\": [{\"id\": 2}, {\"id\": 3}], \"photoUrls\": [\"a\", \"b\", \"c\"]}");
        assertEquals(List.of("$['id'] 1", "$['photoUrls'][0] a", "$['photoUrls'][1] b", "$['photoUrls'][2] c",
                        "$['tags'][0]['id'] 2", "$['tags'][1]['id'] 3"),
                ParameterUtils.getLeaves(body).stream()
                        .map(leaf -> leaf.getJsonPath() + " " + leaf.getConcreteValue()).sorted().collect(Collectors.toList()));
        for (LeafParameter leaf : ParameterUtils.getLeaves(body)) {
            assertSame(leaf, body.getParameterFromJsonPath(leaf.getJsonPath()));
        }
        for (String path : List.of("$['photoUrls'][3]", "$['photoUrls']['id']", "$['none']", "$['none']['id']", "$")) {
            assertNull(body.getParameterFromJsonPath(path), path);
        }
        StructuredParameter brackets = parse("{\"ids[]\": [1, 2]}");
        assertEquals("2", ParameterUtils.getLeaves(brackets).stream().filter(l -> l == brackets.getParameterFromJsonPath("$['ids[]'][1]"))
                .findFirst().orElseThrow().getConcreteValue().toString());
    }

    @Test
    public void testRemovalOfElements() {
        ArrayParameter array = (ArrayParameter) parse("[\"a\", \"b\", \"c\"]");
        assertTrue(array.removeElement(array.getElements().get(1)));
        assertEquals("[\"a\", \"c\"]", array.getJsonString());

        // An element of another array
        assertFalse(array.removeElement(((ArrayParameter) parse("[\"a\"]")).getElements().get(0)));
        assertEquals("[\"a\", \"c\"]", array.getJsonString());
    }

    @Test
    public void testRemovalOfElementsWithoutValue() {
        ArrayParameter array = (ArrayParameter) parse("[\"a\", \"b\", \"c\"]");
        ((LeafParameter) array.getElements().get(1)).removeValue();
        array.removeUninitializedParameters();
        assertEquals("[\"a\", \"c\"]", array.getJsonString());
    }

    private static int checkReferenceLeaves(Parameter body) {
        for (LeafParameter leaf : ParameterUtils.getReferenceLeaves(body)) {
            assertSame(leaf, body.getParameterFromJsonPath(leaf.getJsonPath()), leaf.getJsonPath());
        }
        return ParameterUtils.getReferenceLeaves(body).size();
    }

    private static StructuredParameter parse(String responseBody) {
        Operation operation = environment.getOpenAPI().getOperations().iterator().next().deepClone();
        TestInteraction interaction = new TestInteraction(operation);
        interaction.setResponseBody(responseBody);
        new JsonParserInteractionProcessor().process(interaction);
        return operation.getResponseBody();
    }
}
