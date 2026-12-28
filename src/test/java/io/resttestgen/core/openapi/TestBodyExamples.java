package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Examples next to the schema of a request body are added to its fields, together with their own examples.
 */
public class TestBodyExamples {

    private static OpenApi openApi;

    @BeforeAll
    public static void parse() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("examples")).getOpenAPI();
    }

    @Test
    public void testExample() {
        assertEquals(Set.of("Leo", "Rex"), examples("/single", "name"));
        assertEquals(Set.of(3.0), examples("/single", "age"));
        assertEquals(Set.of("Verona"), examples("/single", "city"));
        assertEquals(Set.of("a", "b"), examples("/single", "tags"));
    }

    @Test
    public void testNamedExamples() {
        assertEquals(Set.of("Leo", "Rex", "Bob"), examples("/named", "name"));
        assertEquals(Set.of(3.0), examples("/named", "age"));
    }

    @Test
    public void testArray() {
        assertEquals(Set.of(1.0, 2.0), examples("/array", "age"));
    }

    @Test
    public void testAllOf() {
        assertEquals(Set.of(4.0), examples("/all-of", "age"));
        assertEquals(Set.of("x"), examples("/all-of", "code"));
    }

    @Test
    public void testWrongType() {
        assertEquals(Set.of("Leo"), examples("/wrong", "name"));
        assertEquals(Set.of(), examples("/wrong", "age"));
    }

    /**
     * Get the examples of the leaf, with numbers as doubles.
     */
    private static Set<Object> examples(String endpoint, String name) {
        return openApi.getOperations().stream().filter(o -> o.getEndpoint().equals(endpoint)).findFirst().orElseThrow()
                .getReferenceLeaves().stream().filter(leaf -> leaf.getName().toString().equals(name)).findFirst().orElseThrow()
                .getExamples().stream().map(e -> e instanceof Number ? ((Number) e).doubleValue() : e).collect(Collectors.toSet());
    }
}
