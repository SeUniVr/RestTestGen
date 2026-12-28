package io.resttestgen.core.openapi;

import com.google.gson.internal.LinkedTreeMap;
import io.resttestgen.core.helper.ObjectHelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Converts the schemas to equivalent ones that are supported by the parser: those of OpenAPI 3.1 to OpenAPI 3.0 (the
 * declared version is ignored, because specifications often mix the two), and the properties next to a combined schema
 * to one of its schemas.
 */
class SchemaConverter {

    private static final List<String> COMBINED_SCHEMAS = List.of("allOf", "oneOf", "anyOf");

    // Keywords that belong to the alternatives, when a schema has more types
    private static final Set<String> COMMON_KEYWORDS = Set.of("enum", "default", "format");
    private static final Set<String> OBJECT_KEYWORDS = Set.of("properties", "required", "additionalProperties",
            "minProperties", "maxProperties");
    private static final Set<String> ARRAY_KEYWORDS = Set.of("items", "minItems", "maxItems", "uniqueItems");
    private static final Set<String> NUMBER_KEYWORDS = Set.of("minimum", "maximum", "exclusiveMinimum",
            "exclusiveMaximum", "multipleOf");
    private static final Set<String> STRING_KEYWORDS = Set.of("minLength", "maxLength", "pattern");

    /**
     * Converts all the schemas in the given map, whose references must be already expanded.
     */
    @SuppressWarnings("unchecked")
    static void convertAll(Map<String, Object> map) {

        // Iterate on the map, and convert the schemas that are found
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            Object value = entry.getValue();
            if (entry.getKey().equals("schema")) {
                Object schema = convert(value);
                entry.setValue(schema == null ? new LinkedTreeMap<String, Object>() : schema);
            } else if (!entry.getKey().equals("example") && !entry.getKey().equals("examples")) {
                if (value instanceof Map) {
                    convertAll((Map<String, Object>) value);
                } else if (value instanceof List) {
                    ((List<Object>) value).stream().filter(Map.class::isInstance)
                            .forEach(element -> convertAll((Map<String, Object>) element));
                }
            }
        }
    }

    /**
     * Converts a schema, and the schemas it contains.
     * @return the converted schema, null if it does not allow any value.
     */
    @SuppressWarnings("unchecked")
    private static Object convert(Object value) {

        // Boolean schemas: true allows any value, false does not allow any
        if (value instanceof Boolean) {
            return (Boolean) value ? new LinkedTreeMap<String, Object>() : null;
        }

        if (!(value instanceof Map)) {
            return value;
        }

        // Convert the keywords of the schema
        Map<String, Object> schema = (Map<String, Object>) value;
        convertConst(schema);
        convertExclusiveBound(schema, "minimum", "exclusiveMinimum", 1);
        convertExclusiveBound(schema, "maximum", "exclusiveMaximum", -1);
        convertType(schema);

        // Arrays must define their items
        if ("array".equals(schema.get("type")) && !(schema.get("items") instanceof Map)) {
            schema.put("items", new LinkedTreeMap<String, Object>());
        }

        movePropertiesIntoCombinedSchemas(schema);

        // Convert the contained schemas
        if (schema.get("properties") instanceof Map) {
            Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
            properties.entrySet().forEach(property -> property.setValue(convert(property.getValue())));
            properties.values().removeIf(Objects::isNull);
        }
        for (String key : List.of("items", "additionalProperties")) {
            if (schema.get(key) instanceof Map) {
                convert(schema.get(key));
            }
        }
        for (String key : COMBINED_SCHEMAS) {
            if (schema.get(key) instanceof List) {
                List<Object> schemas = (List<Object>) schema.get(key);
                schemas.replaceAll(SchemaConverter::convert);
                schemas.removeIf(Objects::isNull);
            }
        }
        return schema;
    }

    /**
     * The properties next to an allOf become another schema of the allOf. Those next to a oneOf or anyOf are added to
     * each of its schemas, that becomes the allOf of the two.
     */
    @SuppressWarnings("unchecked")
    private static void movePropertiesIntoCombinedSchemas(Map<String, Object> schema) {

        // Skip schemas without properties
        boolean hasProperties = schema.get("properties") instanceof Map;
        if (!hasProperties && !(schema.get("required") instanceof List)) {
            return;
        }

        // The required properties of an allOf are moved by the parser
        if (schema.get("allOf") instanceof List) {
            if (hasProperties) {
                ((List<Object>) schema.get("allOf")).add(extractProperties(schema));
            }
            return;
        }

        // Add the properties to each schema of the oneOf or anyOf
        for (String key : List.of("oneOf", "anyOf")) {
            if (schema.get(key) instanceof List) {
                Map<String, Object> properties = extractProperties(schema);
                ((List<Object>) schema.get(key)).replaceAll(element -> canBeObject(element) ?
                        createAllOf((Map<String, Object>) element, ObjectHelper.deepCloneObject(properties)) : element);
            }
        }
    }

    private static boolean canBeObject(Object schema) {
        return schema instanceof Map && (!((Map<?, ?>) schema).containsKey("type") ||
                "object".equals(((Map<?, ?>) schema).get("type")));
    }

    /**
     * Removes the properties from a schema, including the list of the required ones.
     * @return a schema with the removed properties only.
     */
    private static Map<String, Object> extractProperties(Map<String, Object> schema) {

        Map<String, Object> extracted = new LinkedTreeMap<>();
        extracted.put("type", "object");

        for (String key : List.of("properties", "required")) {
            if (schema.get(key) instanceof Map || schema.get(key) instanceof List) {
                extracted.put(key, schema.remove(key));
            }
        }

        return extracted;
    }

    /**
     * Creates the allOf of two schemas, with the name of the first one.
     * @return the allOf schema.
     */
    private static Map<String, Object> createAllOf(Map<String, Object> first, Map<String, Object> second) {

        Map<String, Object> allOf = new LinkedTreeMap<>();
        allOf.put("allOf", new ArrayList<>(List.of(first, second)));

        // Keep the name of the first schema
        if (first.containsKey("x-componentName")) {
            allOf.put("x-componentName", first.get("x-componentName"));
        }

        return allOf;
    }

    /**
     * Converts a constant to an enum with a single value.
     */
    private static void convertConst(Map<String, Object> schema) {

        if (!schema.containsKey("const")) {
            return;
        }

        // Objects and arrays are not supported
        Object value = schema.get("const");
        if (value instanceof Map || value instanceof List) {
            return;
        }

        // Replace the constant with an enum
        schema.remove("const");
        schema.put("enum", new ArrayList<>(Collections.singletonList(value)));

        // Infer the type from the value, if missing
        if (value == null) {
            schema.put("type", "null");
        } else if (!schema.containsKey("type")) {
            if (value instanceof String) {
                schema.put("type", "string");
            } else if (value instanceof Boolean) {
                schema.put("type", "boolean");
            } else {
                schema.put("type", ((Number) value).doubleValue() % 1 == 0 ? "integer" : "number");
            }
        }
    }

    /**
     * In OpenAPI 3.1 exclusive bounds are numbers, in OpenAPI 3.0 they are flags of the regular bounds.
     * @param sign 1 for the minimum, -1 for the maximum.
     */
    private static void convertExclusiveBound(Map<String, Object> schema, String key, String exclusiveKey, int sign) {

        if (!(schema.get(exclusiveKey) instanceof Number)) {
            return;
        }
        double exclusiveBound = ((Number) schema.remove(exclusiveKey)).doubleValue();

        // If both are defined, only the most restrictive is relevant
        if (!(schema.get(key) instanceof Number) ||
                (exclusiveBound - ((Number) schema.get(key)).doubleValue()) * sign >= 0) {
            schema.put(key, exclusiveBound);
            schema.put(exclusiveKey, true);
        }
    }

    /**
     * Converts lists of types and the null type. A nullable type is replaced by the type itself.
     */
    private static void convertType(Map<String, Object> schema) {

        // Skip schemas with a single type
        Object type = schema.get("type");
        if (!(type instanceof List) && !"null".equals(type)) {
            return;
        }

        // Get the types, except null. Integers are also numbers
        List<String> types = (type instanceof List ? (List<?>) type : List.of(type)).stream()
                .filter(t -> t instanceof String && !t.equals("null")).map(String.class::cast).distinct()
                .collect(Collectors.toList());
        if (types.contains("number")) {
            types.remove("integer");
        }

        // Set the type, or create an alternative for each type
        schema.remove("type");
        boolean isCombined = COMBINED_SCHEMAS.stream().anyMatch(schema::containsKey);
        if (types.size() == 1) {
            schema.put("type", types.get(0));
        } else if (types.size() > 1 && !isCombined) {
            schema.put("anyOf", types.stream().map(t -> getAlternative(schema, t))
                    .collect(Collectors.toCollection(ArrayList::new)));
            List.of(COMMON_KEYWORDS, OBJECT_KEYWORDS, ARRAY_KEYWORDS, NUMBER_KEYWORDS, STRING_KEYWORDS).stream()
                    .flatMap(Collection::stream).forEach(schema::remove);
        } else if (types.isEmpty() && !isCombined) {
            schema.put("enum", new ArrayList<>(Collections.singletonList(null)));
        }
    }

    /**
     * Creates a schema with the given type only, and the keywords of the original schema that apply to it.
     * @return the created schema.
     */
    private static Map<String, Object> getAlternative(Map<String, Object> schema, String type) {

        // Copy the keywords that apply to the type
        Set<String> typeKeywords = getKeywords(type);
        Map<String, Object> alternative = new LinkedTreeMap<>();
        alternative.put("type", type);
        schema.forEach((key, value) -> {
            if (COMMON_KEYWORDS.contains(key) || typeKeywords.contains(key)) {
                alternative.put(key, value);
            }
        });

        return alternative;
    }

    /**
     * Returns the keywords that only apply to the given type.
     * @param type the type of the schema.
     * @return the keywords of the type.
     */
    private static Set<String> getKeywords(String type) {
        switch (type) {
            case "object":
                return OBJECT_KEYWORDS;
            case "array":
                return ARRAY_KEYWORDS;
            case "string":
                return STRING_KEYWORDS;
            case "boolean":
                return Set.of();
            default:
                return NUMBER_KEYWORDS;
        }
    }
}
