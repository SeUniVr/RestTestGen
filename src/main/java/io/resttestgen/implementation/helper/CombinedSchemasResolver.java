package io.resttestgen.implementation.helper;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.combined.AllOfParameter;
import io.resttestgen.core.datatype.parameter.combined.CombinedSchemaParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.openapi.Operation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

/**
 * Replaces the combined schemas of the request parameters of an operation with regular parameters: the merge of the
 * schemas for allOf, one of the schemas picked randomly for oneOf and anyOf. Starts from the innermost schemas, so that
 * combined schemas can be nested.
 * TODO: support discriminator
 */
public class CombinedSchemasResolver {

    private static final Logger logger = LogManager.getLogger(CombinedSchemasResolver.class);

    /**
     * Resolves the combined schemas of the given operation, that must be editable.
     * @param operation the operation to resolve.
     */
    public static void resolve(Operation operation) {

        // Get all the parameters of the request
        List<Parameter> parameters = new LinkedList<>(operation.getHeaderParameters());
        parameters.addAll(operation.getPathParameters());
        parameters.addAll(operation.getQueryParameters());
        parameters.addAll(operation.getCookieParameters());
        if (operation.getRequestBody() != null) {
            parameters.add(operation.getRequestBody());
        }

        // Resolve each parameter, and replace the combined ones
        for (Parameter parameter : parameters) {
            Parameter resolved = resolve(parameter);
            if (resolved == parameter) {
                // Propagate the operation to the new children
                parameter.setOperation(operation);
            } else if (resolved != null) {
                parameter.replace(resolved);
            } else if (parameter == operation.getRequestBody()) {
                operation.setRequestBody(null);
            }
        }
    }

    /**
     * Resolves the combined schemas in the given parameter.
     * @return the parameter itself, or the one that replaces it if combined. Null if it cannot be resolved.
     */
    private static Parameter resolve(Parameter parameter) {

        // If combined, resolve it
        if (parameter instanceof CombinedSchemaParameter) {
            Parameter resolved = parameter instanceof AllOfParameter ?
                    mergeSchemas((AllOfParameter) parameter) : pickSchema((CombinedSchemaParameter) parameter);
            if (resolved == null) {
                logger.warn("Could not resolve the combined schema of parameter {}. Ignoring it.", parameter);
                return null;
            }

            // Keep the attributes of the combined parameter
            resolved.setRequired(parameter.isRequired());
            resolved.setStyle(parameter.getStyle());
            resolved.setExplode(parameter.isExplode());
            resolved.mergeAccessMode(parameter);
            return resolved;
        }

        // Otherwise, resolve its children
        if (parameter instanceof ObjectParameter) {
            for (Parameter property : List.copyOf(((ObjectParameter) parameter).getProperties())) {
                Parameter resolved = resolve(property);
                if (resolved != property) {
                    parameter.removeChild(property);
                    parameter.addChild(resolved);
                }
            }
        } else if (parameter instanceof ArrayParameter) {
            Parameter referenceElement = ((ArrayParameter) parameter).getReferenceElement();
            if (referenceElement != null) {
                Parameter resolved = resolve(referenceElement);
                if (resolved != null && resolved != referenceElement) {
                    ((ArrayParameter) parameter).setReferenceElement(resolved);
                }
            }
        }

        return parameter;
    }

    private static Parameter mergeSchemas(AllOfParameter allOf) {

        // Resolve all the schemas before merging them
        List<Parameter> schemas = allOf.getParametersSchemas();
        schemas.replaceAll(CombinedSchemasResolver::resolve);
        if (schemas.stream().anyMatch(Objects::isNull)) {
            return null;
        }

        try {
            return allOf.merge();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Parameter pickSchema(CombinedSchemaParameter combined) {
        List<Parameter> schemas = new LinkedList<>(combined.getParametersSchemas());
        Collections.shuffle(schemas, Environment.getInstance().getRandom());

        // Pick the first schema that can be resolved
        return schemas.stream().map(CombinedSchemasResolver::resolve).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
