package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.combined.AllOfParameter;
import io.resttestgen.core.datatype.parameter.combined.CombinedSchemaParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Examples of allOf, oneOf and anyOf properties are passed to the schemas they are compatible with.
 */
public class TestCombinedExamples {

    private static ObjectParameter body;

    @BeforeAll
    public static void parse() throws IOException {
        body = (ObjectParameter) Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("examples")).getOpenAPI()
                .getOperations().stream().filter(o -> o.getEndpoint().equals("/combined")).findFirst().orElseThrow().getRequestBody();
    }

    @Test
    public void testAllOf() {
        ObjectParameter merged = (ObjectParameter) ((AllOfParameter) property(body, "all").deepClone()).merge();
        assertEquals(Set.of("x"), property(merged, "first").getExamples());
        assertEquals(Set.of(2.0), property(merged, "second").getExamples());
        assertEquals(Set.of("one", "two", "three"), property(merged, "common").getExamples());
    }

    @Test
    public void testExampleNextToAllOf() {
        assertEquals(Set.of("own"), property((ObjectParameter) schemas("onAll").get(0), "third").getExamples());
    }

    @Test
    public void testSimpleValues() {
        assertExamples("simple", Set.of(), Set.of(5.0));
        assertExamples("text", Set.of("5"), Set.of());
        assertExamples("enum", Set.of(), Set.of("c"));
    }

    @Test
    public void testCastIfNoneIsCompatible() {
        assertExamples("cast", Set.of(8L), Set.of());
    }

    @Test
    public void testObjects() {
        assertEquals(Set.of(), property((ObjectParameter) schemas("animal").get(0), "kind").getExamples());
        assertEquals(Set.of("k"), property((ObjectParameter) schemas("animal").get(1), "kind").getExamples());
        assertEquals(Set.of(1.0), property((ObjectParameter) schemas("animal").get(1), "bark").getExamples());

        // No schema has all the fields of the example
        assertExamples("unknown", Set.of(), Set.of());
        assertEquals(Set.of(), property((ObjectParameter) schemas("unknown").get(0), "kind").getExamples());
    }

    @Test
    public void testArrays() {
        assertEquals(Set.of(), ((ArrayParameter) schemas("lists").get(0)).getReferenceElement().getExamples());
        assertEquals(Set.of(1.0, 2.0), ((ArrayParameter) schemas("lists").get(1)).getReferenceElement().getExamples());
    }

    private static void assertExamples(String property, Set<Object> first, Set<Object> second) {
        assertEquals(first, schemas(property).get(0).getExamples());
        assertEquals(second, schemas(property).get(1).getExamples());
    }

    private static List<Parameter> schemas(String property) {
        return ((CombinedSchemaParameter) property(body, property)).getParametersSchemas();
    }

    private static Parameter property(ObjectParameter object, String name) {
        return object.getProperties().stream().filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
    }
}
