package io.resttestgen.core.openapi;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.combined.AllOfParameter;
import io.resttestgen.core.datatype.parameter.combined.AnyOfParameter;
import io.resttestgen.core.datatype.parameter.combined.OneOfParameter;
import io.resttestgen.core.datatype.parameter.leaves.GenericParameter;
import io.resttestgen.core.datatype.parameter.leaves.NullParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import okio.Buffer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The schemas of OpenAPI 3.1 are parsed as the equivalent ones of OpenAPI 3.0.
 */
public class TestOpenApi31 {

    private static Operation operation;

    @BeforeAll
    public static void setUp() throws IOException {
        operation = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("openapi-3-1")).getOpenAPI()
                .getOperations().iterator().next();
    }

    @Test
    public void testNullableTypes() {
        assertEquals(2, ((StringParameter) get("nullable")).getMinLength());
        assertInstanceOf(StringParameter.class, ((ArrayParameter) get("nullableItems")).getReferenceElement());
        assertInstanceOf(StringParameter.class, operation.getQueryParameters().iterator().next());
        assertInstanceOf(ObjectParameter.class, operation.getOutputParameters().values().iterator().next());
    }

    @Test
    public void testSeveralTypes() {
        List<? extends Parameter> several = ((AnyOfParameter) get("several")).getParametersSchemas();
        assertEquals(2, several.size());
        assertEquals(3, ((StringParameter) several.get(0)).getMinLength());
        assertEquals(5, ((NumberParameter) several.get(1)).getMinimum());

        List<? extends Parameter> objectOrString = ((AnyOfParameter) get("objectOrString")).getParametersSchemas();
        Parameter inner = ((ObjectParameter) objectOrString.get(0)).getProperties().get(0);
        assertInstanceOf(NumberParameter.class, inner);
        assertTrue(inner.isRequired());
        assertInstanceOf(StringParameter.class, objectOrString.get(1));

        assertEquals(ParameterType.NUMBER, get("numbers").getType());

        assertEquals(List.of(ParameterType.INTEGER, ParameterType.STRING),
                ((AnyOfParameter) operation.getPathParameters().iterator().next()).getParametersSchemas().stream()
                        .map(Parameter::getType).collect(Collectors.toList()));
    }

    @Test
    public void testExclusiveBounds() {
        assertBounds("exclusive", 100, true, 103, true);
        assertBounds("bothBounds", 10, false, 15, true);
    }

    @Test
    public void testConstants() {
        assertInstanceOf(StringParameter.class, get("constant"));
        assertEquals(Set.of("fixed"), Set.copyOf(get("constant").getEnumValues()));
        assertEquals(ParameterType.INTEGER, get("constantNumber").getType());
        assertEquals(1, get("constantNumber").getEnumValues().size());
        assertInstanceOf(NullParameter.class, get("constantNull"));
    }

    @Test
    public void testNull() {
        assertInstanceOf(NullParameter.class, get("onlyNull"));
        assertInstanceOf(NullParameter.class, ((OneOfParameter) get("nullAlternative")).getParametersSchemas().get(1));
        assertInstanceOf(AllOfParameter.class, get("nullWithAllOf"));
    }

    @Test
    public void testBooleanSchemasAndMissingItems() {
        assertInstanceOf(GenericParameter.class, get("anything"));
        assertNull(get("nothing"));
        assertInstanceOf(GenericParameter.class, ((ArrayParameter) get("withoutItems")).getReferenceElement());
        assertInstanceOf(GenericParameter.class, ((ArrayParameter) get("anyItems")).getReferenceElement());
    }

    @Test
    public void testKeywordsAsNamesAndInExamples() {
        assertInstanceOf(StringParameter.class, get("type"));
        assertInstanceOf(StringParameter.class, get("const"));
        assertInstanceOf(ObjectParameter.class, get("example"));
        assertTrue(OpenApiParser.getOpenApiMap().toString().contains("example={type=[string, null], const=1.0}"));
    }

    @Test
    public void testGeneratedRequests() throws IOException {
        for (int i = 0; i < 100; i++) {
            Buffer buffer = new Buffer();
            new RequestManager(new NominalFuzzer(operation).generateTestSequences(1).get(0).getFirst()
                    .getFuzzedOperation()).buildRequest().body().writeTo(buffer);
            JsonObject body = JsonParser.parseString(buffer.readUtf8()).getAsJsonObject();
            assertTrue(Set.of(101, 102).contains(body.get("exclusive").getAsInt()));
            assertTrue(body.get("onlyNull").isJsonNull());
            assertTrue(body.has("anything") && body.has("withoutItems") && body.has("anyItems"));
            assertFalse(body.has("nothing"));
        }
    }

    private static void assertBounds(String name, double min, boolean exclusiveMin, double max, boolean exclusiveMax) {
        NumberParameter parameter = (NumberParameter) get(name);
        assertEquals(min, parameter.getMinimum());
        assertEquals(exclusiveMin, parameter.isExclusiveMinimum());
        assertEquals(max, parameter.getMaximum());
        assertEquals(exclusiveMax, parameter.isExclusiveMaximum());
    }

    private static Parameter get(String name) {
        return ((ObjectParameter) operation.getRequestBody()).getProperties().stream()
                .filter(p -> p.getName().toString().equals(name)).findFirst().orElse(null);
    }
}
