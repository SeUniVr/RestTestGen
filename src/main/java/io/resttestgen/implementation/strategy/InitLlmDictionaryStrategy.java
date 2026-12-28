package io.resttestgen.implementation.strategy;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.*;
import io.resttestgen.core.testing.Strategy;
import io.resttestgen.implementation.parametervalueprovider.single.LlmParameterValueProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.stream.Collectors;

public class InitLlmDictionaryStrategy extends Strategy {

    private static final Logger logger = LogManager.getLogger(InitLlmDictionaryStrategy.class);

    @Override
    public void start() {

        // Find all string and number parameters of the API, except enums: their values are already in the specification
        List<LeafParameter> parameters = Environment.getInstance().getOpenAPI().getOperations().stream()
                .flatMap(o -> o.getReferenceLeaves().stream())
                .filter(p -> p instanceof StringParameter || p instanceof NumberParameter)
                .filter(p -> !p.isEnum())
                .collect(Collectors.toList());

        int total = parameters.size();

        logger.info("There are {} parameters to generate values for in the OpenAPI specification of {}.", total, Environment.getInstance().getApiUnderTest().getName());

        int str = 0;
        int num = 0;
        int bool = 0;
        int nul = 0;
        int gen = 0;

        for (LeafParameter leafParameter : parameters) {
            if (leafParameter instanceof StringParameter) {
                str++;
            } else if (leafParameter instanceof NumberParameter) {
                num++;
            } else if (leafParameter instanceof BooleanParameter) {
                bool++;
            } else if (leafParameter instanceof NullParameter) {
                nul++;
            } else if (leafParameter instanceof GenericParameter) {
                gen++;
            }
        }

        logger.info("Strings: {}, numbers: {}, booleans: {}, nulls: {}, generics: {}.", str, num, bool, nul, gen);

        // Initialize LLM parameter value provider
        LlmParameterValueProvider provider = new LlmParameterValueProvider();

        // Generate values for all the parameters that do not have enough of them in the dictionary
        provider.generateValuesFor(parameters);

        long withoutValues = parameters.stream().filter(p -> provider.countAvailableValuesFor(p) == 0).count();
        logger.info("Completed. Parameters with values: {} of {}.", total - withoutValues, total);
        if (withoutValues == total) {
            logger.warn("No values available. Did you enable the LLM in the value provider?");
        }
    }
}
