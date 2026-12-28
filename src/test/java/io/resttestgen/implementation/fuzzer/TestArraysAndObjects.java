package io.resttestgen.implementation.fuzzer;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.OpenApi;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.Fuzzer;
import io.resttestgen.implementation.mutator.parameter.MissingRequiredParameterMutator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Required arrays and objects are always sent, and arrays comply with minItems, maxItems and uniqueItems.
 */
public class TestArraysAndObjects {

    private static final int REPETITIONS = 200;
    private static OpenApi openApi;

    @BeforeAll
    public static void setUp() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("arrays-and-objects")).getOpenAPI();
    }

    @Test
    public void testRequiredWithNominalFuzzer() {
        testRequired(new NominalFuzzer(operation("/required")));
    }

    @Test
    public void testRequiredWithExperienceFuzzer() {
        testRequired(new ExperienceFuzzer(operation("/required")));
    }

    @Test
    public void testLimitsWithNominalFuzzer() {
        testLimits(new NominalFuzzer(operation("/limits")));
    }

    @Test
    public void testLimitsWithExperienceFuzzer() {
        testLimits(new ExperienceFuzzer(operation("/limits")));
    }

    @Test
    public void testMutatorStillRemovesRequiredArrays() {
        for (int i = 0; i < REPETITIONS; i++) {
            Operation operation = generate(new NominalFuzzer(operation("/required")));
            new MissingRequiredParameterMutator().mutate(get(body(operation), "array"));
            assertNull(get(body(sent(operation)), "array"));
        }
    }

    private void testRequired(Fuzzer fuzzer) {
        Set<String> optionalSent = new HashSet<>();
        for (int i = 0; i < REPETITIONS; i++) {
            ObjectParameter body = body(sent(generate(fuzzer)));
            for (String name : List.of("array", "matrix", "objects", "arraysOnly", "object", "nested", "empty")) {
                assertNotNull(get(body, name), name);
            }
            ((ArrayParameter) get(body, "matrix")).getElements()
                    .forEach(row -> assertFalse(((ArrayParameter) row).getElements().isEmpty()));
            ((ArrayParameter) get(body, "objects")).getElements()
                    .forEach(element -> assertFalse(((ObjectParameter) element).isEmpty()));
            assertFalse(((ObjectParameter) get(body, "object")).isEmpty());
            assertTrue(((ObjectParameter) get(body, "empty")).isEmpty());
            assertNull(get(body, "none"));

            // Required objects do not force their optional parent
            for (String name : List.of("optionalArray", "optionalObject", "optionalParent")) {
                optionalSent.add(name + (get(body, name) != null));
            }
            ObjectParameter optionalParent = (ObjectParameter) get(body, "optionalParent");
            assertTrue(optionalParent == null || get(optionalParent, "child") != null);
        }
        assertEquals(6, optionalSent.size(), "Optional arrays and objects are sometimes sent, sometimes not");
    }

    @Test
    public void testRequiredInOptionalBody() {
        for (int i = 0; i < REPETITIONS; i++) {
            ObjectParameter body = body(sent(generate(new NominalFuzzer(operation("/optional-body")))));
            assertNotNull(get(body, "object"));
            assertNotNull(get(body, "objects"));
        }
    }

    private void testLimits(Fuzzer fuzzer) {
        for (int i = 0; i < REPETITIONS; i++) {
            Operation operation = sent(generate(fuzzer));
            assertSize(find(operation.getPathParameters(), "ids"), 2, 3);
            assertSize(find(operation.getHeaderParameters(), "X-Limited"), 2, 2);
            assertSize(find(operation.getQueryParameters(), "limited"), 3, 4);
            assertUnique(find(operation.getQueryParameters(), "unique"), 3);
            Parameter optional = find(operation.getQueryParameters(), "optional");
            assertTrue(optional == null || ((ArrayParameter) optional).getElements().size() >= 3);

            ObjectParameter body = body(operation);
            assertSize(get(body, "limited"), 3, 4);
            assertUnique(get(body, "unique"), 3);
            assertUnique(get(body, "few"), 1);
            assertUnique(get(body, "partial"), 1);
            assertUnique(get(body, "uniqueObjects"), 2);

            // With less values than minItems, minItems wins
            assertSize(get(body, "tooShort"), 3, Integer.MAX_VALUE);
        }
    }

    private static void assertSize(Parameter array, int min, int max) {
        int size = ((ArrayParameter) array).getElements().size();
        assertTrue(size >= min && size <= max, array.getName() + " has " + size + " elements");
    }

    private static void assertUnique(Parameter array, int min) {
        assertSize(array, min, Integer.MAX_VALUE);
        List<String> values = ((ArrayParameter) array).getElements().stream().map(element -> element instanceof LeafParameter ?
                ((LeafParameter) element).getConcreteValue().toString() : element.getJsonString()).collect(Collectors.toList());
        assertEquals(values.size(), new HashSet<>(values).size(), array.getName() + " has duplicates: " + values);
    }

    private static Operation generate(Fuzzer fuzzer) {
        return (fuzzer instanceof NominalFuzzer ? ((NominalFuzzer) fuzzer).generateTestSequences(1) :
                ((ExperienceFuzzer) fuzzer).generateTestSequences(1)).get(0).getFirst().getFuzzedOperation();
    }

    /**
     * @return the operation as it is sent, without the parameters removed when building the request.
     */
    private static Operation sent(Operation operation) {
        RequestManager requestManager = new RequestManager(operation);
        requestManager.buildRequest();
        return requestManager.getOperation();
    }

    private static ObjectParameter body(Operation operation) {
        return (ObjectParameter) operation.getRequestBody();
    }

    private static Parameter get(ObjectParameter object, String name) {
        return find(object.getProperties(), name);
    }

    private static Parameter find(Collection<Parameter> parameters, String name) {
        return parameters.stream().filter(p -> p.getName().toString().equals(name)).findFirst().orElse(null);
    }

    private static Operation operation(String endpoint) {
        return openApi.getOperations().stream().filter(o -> o.getEndpoint().startsWith(endpoint)).findFirst().orElseThrow();
    }
}
