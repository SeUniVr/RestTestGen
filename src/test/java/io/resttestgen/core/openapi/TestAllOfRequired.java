package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A property is required also when the required list that names it is not in the allOf schema that defines it.
 */
public class TestAllOfRequired {

    private static OpenApi openApi;

    @BeforeAll
    public static void parse() throws InvalidOpenApiException, IOException {
        Helper.setNormalizer();
        openApi = OpenApiParser.parse(ApiUnderTest.loadTestApiFromFile("all-of-required"));
    }

    @Test
    public void testRequiredInAnotherSchemaOfTheAllOf() {
        assertEquals(Map.of("name", true, "type", true, "id", true), requiredByName(HttpMethod.PUT, "/pets/{petId}"));
    }

    @Test
    public void testRequiredNextToTheAllOf() {
        assertEquals(Map.of("firstName", true, "lastName", false, "id", true), requiredByName(HttpMethod.POST, "/vets"));
    }

    @Test
    public void testRequiredPropertyOfANestedAllOf() {
        assertEquals(Map.of("id", false, "name", true, "tag", false, "breed", true, "color", false),
                requiredByName(HttpMethod.POST, "/dogs"));

        // Three levels, with a required list next to the allOf
        assertEquals(Map.of("id", true, "name", true, "tag", true, "breed", true, "color", false, "mother", false),
                requiredByName(HttpMethod.POST, "/puppies"));
    }

    @Test
    public void testRequiredInANestedAllOf() {
        assertEquals(Map.of("color", true, "size", false, "weight", true, "age", false),
                requiredByName(HttpMethod.POST, "/cats"));
    }

    private static Map<String, Boolean> requiredByName(HttpMethod method, String endpoint) {
        Operation operation = openApi.getOperations().stream()
                .filter(o -> o.getMethod() == method && o.getEndpoint().equals(endpoint))
                .findFirst().orElseThrow();
        return ((ObjectParameter) operation.getRequestBody()).getProperties().stream()
                .collect(Collectors.toMap(p -> p.getName().toString(), Parameter::isRequired));
    }
}
