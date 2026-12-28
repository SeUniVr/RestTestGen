package io.resttestgen.core.datatype.parameter;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Merged parameters comply with the constraints of both the original ones, whatever the order.
 */
public class TestMergedConstraints {

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-properties"));
    }

    @Test
    public void testStrings() {
        for (StringParameter merged : merge(Map.of("minLength", 2.0, "maxLength", 9.0),
                Map.of("maxLength", 5.0, "pattern", "[a-z]+", "format", "uuid"), "string", StringParameter.class)) {
            assertEquals(2, merged.getMinLength());
            assertEquals(5, merged.getMaxLength());
            assertEquals("[a-z]+", merged.getPattern());
            assertEquals(ParameterTypeFormat.UUID, merged.getFormat());
        }
    }

    @Test
    public void testNumbers() {
        for (NumberParameter merged : merge(Map.of("minimum", 1.0, "maximum", 10.0, "exclusiveMaximum", true),
                Map.of("maximum", 5.0), "number", NumberParameter.class)) {
            assertEquals(1, merged.getMinimum());
            assertEquals(5, merged.getMaximum());
            assertFalse(merged.isExclusiveMaximum());
        }
        for (NumberParameter merged : merge(Map.of("minimum", 1.0, "exclusiveMinimum", true), Map.of("minimum", 1.0),
                "number", NumberParameter.class)) {
            assertTrue(merged.isExclusiveMinimum());
        }
    }

    @Test
    public void testNumberAndInteger() {
        Parameter number = parameter(Map.of(), "number");
        Parameter integer = parameter(Map.of(), "integer");
        assertEquals(ParameterType.INTEGER, number.merge(integer).getType());
        assertEquals(ParameterType.INTEGER, integer.merge(number).getType());
    }

    @Test
    public void testEnums() {
        List<Object> first = new ArrayList<>(List.of("A", "B"));
        for (StringParameter merged : merge(Map.of("enum", first), Map.of(), "string", StringParameter.class)) {
            assertEquals(Set.of("A", "B"), merged.getEnumValues());
        }
        for (StringParameter merged : merge(Map.of("enum", first), Map.of("enum", new ArrayList<>(List.of("B", "C"))),
                "string", StringParameter.class)) {
            assertEquals(Set.of("B"), merged.getEnumValues());
        }

        // Without common values, the first enum is kept
        assertEquals(Set.of("A", "B"), parameter(Map.of("enum", first), "string")
                .merge(parameter(Map.of("enum", new ArrayList<>(List.of("C"))), "string")).getEnumValues());
    }

    @Test
    public void testArrays() {
        for (ArrayParameter merged : merge(Map.of("minItems", 2.0, "maxItems", 9.0, "items", items()),
                Map.of("minItems", 3.0, "uniqueItems", true, "items", items()), "array", ArrayParameter.class)) {
            assertEquals(3, merged.getMinItems());
            assertEquals(9, merged.getMaxItems());
            assertTrue(merged.isUniqueItems());
        }
    }

    @Test
    public void testRequired() {
        for (StringParameter merged : merge(Map.of("required", true), Map.of(), "string", StringParameter.class)) {
            assertTrue(merged.isRequired());
        }
    }

    /**
     * @return the merge of the two schemas, in both orders.
     */
    private static <T> List<T> merge(Map<String, Object> first, Map<String, Object> second, String type, Class<T> resultClass) {
        return List.of(resultClass.cast(parameter(first, type).merge(parameter(second, type))),
                resultClass.cast(parameter(second, type).merge(parameter(first, type))));
    }

    private static Parameter parameter(Map<String, Object> schema, String type) {
        Map<String, Object> map = new HashMap<>(schema);
        map.put("type", type);
        return ParameterFactory.getParameter(map, "parameter");
    }

    private static Map<String, Object> items() {
        return new HashMap<>(Map.of("type", "string"));
    }
}
