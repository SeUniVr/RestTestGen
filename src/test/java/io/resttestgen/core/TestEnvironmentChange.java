package io.resttestgen.core;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Configuration;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.helper.ExtendedRandom;
import io.resttestgen.core.openapi.OpenApiIssueWriter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.implementation.fuzzer.ExperienceFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.parametervalueprovider.single.NarrowRandomParameterValueProvider;
import io.resttestgen.implementation.parametervalueprovider.single.RandomParameterValueProvider;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Classes that are already loaded use the random generator and the configuration of the current environment.
 */
public class TestEnvironmentChange {

    @Test
    public void testRandomGenerator() throws Exception {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("arrays-and-objects"));
        Operation operation = environment.getOpenAPI().getOperations().stream()
                .filter(o -> o.getEndpoint().startsWith("/limits")).findFirst().orElseThrow();
        LeafParameter number = operation.getReferenceLeaves().stream()
                .filter(NumberParameter.class::isInstance).findFirst().orElseThrow();

        // The first use loads the classes
        new NominalFuzzer(operation).generateTestSequences(1);
        new ExperienceFuzzer(operation).generateTestSequences(1);

        // Without a generator, nothing can be generated
        ExtendedRandom random = environment.getRandom();
        environment.setRandom(null);
        try {
            assertThrows(NullPointerException.class, () -> new RandomParameterValueProvider().provideValueFor(number));
            assertThrows(NullPointerException.class, () -> new NarrowRandomParameterValueProvider().provideValueFor(number));
        } finally {
            environment.setRandom(random);
        }
        assertNotNull(new RandomParameterValueProvider().provideValueFor(number));

        CountingRandom counting = new CountingRandom();
        environment.setRandom(counting);
        new NarrowRandomParameterValueProvider().provideValueFor(number);
        assertTrue(counting.calls > 0);
    }

    @Test
    public void testConfiguration() throws IOException {
        for (String session : new String[]{"test-environment-change-1", "test-environment-change-2"}) {
            Configuration configuration = Configuration.defaultConfiguration();
            configuration.setTestingSessionName(session);
            Starter.initEnvironment(configuration, ApiUnderTest.loadTestApiFromFile("arrays-and-objects"));
            OpenApiIssueWriter.writeIssue("issue of " + session);
            assertTrue(Files.readAllLines(Path.of(configuration.getOutputPath() + session, "specification-issues.txt"))
                    .contains("issue of " + session));
        }
    }

    private static class CountingRandom extends ExtendedRandom {

        private int calls = 0;

        @Override
        protected int next(int bits) {
            calls++;
            return super.next(bits);
        }
    }
}
