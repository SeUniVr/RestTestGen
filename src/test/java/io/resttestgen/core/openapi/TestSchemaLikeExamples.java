package io.resttestgen.core.openapi;

import com.google.gson.Gson;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The parser does not process examples, default values and enums as if they were schemas.
 */
public class TestSchemaLikeExamples {

    // The same value used in the specification
    private static final Map<?, ?> DATA = new Gson().fromJson(
            "{'items': ['a'], 'properties': {'a': {'minimum': 1}}, 'required': ['a']}", Map.class);
    private static Operation operation;

    @BeforeAll
    public static void setUp() throws IOException {
        operation = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("schema-like-examples")).getOpenAPI()
                .getOperations().iterator().next();
    }

    @Test
    public void testDataIsUnchanged() {
        Map<String, Object> item = map(OpenApiParser.getOpenApiMap(), "paths", "/items", "post");
        Map<String, Object> filter = (Map<String, Object>) ((List<?>) item.get("parameters")).get(0);
        assertEquals(DATA, map(filter, "examples", "first").get("value"));

        Map<String, Object> media = map(item, "requestBody", "content", "application/json");
        assertEquals(DATA, map(media, "example").get("data"));
        assertEquals(DATA, map(media, "schema", "properties", "data").get("example"));
        assertEquals(DATA, map(media, "schema", "properties", "other").get("default"));
        assertEquals(List.of(DATA), map(media, "schema", "properties", "other").get("enum"));
    }

    @Test
    public void testNamesEqualToKeywords() {
        ObjectParameter body = (ObjectParameter) operation.getRequestBody();
        assertTrue(get(body, "data").isRequired());
        for (String name : List.of("example", "properties")) {
            Parameter inner = get((ObjectParameter) get(body, name), "inner");
            assertEquals(ParameterType.NUMBER, inner.getType());
            assertTrue(inner.isRequired());
        }
        assertEquals(ParameterType.STRING, ((ArrayParameter) get(body, "default")).getReferenceElement().getType());
    }

    @Test
    public void testDefaultResponse() {
        ObjectParameter error = (ObjectParameter) operation.getOutputParameters().get("default");
        assertEquals(ParameterType.NUMBER, get(error, "code").getType());
        assertTrue(get(error, "code").isRequired());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            map = (Map<String, Object>) map.get(key);
        }
        return map;
    }

    private static Parameter get(ObjectParameter object, String name) {
        return object.getProperties().stream()
                .filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
    }
}
