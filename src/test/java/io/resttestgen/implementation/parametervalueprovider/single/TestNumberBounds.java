package io.resttestgen.implementation.parametervalueprovider.single;

import com.google.gson.Gson;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.helper.ExtendedRandom;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Random numbers are within the bounds of the parameter, also when the bounds are narrow, equal, or far from the
 * range of the narrow provider.
 */
public class TestNumberBounds {

    private static final int DRAWS = 1000;

    private static final List<String> SCHEMAS = List.of(
            "{type: integer, minimum: 1900}",
            "{type: integer, minimum: 1900, maximum: 2100}",
            "{type: integer, maximum: -50}",
            "{type: integer, minimum: 5, maximum: 5}",
            "{type: integer, minimum: 1.5, maximum: 4.5}",
            "{type: integer, minimum: 150, exclusiveMinimum: true}",
            "{type: integer, minimum: 10, maximum: 12, exclusiveMinimum: true, exclusiveMaximum: true}",
            "{type: integer, format: uint32, minimum: 0}",
            "{type: integer, format: int64, minimum: 3000000000}",
            "{type: number, minimum: 0.5, maximum: 0.7}",
            "{type: number, format: float, minimum: 5, maximum: 5}",
            "{type: number, format: float, minimum: 1900}",
            "{type: number, format: double, minimum: 1900}"
    );

    @BeforeAll
    public static void setUp() {
        if (Environment.getInstance().getRandom() == null) {
            Environment.getInstance().setRandom(new ExtendedRandom());
        }
    }

    @Test
    public void testWithinBounds() throws Exception {
        for (String schema : SCHEMAS) {
            NumberParameter parameter = parameter(schema);
            for (ParameterValueProvider provider : providers()) {
                for (Object value : draw(provider, parameter)) {
                    assertTrue(parameter.isValueCompliant(value),
                            schema + ", " + provider.getClass().getSimpleName() + ": " + value);
                }
            }
        }
    }

    @Test
    public void testWithinBoundsOfFormat() throws Exception {
        for (Map.Entry<String, List<Integer>> bounds : Map.of("int8", List.of(-128, 127), "uint8", List.of(0, 255),
                "uint16", List.of(0, 65535)).entrySet()) {
            for (String minimum : List.of("", ", minimum: 100")) {
                NumberParameter parameter = parameter("{type: integer, format: " + bounds.getKey() + minimum + "}");
                for (ParameterValueProvider provider : providers()) {
                    for (Object value : draw(provider, parameter)) {
                        long number = ((Number) value).longValue();
                        assertTrue(number >= bounds.getValue().get(0) && number <= bounds.getValue().get(1),
                                bounds.getKey() + ", " + provider.getClass().getSimpleName() + ": " + value);
                    }
                }
            }
        }
    }

    @Test
    public void testIntegersWithoutFormatFitInteger() throws Exception {
        for (ParameterValueProvider provider : providers()) {
            for (Object value : draw(provider, parameter("{type: integer}"))) {
                assertInstanceOf(Integer.class, value);
            }
        }
    }

    @Test
    public void testMaximumIncluded() throws Exception {
        for (ParameterValueProvider provider : providers()) {
            assertEquals(Set.of(1, 2), draw(provider, parameter("{type: integer, minimum: 1, maximum: 2}")));
        }
    }

    @Test
    public void testClosestIntegerIfNoneInRange() throws Exception {
        for (ParameterValueProvider provider : providers()) {
            assertEquals(Set.of(1), draw(provider, parameter("{type: integer, minimum: 0.5, maximum: 0.7}")));
        }
    }

    @Test
    public void testMinimumUsedIfGreaterThanMaximum() throws Exception {
        for (ParameterValueProvider provider : providers()) {
            assertEquals(Set.of(20), draw(provider, parameter("{type: integer, minimum: 20, maximum: 10}")));
        }
    }

    @Test
    public void testNarrowRangeKeptWhenCompliant() throws Exception {
        for (Object value : draw(new NarrowRandomParameterValueProvider(), parameter("{type: integer, minimum: 1}"))) {
            assertTrue((int) value >= 1 && (int) value <= 150);
        }
    }

    @Test
    public void testNarrowRangeShiftedNextToBound() throws Exception {
        for (Object value : draw(new NarrowRandomParameterValueProvider(), parameter("{type: integer, minimum: 1900}"))) {
            assertTrue((int) value >= 1900 && (int) value <= 2060);
        }
    }

    @Test
    public void testLongInclusiveWithoutOverflow() {
        ExtendedRandom random = Environment.getInstance().getRandom();
        assertEquals(Long.MAX_VALUE, random.nextLongInclusive(Long.MAX_VALUE, Long.MAX_VALUE));
        assertDoesNotThrow(() -> random.nextLongInclusive(Long.MIN_VALUE, Long.MAX_VALUE));
    }

    private static List<ParameterValueProvider> providers() {
        return List.of(new RandomParameterValueProvider(), new NarrowRandomParameterValueProvider());
    }

    @SuppressWarnings("unchecked")
    private static NumberParameter parameter(String schema) {
        return new NumberParameter((Map<String, Object>) new Gson().fromJson(schema, Map.class), "number");
    }

    private static Set<Object> draw(ParameterValueProvider provider, NumberParameter parameter) throws Exception {
        Set<Object> values = new HashSet<>();
        for (int i = 0; i < DRAWS; i++) {
            values.add(provider.provideValueFor(parameter).getSecond());
        }
        return values;
    }
}
