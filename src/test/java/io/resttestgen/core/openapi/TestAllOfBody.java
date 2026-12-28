package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.combined.AllOfParameter;
import io.resttestgen.core.datatype.parameter.combined.CombinedSchemaParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Request and response bodies whose schema is an allOf at the top level are parsed as the merge of their schemas,
 * including nested allOfs. Bodies that cannot be merged are skipped, without affecting the rest of the specification.
 */
public class TestAllOfBody {

    private static OpenApi openApi;
    private static Operation updatePet;

    @BeforeAll
    public static void parse() throws InvalidOpenApiException, IOException {
        Helper.setNormalizer();
        openApi = OpenApiParser.parse(ApiUnderTest.loadTestApiFromFile("all-of-body"));
        updatePet = openApi.getOperations().stream()
                .filter(o -> o.getMethod() == HttpMethod.PUT && o.getEndpoint().equals("/pets/{petId}"))
                .findFirst().orElseThrow();
    }

    @Test
    public void testRequestBody() {
        assertMergedPet(updatePet.getRequestBody());
    }

    @Test
    public void testResponseBody() {
        assertMergedPet(updatePet.getOutputParameters().get("200"));
    }

    @Test
    public void testNestedAllOfFirst() {
        assertEquals(Set.of("name", "birthDate", "id", "breed", "trained"), requestProperties("/dogs"));
    }

    @Test
    public void testNestedAllOfLast() {
        assertEquals(Set.of("indoor", "name", "birthDate", "id"), requestProperties("/cats"));
    }

    @Test
    public void testOneOfInAllOf() {
        AllOfParameter visit = assertInstanceOf(AllOfParameter.class, operation("/visits").getRequestBody());
        assertInstanceOf(CombinedSchemaParameter.class, visit.getParametersSchemas().stream()
                .filter(schema -> !(schema instanceof ObjectParameter)).findFirst().orElseThrow());
    }

    @Test
    public void testSharedOneOfPropertyKeepsBody() {
        assertTrue(requestProperties("/owners").containsAll(Set.of("surname", "city")));
    }

    private static Operation operation(String endpoint) {
        return openApi.getOperations().stream().filter(o -> o.getEndpoint().equals(endpoint)).findFirst().orElseThrow();
    }

    private static Set<String> requestProperties(String endpoint) {
        return properties(assertInstanceOf(ObjectParameter.class, operation(endpoint).getRequestBody()));
    }

    private static Set<String> properties(ObjectParameter object) {
        return object.getProperties().stream().map(p -> p.getName().toString()).collect(Collectors.toSet());
    }

    private static void assertMergedPet(Parameter body) {
        assertNotNull(body);
        ObjectParameter pet = assertInstanceOf(ObjectParameter.class, body);
        assertEquals(Set.of("name", "birthDate", "id"), properties(pet));
        assertEquals("Pet", pet.getSchemaName());
        assertNull(pet.getParent());
        Parameter name = pet.getProperties().stream().filter(p -> p.getName().toString().equals("name")).findFirst().get();
        assertTrue(name.isRequired());
    }
}
