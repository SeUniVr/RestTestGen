package io.resttestgen.implementation.parametervalueprovider.single;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.implementation.fuzzer.ExperienceFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DescriptionParameterValueProviderTest {

    private static Collection<LeafParameter> parameters;
    private final DescriptionParameterValueProvider provider = new DescriptionParameterValueProvider();

    @BeforeAll
    public static void setUp() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("values-in-description"));
        parameters = environment.getOpenAPI().getOperations().stream().findFirst().get().getLeaves();
    }

    @Test
    public void testQuotedValues() {
        assertValues("singleQuotes", "asc", "desc");
        assertValues("doubleQuotes", "asc", "desc");
        assertValues("backticks", "asc", "desc");
        assertValues("mixed", "second", "first");
    }

    @Test
    public void testNoValues() {
        assertValues("unclosed");
        assertValues("noValues");
        assertValues("noDescription");
    }

    /**
     * Values of another type can not be assigned to the parameter.
     */
    @Test
    public void testValuesOfAnotherType() {
        assertValues("wordsInInteger");
        assertValues("numbersInInteger", "10", "20");
        assertValues("wordsInBoolean");
    }

    @Test
    public void testRequiredParametersHaveValue() {
        Operation operation = Environment.getInstance().getOpenAPI().getOperations().iterator().next();
        List<TestSequence> sequences = new ArrayList<>(new NominalFuzzer(operation).generateTestSequences(200));
        sequences.addAll(new ExperienceFuzzer(operation).generateTestSequences(200));
        for (TestSequence sequence : sequences) {
            for (LeafParameter leaf : sequence.getFirst().getFuzzedOperation().getLeaves()) {
                assertTrue(!leaf.isRequired() || leaf.getConcreteValue() != null, leaf.getName().toString());
            }
        }
    }

    private void assertValues(String name, Object... expected) {
        LeafParameter parameter = parameters.stream()
                .filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
        assertEquals(List.of(expected), List.copyOf(provider.collectValuesFor(parameter)), name);
    }
}
