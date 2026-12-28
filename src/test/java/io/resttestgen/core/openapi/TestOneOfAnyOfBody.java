package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.combined.OneOfParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Request and response bodies whose schema is a oneOf or anyOf at the top level take their first structured
 * alternative.
 */
public class TestOneOfAnyOfBody {

    private static Operation addPet;

    @BeforeAll
    public static void parse() throws InvalidOpenApiException, IOException {
        Helper.setNormalizer();
        OpenApi openApi = OpenApiParser.parse(ApiUnderTest.loadTestApiFromFile("one-of-body"));
        addPet = openApi.getOperations().stream()
                .filter(o -> o.getMethod() == HttpMethod.POST && o.getEndpoint().equals("/pets"))
                .findFirst().orElseThrow();
    }

    @Test
    public void testOneOfRequestBody() {
        List<Parameter> schemas = schemas(addPet.getRequestBody());
        assertAlternative(schemas.get(0), "Cat", Set.of("name", "indoor"));
        assertAlternative(schemas.get(1), "Dog", Set.of("name", "breed"));
    }

    @Test
    public void testOneOfResponseBody() {
        List<Parameter> schemas = schemas(addPet.getOutputParameters().get("400"));
        assertAlternative(schemas.get(0), "CustomError", Set.of("message"));
        assertAlternative(schemas.get(1), "SpringError", Set.of("error", "status"));
    }

    @Test
    public void testAnyOfResponseBodySkipsNonStructuredAlternatives() {
        assertAlternative(addPet.getOutputParameters().get("201"), "Dog", Set.of("name", "breed"));
        assertNull(addPet.getOutputParameters().get("201").getParent());
    }

    private static List<Parameter> schemas(Parameter body) {
        List<Parameter> schemas = assertInstanceOf(OneOfParameter.class, body).getParametersSchemas();
        assertEquals(2, schemas.size());
        return schemas;
    }

    private static void assertAlternative(Parameter body, String schemaName, Set<String> properties) {
        assertNotNull(body);
        ObjectParameter object = assertInstanceOf(ObjectParameter.class, body);
        assertEquals(schemaName, object.getSchemaName());
        assertEquals(properties, object.getProperties().stream()
                .map(p -> p.getName().toString())
                .collect(Collectors.toSet()));
    }
}
