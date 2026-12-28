package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Specifications with references are parsed as the same specifications in which the references are already replaced by
 * the components.
 */
public class TestRefSolver {

    private static final String RESOURCES = "../../../../src/test/resources/specifications/";
    private static final String TEST_APIS = "../../";

    @Test
    public void testReferences() throws IOException {
        for (String name : List.of("safeRef", "nested_array_ref", "itemsRef", "requestBodiesRef", "parametersRef",
                "responseRef", "nestedObjectsAndItems", "combined_schemas_ref", "deep_ref", "petstore_vuln",
                "authentiq", "aem", "awsMigrationHub", "type_inference")) {
            assertSolved(RESOURCES + name + ".json", RESOURCES + "solved/" + name + "_solved.json");
        }
    }

    /**
     * Parameters of a path are added to its operations, that can redefine them.
     */
    @Test
    public void testParametersOfPaths() throws IOException {
        assertSolved(TEST_APIS + "common-parameters/specifications/openapi.json",
                TEST_APIS + "common-parameters/specifications/normalized.json");
    }

    @Test
    public void testRecursiveReferences() throws IOException {
        OpenApi openApi = OpenApiParser.parse(load("openapi.json"));
        assertEquals(1, openApi.getOperations().size());
    }

    /**
     * A property can be named $ref: it is a schema, while references are strings.
     */
    @Test
    public void testPropertyNamedRef() throws IOException {
        Operation operation = OpenApiParser.parse(ApiUnderTest.loadTestApiFromFile("ref-property")).getOperations().iterator().next();
        for (Parameter body : List.of(operation.getRequestBody(), operation.getOutputParameters().get("200"))) {
            Parameter link = getProperty(body, "$ref");
            assertEquals("Link", link.getSchemaName());
            assertTrue(link.isRequired());
            assertEquals(20, ((StringParameter) link).getMaxLength());

            Parameter member = ((ArrayParameter) getProperty(body, "members")).getReferenceElement();
            assertEquals(ParameterType.INTEGER, getProperty(member, "$ref").getType());
            assertEquals(ParameterType.STRING, getProperty(member, "name").getType());

            // References that are neither strings nor schemas are ignored
            assertEquals(ParameterType.STRING, getProperty(body, "invalid").getType());
        }
    }

    private static Parameter getProperty(Parameter object, String name) {
        return ((ObjectParameter) object).getProperties().stream()
                .filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
    }

    private static void assertSolved(String specification, String solvedSpecification) throws IOException {
        Object expected = parse(solvedSpecification);
        assertFalse(((Map<?, ?>) expected).isEmpty());
        assertEquals(expected, parse(specification), specification);
    }

    /**
     * @return the parsed paths, without the names of the components and the default values, that solved specifications
     * do not always have, and with sorted parameters.
     */
    private static Object parse(String specification) throws IOException {
        OpenApiParser.parse(load(specification));
        return normalize(OpenApiParser.getOpenApiMap().get("paths"));
    }

    private static ApiUnderTest load(String specification) throws IOException {
        ApiUnderTest api = ApiUnderTest.loadTestApiFromFile("recursive-ref");
        api.setSpecificationFileName(specification);
        return api;
    }

    private static Object normalize(Object o) {
        if (o instanceof Map) {
            Map<Object, Object> map = new LinkedHashMap<>();
            ((Map<?, ?>) o).forEach((key, value) -> {
                boolean isName = List.of("x-componentRef", "x-componentName", "x-schemaName").contains(key);
                if (!isName && !(key.equals("required") && Boolean.FALSE.equals(value))) {
                    map.put(key, normalize(value));
                }
            });
            return map;
        } else if (o instanceof List) {
            List<Object> list = ((List<?>) o).stream().map(TestRefSolver::normalize).collect(Collectors.toCollection(ArrayList::new));
            if (list.stream().allMatch(e -> e instanceof Map && ((Map<?, ?>) e).containsKey("in"))) {
                list.sort(Comparator.comparing(Object::toString));
            }
            return list;
        }
        return o;
    }
}
