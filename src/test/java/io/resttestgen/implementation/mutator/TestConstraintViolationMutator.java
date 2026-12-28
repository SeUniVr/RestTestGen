package io.resttestgen.implementation.mutator;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.ParameterFactory;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.implementation.mutator.parameter.ConstraintViolationParameterMutator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mutated values always violate a constraint, without violating the type.
 */
public class TestConstraintViolationMutator {

    private static final int REPETITIONS = 200;
    private static ConstraintViolationParameterMutator mutator;

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-properties"));
        mutator = new ConstraintViolationParameterMutator();
    }

    @Test
    public void testMinimum() {
        for (double minimum : new double[]{0, 1, -10, 1900}) {
            assertMutated(Map.of("type", "integer", "minimum", minimum), 2000L,
                    value -> value instanceof Long && (long) value < minimum && (long) value >= minimum - 10);
        }
        assertMutated(Map.of("type", "number", "minimum", 0.5), 1.5, value -> (double) value < 0.5);
    }

    @Test
    public void testMaximum() {
        for (double maximum : new double[]{0, 100, -10}) {
            assertMutated(Map.of("type", "integer", "maximum", maximum), -20L,
                    value -> value instanceof Long && (long) value > maximum && (long) value <= maximum + 10);
        }
        assertMutated(Map.of("type", "number", "maximum", 0.5), 0.1, value -> (double) value > 0.5);
    }

    @Test
    public void testBothBounds() {
        assertMutated(Map.of("type", "integer", "minimum", 1.0, "maximum", 5.0), 3L,
                value -> (long) value < 1 || (long) value > 5);
    }

    @Test
    public void testExclusiveBounds() {
        assertMutated(Map.of("type", "integer", "minimum", 0.0, "exclusiveMinimum", true), 3L, value -> (long) value <= 0);
        assertMutated(Map.of("type", "integer", "maximum", 9.0, "exclusiveMaximum", true), 3L, value -> (long) value >= 9);
    }

    @Test
    public void testLength() {
        assertMutated(Map.of("type", "string", "minLength", 1.0), "value", value -> value.toString().isEmpty());
        assertMutated(Map.of("type", "string", "minLength", 3.0), "value", value -> value.toString().length() < 3);
        assertMutated(Map.of("type", "string", "maxLength", 5.0), "value", value -> value.toString().length() > 5);
        assertMutated(Map.of("type", "string", "minLength", 3.0, "maxLength", 5.0), "value",
                value -> value.toString().length() < 3 || value.toString().length() > 5);
    }

    @Test
    public void testPathParametersAreNeverEmpty() {
        assertFalse(mutator.isParameterMutable(path(parameter(Map.of("type", "string", "minLength", 1.0), "value"))));
        for (int i = 0; i < REPETITIONS; i++) {
            LeafParameter parameter = path(parameter(Map.of("type", "string", "minLength", 3.0), "value"));
            int length = mutator.mutate(parameter).getValue().toString().length();
            assertTrue(length == 1 || length == 2);
        }
    }

    @Test
    public void testEnum() {
        assertMutated(Map.of("type", "string", "enum", new ArrayList<>(List.of("a", "b"))), "a", value -> !List.of("a", "b").contains(value));
        assertMutated(Map.of("type", "integer", "enum", new ArrayList<>(List.of(1.0, 2.0))), 1L,
                value -> ((Number) value).doubleValue() != 1 && ((Number) value).doubleValue() != 2);
        assertMutated(Map.of("type", "boolean", "enum", new ArrayList<>(List.of(true))), true, value -> value.equals(false));
    }

    @Test
    public void testNotMutable() {
        assertFalse(mutator.isParameterMutable(parameter(Map.of("type", "boolean", "enum", new ArrayList<>(List.of(true, false))), true)));
        assertFalse(mutator.isParameterMutable(parameter(Map.of("type", "string"), "value")));
        assertFalse(mutator.isParameterMutable(parameter(Map.of("type", "integer"), 1L)));

        // No integers above the maximum can be represented
        assertFalse(mutator.isParameterMutable(parameter(Map.of("type", "integer", "maximum", (double) Long.MAX_VALUE), 1L)));
    }

    private static void assertMutated(Map<String, Object> schema, Object value, Predicate<Object> isInvalid) {
        for (int i = 0; i < REPETITIONS; i++) {
            LeafParameter parameter = parameter(schema, value);
            assertTrue(mutator.isParameterMutable(parameter));
            mutator.mutate(parameter);
            assertTrue(isInvalid.test(parameter.getConcreteValue()), schema + " gave " + parameter.getConcreteValue());
        }
    }

    private static LeafParameter parameter(Map<String, Object> schema, Object value) {
        LeafParameter parameter = (LeafParameter) ParameterFactory.getParameter(new HashMap<>(schema), "parameter");
        parameter.setValueManually(value);
        return parameter;
    }

    private static LeafParameter path(LeafParameter parameter) {
        parameter.setLocation(ParameterLocation.PATH);
        return parameter;
    }
}
