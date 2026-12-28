package io.resttestgen.implementation.helper;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.implementation.fuzzer.ExperienceFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The generated requests satisfy the dependencies declared with x-dependencies.
 */
public class TestInterParameterDependencies {

    private static final int REQUESTS = 400;

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("inter-parameter-dependencies"));
    }

    @Test
    public void testOr() {
        assertEquals(Set.of(1, 2, 3), getNumbersOfParameters("Or"));
    }

    @Test
    public void testOnlyOne() {
        assertEquals(Set.of(1), getNumbersOfParameters("OnlyOne"));
    }

    @Test
    public void testAllOrNone() {
        assertEquals(Set.of(0, 3), getNumbersOfParameters("AllOrNone"));
    }

    @Test
    public void testZeroOrOne() {
        assertEquals(Set.of(0, 1), getNumbersOfParameters("ZeroOrOne"));
    }

    @Test
    public void testRequiresPresence() {
        Set<Set<String>> combinations = new HashSet<>();
        for (Map<String, String> request : generate("requires-presence")) {
            assertTrue(!request.containsKey("a") || request.containsKey("b"), request.toString());
            assertTrue(!request.containsKey("c") || request.containsKey("d"), request.toString());
            combinations.add(request.keySet());
        }

        // The other parameter can also be alone
        assertTrue(combinations.containsAll(Set.of(Set.of(), Set.of("b"), Set.of("d"), Set.of("a", "b"), Set.of("c", "d"))), combinations.toString());
    }

    @Test
    public void testRequiresValue() {
        Set<String> kinds = new TreeSet<>();
        boolean isFormatFree = false;
        for (Map<String, String> request : generate("requires-value")) {
            String kind = request.getOrDefault("kind", "");
            kinds.add(kind);
            assertTrue(!kind.equals("book") || "pdf".equals(request.get("format")), request.toString());
            assertTrue(!kind.equals("film") || "5".equals(request.get("pages")), request.toString());
            isFormatFree |= !kind.equals("book") && !"pdf".equals(request.get("format"));
        }
        assertTrue(kinds.containsAll(Set.of("", "book", "film", "other")), kinds.toString());
        assertTrue(isFormatFree);
    }

    @Test
    public void testRequiresLongValue() {
        Set<String> accounts = new TreeSet<>();
        for (Map<String, String> request : generate("requires-long")) {
            String account = request.getOrDefault("account", "");
            accounts.add(account);
            assertTrue(!account.equals("3000000000") || "9007199254740993".equals(request.get("owner")), request.toString());
        }
        assertTrue(accounts.contains("3000000000"));
        assertTrue(accounts.size() > 1);
    }

    /**
     * A condition on a parameter that is not in the operation never holds.
     */
    @Test
    public void testRequiresOfUnknownParameter() {
        assertTrue(generate("requires-unknown").stream().anyMatch(request -> !request.containsKey("a")));
    }

    private static Set<Integer> getNumbersOfParameters(String operationId) {
        Set<Integer> numbers = new TreeSet<>();
        for (Map<String, String> request : generate(operationId)) {
            numbers.add(request.size());
        }
        return numbers;
    }

    /**
     * @return the name and the value of the parameters of each generated request.
     */
    private static List<Map<String, String>> generate(String operationId) {
        Operation operation = Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals(operationId)).findFirst().orElseThrow();
        List<TestSequence> sequences = new ArrayList<>(new NominalFuzzer(operation).generateTestSequences(REQUESTS));
        sequences.addAll(new ExperienceFuzzer(operation).generateTestSequences(REQUESTS));
        List<Map<String, String>> requests = new ArrayList<>();
        for (TestSequence sequence : sequences) {
            Map<String, String> parameters = new TreeMap<>();
            for (Parameter parameter : sequence.getFirst().getFuzzedOperation().getQueryParameters()) {
                boolean isSent = parameter instanceof ArrayParameter ? !((ArrayParameter) parameter).getElements().isEmpty() :
                        ((LeafParameter) parameter).getConcreteValue() != null;
                if (isSent) {
                    parameters.put(parameter.getName().toString(), parameter instanceof ArrayParameter ? "" :
                            ((LeafParameter) parameter).getConcreteValue().toString());
                }
            }
            requests.add(parameters);
        }
        return requests;
    }
}
