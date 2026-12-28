package io.resttestgen.implementation.parametervalueprovider.single;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.*;
import io.resttestgen.core.helper.ExtendedRandom;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;
import kotlin.Pair;

import java.util.EnumSet;
import java.util.Set;

/**
 * Generates a random value for the given parameter in a narrower bound. For examples, numbers are not picked from the
 * range (-MAX, +MAX), but rather from something narrower like (0, 120).
 */
public class NarrowRandomParameterValueProvider extends ParameterValueProvider {

    private static final Set<ParameterTypeFormat> INTEGER_FORMATS = EnumSet.of(ParameterTypeFormat.INT8,
            ParameterTypeFormat.INT16, ParameterTypeFormat.INT32, ParameterTypeFormat.INT64, ParameterTypeFormat.UINT8,
            ParameterTypeFormat.UINT16, ParameterTypeFormat.UINT32, ParameterTypeFormat.UINT64);
    private static final double NUMBER_LOWER_BOUND = -10.0;
    private static final double NUMBER_UPPER_BOUND = 150.0;

    @Override
    public Pair<ParameterValueProvider, Object> provideValueFor(LeafParameter leafParameter) {
        return new Pair<>(this, generateValueFor(leafParameter));
    }

    private Object generateValueFor(LeafParameter leafParameter) {

        // Narrow random provider can only be applied to numbers
        if (leafParameter instanceof NumberParameter) {
            return generateCompliantNumber((NumberParameter) leafParameter);
        } else {
            RandomParameterValueProvider randomParameterValueProvider = new RandomParameterValueProvider();
            return randomParameterValueProvider.provideValueFor(leafParameter).getSecond();
        }
    }

    private Number generateCompliantNumber(NumberParameter parameter) {

        // Get the actual format, or infer it
        ParameterTypeFormat format = parameter.getOrInferFormat();

        // Use the defined bounds, or those of the integer formats
        boolean isIntegerFormat = INTEGER_FORMATS.contains(parameter.getFormat());
        Double minimum = parameter.getMinimum() != null || !isIntegerFormat ?
                parameter.getMinimum() : Double.valueOf(parameter.getMinimumRepresentableValue());
        Double maximum = parameter.getMaximum() != null || !isIntegerFormat ?
                parameter.getMaximum() : Double.valueOf(parameter.getMaximumRepresentableValue());

        // If the ranges do not overlap, shift the narrow one next to the defined bound
        double shift = 0;
        if (minimum != null && minimum >= NUMBER_UPPER_BOUND) {
            shift = minimum - NUMBER_LOWER_BOUND;
        } else if (maximum != null && maximum <= NUMBER_LOWER_BOUND) {
            shift = maximum - NUMBER_UPPER_BOUND;
        }
        double lowerBound = NUMBER_LOWER_BOUND + shift;
        double upperBound = NUMBER_UPPER_BOUND + shift;

        // Use restrictive values, unless defined min and max are more restrictive
        double min = minimum == null ? lowerBound : Math.max(lowerBound, minimum);
        double max = maximum == null ? upperBound : Math.min(upperBound, maximum);

        // If the parameter is a double
        if (format == ParameterTypeFormat.DOUBLE) {

            // Exclude values if minimum or maximum are exclusive
            min = parameter.isExclusiveMinimum() ? min + Double.MIN_VALUE : min;
            max = parameter.isExclusiveMaximum() ? max - Double.MIN_VALUE : max;

            // Generate and return the value
            return random().nextDoubl(min, Math.max(min, max));
        }

        // If the parameter is a float
        else if (format == ParameterTypeFormat.FLOAT) {

            // Exclude values if minimum or maximum are exclusive
            min = parameter.isExclusiveMinimum() ? min + Float.MIN_VALUE : min;
            max = parameter.isExclusiveMaximum() ? max - Float.MIN_VALUE : max;

            double value = random().nextDoubl(min, Math.max(min, max));

            // Cut decimal digits with 50% probability, unless the cut value is out of the bounds
            if (random().nextBoolean()) {
                int decimalDigits = random().nextLength(0, 5);
                double cutValue = Math.floor(value * Math.pow(10, decimalDigits)) / Math.pow(10, decimalDigits);
                if (cutValue >= min && cutValue <= max) {
                    value = cutValue;
                }
            }

            return (float) value;
        }

        // If the parameter is an integer or long
        else {

            return RandomParameterValueProvider.generateCompliantInteger(parameter, format, min, max);
        }
    }

    /**
     * Not stored in a field, because the environment can be set up again after this class is loaded.
     */
    private static ExtendedRandom random() {
        return Environment.getInstance().getRandom();
    }
}
