package io.resttestgen.implementation.mutator.parameter;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.leaves.BooleanParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.helper.ExtendedRandom;
import io.resttestgen.core.testing.mutator.ParameterMutator;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProviderCachedFactory;
import io.resttestgen.implementation.parametervalueprovider.ParameterValueProviderType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;

public class ConstraintViolationParameterMutator extends ParameterMutator {

    private static final Logger logger = LogManager.getLogger(ConstraintViolationParameterMutator.class);
    private static final ParameterValueProvider valueProvider =
            ParameterValueProviderCachedFactory.getParameterValueProvider(ParameterValueProviderType.RANDOM);

    private static final int MAX_ENUM_ATTEMPTS = 10;
    private static final int MAX_DISTANCE_FROM_BOUND = 10;

    @Override
    public boolean isParameterMutable(Parameter parameter) {
        if (!(parameter instanceof LeafParameter) || parameter.getValue() == null ||
                ((LeafParameter) parameter).getConcreteValue() == null) {
            return false;
        }

        // Only parameters with at least one invalid value are mutable
        if (isEnum(parameter)) {
            return !(parameter instanceof BooleanParameter) || !(isInEnum(parameter, true) && isInEnum(parameter, false));
        } else if (parameter instanceof StringParameter) {
            return canBeTooShort((StringParameter) parameter) || canBeTooLong((StringParameter) parameter);
        } else if (parameter instanceof NumberParameter) {
            return !getValuesOutOfBounds((NumberParameter) parameter, 1).isEmpty();
        }

        // Others parameters are not mutable
        return false;
    }

    @Override
    public Parameter mutate(Parameter parameter) {
        if (isParameterMutable(parameter)) {
            if (isEnum(parameter)) {
                mutateEnum((LeafParameter) parameter);
            } else if (parameter instanceof StringParameter) {
                mutateString((StringParameter) parameter);
            } else if (parameter instanceof NumberParameter) {
                mutateNumber((NumberParameter) parameter);
            }
        } else {
            logger.warn("The provided parameter cannot be mutated because it does not provide constraints to violate.");
        }
        return parameter;
    }

    private static boolean isEnum(Parameter parameter) {
        return parameter.isEnum() && !parameter.getEnumValues().isEmpty();
    }

    /**
     * Numbers are compared by value, since the same number can be an integer or a double (e.g., 1 and 1.0).
     */
    private static boolean isInEnum(Parameter parameter, Object value) {
        return parameter.getEnumValues().stream().anyMatch(enumValue ->
                enumValue instanceof Number && value instanceof Number ?
                        ((Number) enumValue).doubleValue() == ((Number) value).doubleValue() :
                        enumValue.toString().equals(value.toString()));
    }

    /**
     * Assigns to the parameter a value outside the enum constraints
     * @param parameter the parameter to mutate
     */
    private void mutateEnum(LeafParameter parameter) {

        // Random values are very unlikely to belong to the enum values
        for (int i = 0; i < MAX_ENUM_ATTEMPTS; i++) {
            parameter.setValueWithProvider(valueProvider);
            Object value = parameter.getConcreteValue();
            if (value != null && !value.toString().isEmpty() && !isInEnum(parameter, value)) {
                return;
            }
        }

        // Otherwise, build a value from the enum values
        if (parameter instanceof BooleanParameter) {
            parameter.setValueManually(!isInEnum(parameter, true));
        } else if (parameter instanceof NumberParameter) {
            double maximum = parameter.getEnumValues().stream().filter(Number.class::isInstance)
                    .mapToDouble(value -> ((Number) value).doubleValue()).max().orElse(0);
            parameter.setValueManually(toParameterType((NumberParameter) parameter, Math.floor(maximum) + 1));
        } else {
            String value = parameter.getEnumValues().iterator().next().toString();
            while (isInEnum(parameter, value)) {
                value += nextLetters(1);
            }
            parameter.setValueManually(value);
        }
    }

    /**
     * Empty path parameters are not considered, because they change the endpoint (e.g., /pets/{petId} becomes /pets/).
     */
    private static boolean canBeTooShort(StringParameter parameter) {
        return parameter.getMinLength() != null && parameter.getMinLength() > getShortestLength(parameter);
    }

    private static boolean canBeTooLong(StringParameter parameter) {
        return parameter.getMaxLength() != null && parameter.getMaxLength() < Integer.MAX_VALUE - 1;
    }

    private static int getShortestLength(StringParameter parameter) {
        return parameter.getLocation() == ParameterLocation.PATH ? 1 : 0;
    }

    /**
     * String length is changed to violate length constraints
     * @param parameter the parameter to mutate
     */
    private void mutateString(StringParameter parameter) {

        ExtendedRandom random = Environment.getInstance().getRandom();

        // Save to this list the possible lengths of the mutated string
        List<Integer> lengths = new ArrayList<>();
        if (canBeTooShort(parameter)) {
            lengths.add(random.nextLength(getShortestLength(parameter), parameter.getMinLength() - 1));
        }
        if (canBeTooLong(parameter)) {
            lengths.add(random.nextLength(parameter.getMaxLength() + 1, Integer.MAX_VALUE));
        }

        // Choose a random length
        int length = random.nextElement(lengths).orElseThrow();

        // If the current value is longer, cut it. If it is shorter, add random letters
        String value = parameter.getConcreteValue().toString();
        parameter.setValueManually(value.length() > length ?
                value.substring(0, length) : value + nextLetters(length - value.length()));
    }

    private static String nextLetters(int length) {
        ExtendedRandom random = Environment.getInstance().getRandom();
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < length; i++) {
            letters.append((char) ('a' + random.nextInt(26)));
        }
        return letters.toString();
    }

    /**
     * Number value is changed to violate value constraints
     * @param parameter the parameter to mutate
     */
    private void mutateNumber(NumberParameter parameter) {
        ExtendedRandom random = Environment.getInstance().getRandom();
        List<Number> values = getValuesOutOfBounds(parameter, 1 + random.nextInt(MAX_DISTANCE_FROM_BOUND));
        random.nextElement(values).ifPresent(parameter::setValueManually);
    }

    /**
     * Get the values just outside the bounds, below the minimum and above the maximum. Bounds next to which there are no
     * representable values are ignored (e.g., the maximum of 64-bit integers).
     * @param parameter the parameter with the bounds.
     * @param distance the distance from the bounds, at least 1. If a bound is exclusive, 1 is the bound itself.
     * @return the values out of bounds, empty if there are none.
     */
    private static List<Number> getValuesOutOfBounds(NumberParameter parameter, int distance) {

        List<Number> values = new ArrayList<>();

        // Add a value lower than the minimum
        if (parameter.getMinimum() != null) {
            double minimum = parameter.getMinimum();
            values.add(toParameterType(parameter, parameter.isExclusiveMinimum() ?
                    Math.floor(minimum) - distance + 1 : Math.ceil(minimum) - distance));
        }

        // Add a value higher than the maximum
        if (parameter.getMaximum() != null) {
            double maximum = parameter.getMaximum();
            values.add(toParameterType(parameter, parameter.isExclusiveMaximum() ?
                    Math.ceil(maximum) + distance - 1 : Math.floor(maximum) + distance));
        }

        // Remove values that are still valid
        values.removeIf(parameter::isValueCompliant);
        return values;
    }

    /**
     * Integers must be written without decimals, otherwise they violate the type and not the bounds.
     */
    private static Number toParameterType(NumberParameter parameter, double value) {
        if (parameter.getType() == ParameterType.INTEGER) {
            return (long) value;
        }
        return value;
    }

    @Override
    public boolean isErrorMutator() {
        return true;
    }
}
