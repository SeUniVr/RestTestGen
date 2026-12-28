package io.resttestgen.implementation.parametervalueprovider.single;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.*;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.helper.ExtendedRandom;
import io.resttestgen.core.helper.PatternStringGenerator;
import io.resttestgen.core.helper.SampleFiles;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;
import kotlin.Pair;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Optional;

/**
 * Generates a random value for the given parameter.
 */
public class RandomParameterValueProvider extends ParameterValueProvider {

    private static final Logger logger = LogManager.getLogger(RandomParameterValueProvider.class);

    @Override
    public Pair<ParameterValueProvider, Object> provideValueFor(LeafParameter leafParameter) {
        return new Pair<>(this, generateValueFor(leafParameter));
    }

    private Object generateValueFor(LeafParameter leafParameter) {

        if (leafParameter instanceof StringParameter) {
            return generateCompliantString((StringParameter) leafParameter);
        } else if (leafParameter instanceof NumberParameter) {
            return generateCompliantNumber((NumberParameter) leafParameter);
        } else if (leafParameter instanceof BooleanParameter) {
            return random().nextBoolean();
        } else if (leafParameter instanceof NullParameter) {
            return null;
        } else {
            // Null values are not sent, so they are only possible for optional parameters
            boolean canBeNull = !leafParameter.isRequired() && !(leafParameter.getParent() instanceof ArrayParameter);
            switch (random().nextInt(0, canBeNull ? 5 : 4)) {
                case 0:
                    return random().nextString();
                case 1:
                    return random().nextInt();
                case 2:
                    return random().nextDoubl(-100000., 100000.);
                case 3:
                    return random().nextBoolean();
                default:
                    return null;
            }
        }
    }

    private String generateCompliantString(StringParameter parameter) {

        // Upload valid files in 90% of the cases, random content otherwise
        if (SampleFiles.isFile(parameter)) {
            Optional<String> file = random().nextInt(10) < 9 ? SampleFiles.choose(parameter, random()) : Optional.empty();
            return file.orElseGet(() -> parameter.getFormat() == ParameterTypeFormat.BYTE ? random().nextBase64() : random().nextBinaryString());
        }

        // If pattern (regex) is provided for the string, use it with 80% probability
        if (parameter.getPattern() != null && !parameter.getPattern().isEmpty() && random().nextInt(10) < 8) {

            Optional<String> generated = PatternStringGenerator.generate(parameter.getPattern(), parameter.getMinLength(),
                    parameter.getMaxLength(), random());
            if (generated.isPresent()) {
                logger.debug("Generated this string from regex: {}", generated.get());
                return generated.get();
            }
        }

        // Use the format of the parameter in 90% of the cases
        if (random().nextInt(10) < 9) {
            for (int i = 0; i < ExtendedRandom.MAX_ATTEMPTS_FOR_LENGTH; i++) {
                ParameterTypeFormat format = parameter.inferFormat();
                String generatedString = generateStringWithFormat(parameter, format);
                if (generatedString == null) {
                    break;
                }

                // If no value complies with both, only a declared format prevails on the length
                boolean isLastAttempt = i == ExtendedRandom.MAX_ATTEMPTS_FOR_LENGTH - 1;
                if (ExtendedRandom.isLengthWithin(generatedString, parameter.getMinLength(), parameter.getMaxLength()) ||
                        (isLastAttempt && format == parameter.getFormat())) {
                    return generatedString;
                }
            }
        }

        // Generate a random string in multiple formats
        return random().nextString(parameter.getMinLength(), parameter.getMaxLength());
    }

    /**
     * Generates a string with the given format.
     * @return the generated string, or null if there is no generator for the format.
     */
    private String generateStringWithFormat(StringParameter parameter, ParameterTypeFormat format) {

        // Use standard dates more often if the format is declared, and not inferred
        boolean isDateDeclared = parameter.getFormat() == ParameterTypeFormat.DATE ||
                parameter.getFormat() == ParameterTypeFormat.DATE_TIME;
        boolean useStandardDates = random().nextInt(10) < (isDateDeclared ? 8 : 5);

        switch (format) {
            case BYTE:
                return random().nextBase64();
            case BINARY:
                return random().nextBinaryString();
            case DATE:
                return useStandardDates ? random().nextStandardDate() : random().nextDateInOtherFormat();
            case DATE_TIME:
                return useStandardDates ? random().nextStandardDateTime() : random().nextDateTimeInOtherFormat();
            case TIME:
                return generateTime();
            case DURATION:
                return generateDuration(parameter.getFormat() == ParameterTypeFormat.DURATION);
            case PASSWORD:
                return random().nextRandomString(random().nextLength(parameter.getMinLength(), parameter.getMaxLength()));
            case HOSTNAME:
                return random().nextDomain(true);
            case URI:
                return random().nextURI();
            case UUID:
                return random().nextUUID();
            case IPV4:
                return random().nextIPV4();
            case IPV6:
                return random().nextIPV6();
            case EMAIL:
                return random().nextEmail();
            case PHONE:
                return random().nextPhoneNumber();
            case IBAN:
                return random().nextIBAN();
            case SSN:
                return random().nextSSN();
            case LOCATION:
                return random().nextLocation();
            // TODO Add Fiscal Code
            default:
                return null;
        }
    }

    /**
     * Generates a time, mostly without the time zone, since many APIs do not accept the standard format (e.g.,
     * 17:18:03Z).
     * @return the generated time.
     */
    private String generateTime() {
        switch (random().nextInt(4)) {
            case 0:
                return random().nextStandardTime();
            case 1:
                return random().nextShortTime();
            default:
                return random().nextTime();
        }
    }

    /**
     * @param isDeclared true if the format is declared, false if it is inferred from the name.
     * @return a duration, mostly in the standard format (e.g., PT1M30S) only if the format is declared.
     */
    private String generateDuration(boolean isDeclared) {
        int choice = random().nextInt(20);
        if (choice < (isDeclared ? 16 : 5)) {
            return random().nextStandardDuration();
        }
        return isDeclared || choice < 15 ? random().nextTimeDuration() : random().nextShortTime();
    }

    private Number generateCompliantNumber(NumberParameter parameter) {

        // Get the actual format, or infer it
        ParameterTypeFormat format = parameter.getOrInferFormat();

        // If the parameter is a double
        if (format == ParameterTypeFormat.DOUBLE) {

            // Set min and max value, if defined
            double min = parameter.getMinimum() != null ? parameter.getMinimum() : -Double.MAX_VALUE;
            double max = parameter.getMaximum() != null ? parameter.getMaximum() : Double.MAX_VALUE;

            // Exclude values if minimum or maximum are exclusive
            min = parameter.isExclusiveMinimum() ? min + Double.MIN_VALUE : min;
            max = parameter.isExclusiveMaximum() ? max - Double.MIN_VALUE : max;

            // If min is not less than max, reset one of the two variables randomly
            if (min > max) {
                if (random().nextBoolean()) {
                    min = -Double.MAX_VALUE;
                } else {
                    max = Double.MAX_VALUE;
                }
            }

            // If min and max are still the same, just use that value
            if (min == max) {
                return min;
            }

            // Generate and return the value
            return random().nextDoubl(min, max);
        }

        // If the parameter is a float
        else if (format == ParameterTypeFormat.FLOAT) {

            // Set min and max value, if defined
            float min = parameter.getMinimum() != null ? parameter.getMinimum().floatValue() : -Float.MAX_VALUE;
            float max = parameter.getMaximum() != null ? parameter.getMaximum().floatValue() : Float.MAX_VALUE;

            // Exclude values if minimum or maximum are exclusive
            min = parameter.isExclusiveMinimum() ? min + Float.MIN_VALUE : min;
            max = parameter.isExclusiveMaximum() ? max - Float.MIN_VALUE : max;

            // If min is not less than max, reset one of the two variables randomly
            if (min > max) {
                if (random().nextBoolean()) {
                    min = -Float.MAX_VALUE;
                } else {
                    max = Float.MAX_VALUE;
                }
            }

            // If min and max are still the same, just use that value
            if (min == max) {
                return min;
            }

            return random().nextFloa(min, max);
        }

        // If the parameter is an integer or long
        else {

            // Use the defined bounds, or the bounds of the format
            double min = parameter.getMinimum() != null ? parameter.getMinimum() : parameter.getMinimumRepresentableValue();
            double max = parameter.getMaximum() != null ? parameter.getMaximum() : parameter.getMaximumRepresentableValue();

            return generateCompliantInteger(parameter, format, min, max);
        }
    }

    /**
     * Generates a random integer between min and max, both included unless exclusive in the parameter. If there is no
     * integer in the range (e.g., 0.5-0.7), generates the closest one for integer parameters, a decimal otherwise.
     * @param parameter the parameter to generate the value for.
     * @param format the actual or inferred format of the parameter.
     * @param min the minimum value.
     * @param max the maximum value, ignored if less than the minimum.
     * @return the generated number.
     */
    static Number generateCompliantInteger(NumberParameter parameter, ParameterTypeFormat format, double min, double max) {
        max = Math.max(min, max);

        // Round the bounds to the integers inside the range
        long low = (long) (parameter.isExclusiveMinimum() ? Math.floor(min) + 1 : Math.ceil(min));
        long high = (long) (parameter.isExclusiveMaximum() ? Math.ceil(max) - 1 : Math.floor(max));

        if (low > high) {
            if (parameter.getType() != ParameterType.INTEGER) {
                return random().nextDoubl(min, max);
            }
            low = high = Math.round(min);
        }

        long value = random().nextLongInclusive(low, high);

        // Return a long if required by the format, or if the bounds do not fit an integer
        if (format == ParameterTypeFormat.INT64 || format == ParameterTypeFormat.UINT64 ||
                low < Integer.MIN_VALUE || high > Integer.MAX_VALUE) {
            return value;
        }
        return (int) value;
    }

    /**
     * Not stored in a field, because the environment can be set up again after this class is loaded.
     */
    private static ExtendedRandom random() {
        return Environment.getInstance().getRandom();
    }
}
