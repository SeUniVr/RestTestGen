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
 * Examples of path, query, and header parameters are read from the parameter or, if missing, from its schema.
 */
public class TestParameterExamples {

    private static OpenApi openApi;

    @BeforeAll
    public static void parse() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("examples")).getOpenAPI();
    }

    @Test
    public void testExampleInSchema() {
        assertEquals(Set.of(7.0), examples("/parameters/{inSchema}", "inSchema"));
        assertEquals(Set.of("abc"), examples("/parameters/{inSchema}", "inHeader"));
        assertEquals(Set.of(8.0), examples("/parameters/{inSchema}", "emptyOnParameter"));
    }

    @Test
    public void testExampleOnParameter() {
        assertEquals(Set.of(1.0), examples("/parameters/{inSchema}", "onParameter"));
        assertEquals(Set.of(1.0), examples("/parameters/{inSchema}", "onBoth"));
    }

    @Test
    public void testManyExamples() {
        assertEquals(Set.of(3.0, 4.0, 5.0), examples("/parameters/{inSchema}", "named"));
        assertEquals(Set.of(5.0, 6.0), examples("/parameters/{inSchema}", "listInSchema"));
    }

    @Test
    public void testArray() {
        assertEquals(Set.of(9.0, 10.0), examples("/parameters/{inSchema}", "array"));
    }

    @Test
    public void testSingleValueInArray() {
        assertEquals(Set.of("abc"), examples("/parameters/{inSchema}", "singleInArray"));
        assertEquals(Set.of(5.0), examples("/parameters/{inSchema}", "singleNumberInArray"));
        assertEquals(Set.of(), examples("/parameters/{inSchema}", "emptyInArray"));
        assertEquals(Set.of(), examples("/parameters/{inSchema}", "wrongInArray"));
    }

    @Test
    public void testListInItems() {
        assertEquals(Set.of("a", "b"), examples("/parameters/{inSchema}", "listInItems"));
        assertEquals(Set.of(1.0, 2.0), examples("/parameters/{inSchema}", "numbersInItems"));
        assertEquals(Set.of(3.0, 4.0), examples("/parameters/{inSchema}", "nestedArray"));
    }

    @Test
    public void testNumbersWrittenAsStrings() {
        assertEquals(Set.of(7.0), examples("/parameters/{inSchema}", "numericString"));
        assertEquals(Set.of(7.5), examples("/parameters/{inSchema}", "decimal"));
        assertEquals(Set.of(6.0), examples("/parameters/{inSchema}", "numbersInArray"));

        // Integers are written without decimals
        assertEquals(Set.of(5L), openApi.getOperations().stream().flatMap(o -> o.getReferenceLeaves().stream())
                .filter(leaf -> leaf.getName().toString().equals("singleNumberInArray")).findFirst().orElseThrow().getExamples());
    }

    @Test
    public void testNoValidExamples() {
        assertEquals(Set.of(), examples("/parameters/{inSchema}", "wrongType"));
        assertEquals(Set.of(), examples("/parameters/{inSchema}", "none"));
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
