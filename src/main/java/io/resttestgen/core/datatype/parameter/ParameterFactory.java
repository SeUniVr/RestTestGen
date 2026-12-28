package io.resttestgen.core.datatype.parameter;

import com.google.gson.*;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.combined.AllOfParameter;
import io.resttestgen.core.datatype.parameter.combined.AnyOfParameter;
import io.resttestgen.core.datatype.parameter.combined.CombinedSchemaParameter;
import io.resttestgen.core.datatype.parameter.combined.OneOfParameter;
import io.resttestgen.core.datatype.parameter.exceptions.ParameterCreationException;
import io.resttestgen.core.datatype.parameter.leaves.*;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.openapi.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class ParameterFactory {

    private static final Logger logger = LogManager.getLogger(ParameterFactory.class);

    public static Parameter getParameter(Map<String, Object> elementMap, String name) {

        checkUnsupportedFeature(elementMap, name);

        // The type can be defined in the element map or in the schema defined in the element map, depending on
        // the kind of the parameter (request body/response body parameter vs. header/path/query/cookie parameter)
        @SuppressWarnings("unchecked")
        Map<String, Object> targetMap = elementMap.containsKey("schema") ?
                (Map<String, Object>) elementMap.get("schema") :
                elementMap;

        // Before the type check, look for combined schemas
        if (targetMap.containsKey("allOf")) {
            return new AllOfParameter(elementMap, name);
        }

        if (targetMap.containsKey("anyOf")) {
            return new AnyOfParameter(elementMap, name);
        }

        if (targetMap.containsKey("oneOf")) {
            return new OneOfParameter(elementMap, name);
        }

        ParameterType type = ParameterType.getTypeFromString((String) targetMap.get("type"));

        switch (type) {
            case ARRAY:
                return new ArrayParameter(elementMap, name);
            case OBJECT:
                return new ObjectParameter(elementMap, name);
            case NUMBER:
            case INTEGER:
                return new NumberParameter(elementMap, name);
            case STRING:
                return new StringParameter(elementMap, name);
            case BOOLEAN:
                return new BooleanParameter(elementMap, name);
            case UNKNOWN:
            default:
                // A schema that only allows null, e.g., as alternative of a oneOf
                if (Collections.singletonList(null).equals(targetMap.get("enum"))) {
                    return new NullParameter(new GenericParameter(elementMap, name));
                }

                // Fallback
                logger.warn("Unsupported type '{}' for parameter {}. Created a generic parameter.", elementMap.get("type"), name);
                try {
                    return new GenericParameter(elementMap, name);
                } catch (ClassCastException e) {
                    throw new ParameterCreationException("Unable to create generic parameter");
                }
        }
    }

    public static Parameter getParameter(Map<String, Object> elementMap) {
        return getParameter(elementMap, null);
    }

    public static Parameter getParameter(JsonElement jsonElement, String name) {
        if (jsonElement instanceof JsonObject) {
            return new ObjectParameter((JsonObject) jsonElement, name);
        } else if (jsonElement instanceof JsonArray) {
            return new ArrayParameter((JsonArray) jsonElement, name);
        } else if (jsonElement instanceof JsonPrimitive) {
            JsonPrimitive primitive = (JsonPrimitive) jsonElement;
            if (primitive.isString()) {
                return new StringParameter(primitive, name);
            } else if (primitive.isNumber()) {
                return new NumberParameter(primitive, name);
            } else if (primitive.isBoolean()) {
                return new BooleanParameter(primitive, name);
            }
        } else if (jsonElement instanceof JsonNull) {
            return new NullParameter(jsonElement, name);
        }

        // Fallback: return null if the jsonElement is not what is expected
        return null;
    }

    public static Parameter getParameterOfType(ParameterType type) {
        switch (type) {
            case NUMBER: return new NumberParameter();
            case STRING: return new StringParameter();
            case BOOLEAN: return new BooleanParameter();
            case ARRAY: return new ArrayParameter();
            case OBJECT: return new ObjectParameter();
            default: return null;
        }
    }

    /**
     * Creates the root of a request or response body: an object, an array, or a combined schema that can be resolved to
     * them. Schemas that can be merged immediately are not combined.
     */
    public static Parameter getBodyParameter(Map<String, Object> elementMap, String name) {
        Parameter body = getBodyRoot(getParameter(elementMap, name));
        if (body == null) {
            name = getParameterName(elementMap, name);
            throw new ParameterCreationException("The body is not an object or an array" +
                    (name.isEmpty() ? "" : ": '" + name + "'"));
        }
        return body;
    }

    /**
     * Creates the root of a request body, that can also be a string, a number, a boolean, or a file.
     */
    public static Parameter getRequestBodyParameter(Map<String, Object> elementMap, String name) {
        Parameter body = isPlainValue(elementMap) || isBinary(elementMap) ? getParameter(elementMap, name) : null;
        return body instanceof LeafParameter ? body : getBodyParameter(elementMap, name);
    }

    /**
     * Checks if the schema is a string, a number, or a boolean, excluding binary files.
     * @return true if the schema is a single value, false otherwise.
     */
    public static boolean isPlainValue(Map<String, Object> schema) {
        return schema.get("type") instanceof String && !"binary".equals(schema.get("format")) &&
                Set.of("string", "number", "integer", "boolean").contains((String) schema.get("type"));
    }

    public static boolean isBinary(Map<String, Object> schema) {
        return "string".equals(schema.get("type")) && "binary".equals(schema.get("format"));
    }

    /**
     * Removes the alternatives that are not objects or arrays from the root of a body.
     * @return the remaining parameter, null if no alternative is left.
     */
    private static Parameter getBodyRoot(Parameter parameter) {

        // Objects and arrays are already valid
        if (parameter instanceof StructuredParameter) {
            return parameter;
        }

        if (parameter instanceof AllOfParameter) {
            List<Parameter> schemas = ((AllOfParameter) parameter).getParametersSchemas();

            // Remove schemas without type, and get the root of the others
            schemas.removeIf(schema -> schema instanceof GenericParameter);
            schemas.replaceAll(schema -> replaceInCombined(schema, getBodyRoot(schema)));
            if (schemas.isEmpty() || schemas.contains(null)) {
                return null;
            }

            // Merge the schemas now if there is nothing to choose, and keep the name of the allOf
            if (schemas.stream().allMatch(StructuredParameter.class::isInstance)) {
                try {
                    Parameter merged = ((AllOfParameter) parameter).merge().deepClone();
                    merged.schemaName = parameter.schemaName;
                    return merged;
                } catch (IllegalArgumentException e) {
                    return null;
                }
            }
            return parameter;
        }

        if (parameter instanceof CombinedSchemaParameter) {
            List<Parameter> schemas = ((CombinedSchemaParameter) parameter).getParametersSchemas();

            // Keep only the alternatives that are objects or arrays
            schemas.replaceAll(schema -> replaceInCombined(schema, getBodyRoot(schema)));
            schemas.removeIf(Objects::isNull);

            if (schemas.isEmpty()) {
                return null;
            }

            // Nothing to choose if there is a single alternative
            if (schemas.size() == 1) {
                return schemas.get(0).deepClone();
            }
            return parameter;
        }

        return null;
    }

    private static Parameter replaceInCombined(Parameter schema, Parameter replacement) {
        if (replacement != null && replacement != schema) {
            replacement.setParent(schema.getParent());
        }
        return replacement;
    }

    private static void checkUnsupportedFeature(Map<String, Object> elementMap, String name) {
        name = getParameterName(elementMap, name);
        if (elementMap.containsKey("not")) {
            throw new UnsupportedSpecificationFeature("Unsupported property 'not' found in " +
                    (name.isEmpty() ? "" : "'" + name + "', "));
        }
    }

    private static String getParameterName(Map<String, Object> elementMap, String name) {
        return name != null ? name:
                elementMap.containsKey("name") ? (String) elementMap.get("name") : "";
    }
}
