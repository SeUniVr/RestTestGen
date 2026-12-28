package io.resttestgen.implementation.parametervalueprovider.multi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProviderCachedFactory;
import io.resttestgen.core.testing.parametervalueprovider.ValueNotAvailableException;
import io.resttestgen.implementation.parametervalueprovider.ParameterValueProviderType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

import static io.resttestgen.implementation.parametervalueprovider.ParameterValueProviderType.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The sources of values are chosen in proportion to the successful requests observed with each of them.
 */
public class TestExperienceDrivenChoice {

    private static final int CHOICES = 10000;

    private LeafParameter limit;

    @BeforeEach
    public void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("defaults"));
        limit = Environment.getInstance().getOpenAPI().getOperations().stream().filter(o -> o.getEndpoint().equals("/a"))
                .flatMap(o -> o.getLeaves().stream()).filter(l -> l.getName().toString().equals("limit")).findFirst().orElseThrow();
    }

    @Test
    public void testProportionalChoice() throws ValueNotAvailableException {
        testShares(Map.of(DEFAULT, 99, RANDOM, 1), Map.of(DEFAULT, 0.99, RANDOM, 0.01));
    }

    @Test
    public void testProportionalChoiceReversed() throws ValueNotAvailableException {
        testShares(Map.of(DEFAULT, 1, RANDOM, 99), Map.of(DEFAULT, 0.01, RANDOM, 0.99));
    }

    @Test
    public void testManySources() throws ValueNotAvailableException {
        testShares(Map.of(DEFAULT, 5, NARROW_RANDOM, 3, RANDOM, 2), Map.of(DEFAULT, 0.5, NARROW_RANDOM, 0.3, RANDOM, 0.2));
    }

    @Test
    public void testSourcesWithoutValuesAreIgnored() throws ValueNotAvailableException {
        testShares(Map.of(ENUM, 90, DEFAULT, 6, RANDOM, 4), Map.of(DEFAULT, 0.6, RANDOM, 0.4));
    }

    private void testShares(Map<ParameterValueProviderType, Integer> observations, Map<ParameterValueProviderType, Double> expected) throws ValueNotAvailableException {
        observations.forEach((type, count) -> {
            for (int i = 0; i < count; i++) {
                Environment.getInstance().getExperience().addParameterValueObservation(limit, ParameterValueProviderCachedFactory.getParameterValueProvider(type));
            }
        });

        // Never ignore the experience
        ExperienceDrivenMultiParameterValueProvider provider = new ExperienceDrivenMultiParameterValueProvider();
        provider.setEpsilon(0);

        Map<ParameterValueProviderType, Integer> choices = new EnumMap<>(ParameterValueProviderType.class);
        for (int i = 0; i < CHOICES; i++) {
            choices.merge(getTypeFromProvider(provider.provideValueFor(limit).getFirst()), 1, Integer::sum);
        }
        assertEquals(expected.keySet(), choices.keySet());
        expected.forEach((type, share) -> assertEquals(share, (double) choices.get(type) / CHOICES, 0.03, type + " in " + choices));
    }
}
