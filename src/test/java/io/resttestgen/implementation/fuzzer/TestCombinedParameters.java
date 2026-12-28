package io.resttestgen.implementation.fuzzer;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.combined.AllOfParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import okhttp3.Request;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Combined schemas are supported in path, query and header parameters, and are resolved when generating requests.
 */
public class TestCombinedParameters {

    private static final int DRAWS = 200;
    private static Operation operation;
    private static final List<Operation> operations = new ArrayList<>();
    private static final List<Request> requests = new ArrayList<>();

    @BeforeAll
    public static void setUp() throws IOException {
        operation = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-parameters")).getOpenAPI()
                .getOperations().iterator().next();
        for (int i = 0; i < DRAWS; i++) {
            Operation fuzzed = (i % 2 == 0 ? new NominalFuzzer(operation).generateTestSequences(1) :
                    new ExperienceFuzzer(operation).generateTestSequences(1)).get(0).getFirst().getFuzzedOperation();
            operations.add(fuzzed.deepClone());
            requests.add(new RequestManager(fuzzed).buildRequest());
        }
    }

    @Test
    public void testPath() {
        assertValues(request -> request.url().pathSegments().get(1), "[1-9]", "main|test");
        assertEquals(Set.of(NumberParameter.class, StringParameter.class), classes(Operation::getPathParameters, "workflowId"));
    }

    @Test
    public void testHeader() {
        assertValues(request -> request.header("X-Level"), "[1-9]", "high");
        assertEquals(Set.of(NumberParameter.class, StringParameter.class), classes(Operation::getHeaderParameters, "X-Level"));
    }

    @Test
    public void testAllOf() {
        assertValues(request -> request.url().queryParameter("logType"), "created", "deleted");
        assertEquals(Set.of(StringParameter.class), classes(Operation::getQueryParameters, "logType"));
        Parameter logType = operation.getQueryParameters().stream()
                .filter(p -> p.getName().toString().equals("logType")).findFirst().orElseThrow();
        assertInstanceOf(AllOfParameter.class, logType);
        assertEquals("The type of the logs", ((AllOfParameter) logType).getParametersSchemas().get(0).getDescription());
    }

    @Test
    public void testExplodeIsKept() {
        assertTrue(requests.stream().allMatch(request -> request.url().queryParameterValues("tags").size() == 1));
        assertValues(request -> request.url().queryParameter("tags"), "[ab],[ab]", "all");
    }

    @Test
    public void testOptionalAndUnresolvable() {
        assertEquals(Set.of(true, false), requests.stream()
                .map(request -> request.url().queryParameter("optional") != null).collect(Collectors.toSet()));
        assertTrue(requests.stream().allMatch(request -> request.url().queryParameter("conflict") == null));
    }

    @Test
    public void testLeaves() {
        List<LeafParameter> leaves = operation.getReferenceLeaves().stream()
                .filter(leaf -> leaf.getName().toString().equals("workflowId")).collect(Collectors.toList());
        assertEquals(2, leaves.size());
        for (LeafParameter leaf : leaves) {
            assertEquals(ParameterLocation.PATH, leaf.getLocation());
            assertEquals("$[\"request\"][\"path\"][\"workflowId\"]", leaf.getRestPath());
        }
    }

    /**
     * The given values are all generated. The others depend on the value providers, that do not always use the enum.
     */
    private static void assertValues(Function<Request, String> getter, String... patterns) {
        Set<String> values = requests.stream().map(getter).filter(Objects::nonNull).collect(Collectors.toSet());
        for (String pattern : patterns) {
            assertTrue(values.stream().anyMatch(value -> value.matches(pattern)), pattern + " in " + values);
        }
    }

    private static Set<Class<?>> classes(Function<Operation, Set<Parameter>> getter, String name) {
        return operations.stream().flatMap(o -> getter.apply(o).stream())
                .filter(p -> p.getName().toString().equals(name))
                .peek(p -> assertTrue(p.isRequired())).map(Object::getClass).collect(Collectors.toSet());
    }
}
