package io.resttestgen.implementation.fuzzer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import okio.Buffer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The properties defined next to an allOf, oneOf or anyOf belong to the object as well.
 */
public class TestPropertiesNextToCombinedSchemas {

    private static final int DRAWS = 100;
    private static Environment environment;

    @BeforeAll
    public static void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("properties-next-to-combined"));
    }

    @Test
    public void testAlternativesWithOnlyRequired() throws IOException {
        List<JsonObject> bodies = generate("onlyRequired");
        assertTrue(bodies.stream().allMatch(body -> body.has("description") || body.has("files")));
        assertTrue(bodies.stream().anyMatch(body -> !body.has("description")));
        assertTrue(bodies.stream().anyMatch(body -> !body.has("files")));
    }

    @Test
    public void testOneOf() throws IOException {
        List<JsonObject> bodies = generate("oneOfWithProperties");
        assertTrue(bodies.stream().allMatch(body -> body.has("head")));
        assertTrue(bodies.stream().allMatch(body -> body.has("queue") != (body.has("status") && body.has("conclusion"))));
        assertEquals(Set.of(true, false), bodies.stream().map(body -> body.has("queue")).collect(Collectors.toSet()));
    }

    @Test
    public void testAllOf() throws IOException {
        ObjectParameter order = assertInstanceOf(ObjectParameter.class, operation("allOfWithProperties").getRequestBody());
        assertEquals("Order", order.getSchemaName());
        assertEquals(Set.of("id", "note", "price"), order.getProperties().stream()
                .map(p -> p.getName().toString()).collect(Collectors.toSet()));
        assertTrue(generate("allOfWithProperties").stream().allMatch(body -> body.has("price") && body.has("id")));
    }

    @Test
    public void testProperty() throws IOException {
        Set<Set<String>> items = generate("nested").stream()
                .map(body -> body.getAsJsonObject("item").keySet().stream().collect(Collectors.toSet()))
                .collect(Collectors.toSet());
        assertEquals(Set.of(Set.of("id", "a"), Set.of("id", "b", "c")), items);
    }

    @Test
    public void testNonObjectAlternative() throws IOException {
        Set<Set<String>> values = generate("nonObjectAlternative").stream().map(body -> body.get("value"))
                .map(value -> value.isJsonObject() ? Set.copyOf(value.getAsJsonObject().keySet()) : Set.<String>of())
                .collect(Collectors.toSet());
        assertEquals(Set.of(Set.of(), Set.of("id", "a")), values);
    }

    @Test
    public void testPropertiesNamedAsKeywords() throws IOException {
        assertTrue(generate("propertiesNamedAsKeywords").stream()
                .allMatch(body -> body.keySet().equals(Set.of("properties", "allOf", "oneOf"))));
    }

    private static List<JsonObject> generate(String operationId) throws IOException {
        List<JsonObject> bodies = new ArrayList<>();
        for (int i = 0; i < DRAWS; i++) {
            Buffer buffer = new Buffer();
            new RequestManager(new NominalFuzzer(operation(operationId)).generateTestSequences(1).get(0).getFirst()
                    .getFuzzedOperation()).buildRequest().body().writeTo(buffer);
            JsonElement body = JsonParser.parseString(buffer.readUtf8());
            bodies.add(body.getAsJsonObject());
        }
        return bodies;
    }

    private static Operation operation(String operationId) {
        return environment.getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals(operationId)).findFirst().orElseThrow();
    }
}
