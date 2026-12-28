package io.resttestgen.implementation.mutator.parameter;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.BooleanParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.helper.ExtendedRandom;
import io.resttestgen.core.helper.MultipartRequestBody;
import io.resttestgen.core.helper.ObjectHelper;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.helper.SampleFiles;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.mutator.ParameterMutator;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProviderCachedFactory;
import io.resttestgen.implementation.parametervalueprovider.ParameterValueProviderType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class WrongTypeParameterMutator extends ParameterMutator {

    private static final Logger logger = LogManager.getLogger(WrongTypeParameterMutator.class);

    private final ParameterValueProvider valueProvider = ParameterValueProviderCachedFactory.getParameterValueProvider(ParameterValueProviderType.RANDOM);

    @Override
    public boolean isParameterMutable(Parameter parameter) {
        return (parameter instanceof StringParameter || parameter instanceof NumberParameter ||
                parameter instanceof BooleanParameter) && ((LeafParameter) parameter).getConcreteValue() != null && !isAnyFile(parameter) &&
                !(parameter instanceof StringParameter && isTextOutsidePath(parameter) && acceptsAnyText((StringParameter) parameter));
    }

    /**
     * Any content is valid, if the media type of the body is not specific.
     */
    private static boolean isAnyFile(Parameter parameter) {
        return SampleFiles.isFile(parameter) && !MultipartRequestBody.isMultipart(parameter.getOperation()) &&
                parameter.getOperation().getRequestContentType().matches(".*\\*.*|application/octet-stream");
    }

    /**
     * Values without a type, because they are written as text. Path parameters are not included: they are mutated anyway,
     * since a different value rarely identifies an existing resource.
     */
    private static boolean isTextOutsidePath(Parameter parameter) {
        Operation operation = parameter.getOperation();
        switch (parameter.getLocation()) {
            case QUERY:
            case HEADER:
            case COOKIE:
                return true;
            case REQUEST_BODY:
                if (operation == null || operation.getRequestContentType() == null) {
                    return false;
                }

                // Objects in the fields of multipart bodies are sent as JSON
                Parameter field = parameter.getParent() instanceof ArrayParameter ? parameter.getParent() : parameter;
                return operation.getRequestContentType().contains("application/x-www-form-urlencoded") || RequestManager.isTextBody(operation) ||
                        (MultipartRequestBody.isMultipart(operation) && field.getParent() != null && field.getParent().getParent() == null);
            default:
                return false;
        }
    }

    /**
     * Any number or boolean is also a valid string, unless other constraints exclude it.
     */
    private static boolean acceptsAnyText(StringParameter parameter) {
        return parameter.getEnumValues().isEmpty() && parameter.getFormat() == ParameterTypeFormat.MISSING &&
                (parameter.getPattern() == null || parameter.getPattern().isEmpty());
    }

    /**
     * As text, a string such as 42 is a valid number, and true is a valid boolean: add a letter.
     */
    private static void makeInvalidText(Parameter original, LeafParameter mutatedParameter) {
        if (mutatedParameter instanceof StringParameter && mutatedParameter.getConcreteValue() != null && isTextOutsidePath(original)) {
            String value = mutatedParameter.getConcreteValue().toString();
            if (value.isEmpty() || ObjectHelper.isObjectCastableToParameter(value, ParameterType.NUMBER) ||
                    ObjectHelper.isObjectCastableToParameter(value, ParameterType.BOOLEAN)) {
                mutatedParameter.setValueManually(value + "a");
            }
        }
    }

    @Override
    public Parameter mutate(Parameter parameter) {

        ExtendedRandom random = Environment.getInstance().getRandom();

        LeafParameter mutatedParameter;

        if (parameter instanceof StringParameter) {
            if (random.nextBoolean()) {
                mutatedParameter = new NumberParameter(parameter);
            } else {
                mutatedParameter = new BooleanParameter(parameter);
            }
            mutatedParameter.setValueWithProvider(valueProvider);
            parameter.replace(mutatedParameter);
            return mutatedParameter;
        } else if (parameter instanceof NumberParameter) {
            if (random.nextBoolean()) {
                mutatedParameter = new StringParameter(parameter);
            } else {
                mutatedParameter = new BooleanParameter(parameter);
            }
            mutatedParameter.setValueWithProvider(valueProvider);
            makeInvalidText(parameter, mutatedParameter);
            parameter.replace(mutatedParameter);
            return mutatedParameter;
        } else if (parameter instanceof BooleanParameter) {
            if (random.nextBoolean()) {
                mutatedParameter = new StringParameter(parameter);
            } else {
                mutatedParameter = new NumberParameter(parameter);
            }
            mutatedParameter.setValueWithProvider(valueProvider);
            makeInvalidText(parameter, mutatedParameter);
            parameter.replace(mutatedParameter);
            return mutatedParameter;
        } else {
            logger.warn("Could not apply mutation. This parameter is not of a mutable type.");
            return parameter;
        }
    }

    @Override
    public boolean isErrorMutator() {
        return true;
    }
}
