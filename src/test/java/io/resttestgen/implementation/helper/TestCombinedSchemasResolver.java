package io.resttestgen.implementation.helper;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.combined.OneOfParameter;
import io.resttestgen.core.datatype.parameter.leaves.*;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.implementation.fuzzer.ExperienceFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import okio.Buffer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Properties defined with allOf, oneOf and anyOf are resolved in the operations to send, not in the original ones.
 */
public class TestCombinedSchemasResolver {

    private static final int DRAWS = 100;

    private static Operation createPet;

    @BeforeAll
    public static void setUp() throws IOException {
        createPet = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-properties")).getOpenAPI()
                .getOperations().stream().filter(o -> o.getEndpoint().equals("/pets")).findFirst().orElseThrow();
    }

    @Test
    public void testAllOf() {
        assertEquals(Set.of("id", "name"), names(resolvedProperty("type")));
        assertEquals(Set.of("firstName", "address"), names(resolvedProperty("owner")));
        assertTrue(resolvedProperty("type").isRequired());
    }

    @Test
    public void testOneOfAndAnyOfPickAllSchemas() {
        assertEquals(Set.of(StringParameter.class, NumberParameter.class), resolvedClasses("code"));
        assertEquals(Set.of(ObjectParameter.class, BooleanParameter.class), resolvedClasses("tag"));
    }

    @Test
    public void testNullSchema() {
        assertEquals(Set.of(StringParameter.class, NullParameter.class), resolvedClasses("reason"));
    }

    @Test
    public void testArrayItems() {
        Set<Class<?>> classes = new HashSet<>();
        for (int i = 0; i < DRAWS; i++) {
            classes.add(((ArrayParameter) resolvedProperty("scores")).getReferenceElement().getClass());
        }
        assertEquals(Set.of(NumberParameter.class, BooleanParameter.class), classes);
    }

    @Test
    public void testNested() {
        assertEquals(Set.of(Set.of("a", "b"), Set.of("c", "d")), resolvedNames("nested"));
        assertEquals(Set.of(Set.of("x", "z"), Set.of("y", "z")), resolvedNames("mixed"));
    }

    @Test
    public void testPropertySharedByMergedSchemas() {
        ObjectParameter shared = (ObjectParameter) resolvedProperty("shared");
        assertEquals(Set.of("contact", "first", "second"), names(shared));
        assertInstanceOf(StringParameter.class, property(shared, "contact"));
    }

    @Test
    public void testUnresolvableRemoved() {
        assertNull(resolvedProperty("conflict"));
    }

    @Test
    public void testOriginalOperationUnchanged() {
        String before = createPet.getRequestBody().toString();
        Operation resolved = createPet.deepClone();
        CombinedSchemasResolver.resolve(resolved);
        assertEquals(before, createPet.getRequestBody().toString());
        assertInstanceOf(OneOfParameter.class, property((ObjectParameter) createPet.getRequestBody(), "code"));
    }

    @Test
    public void testValidJson() throws IOException {
        for (int i = 0; i < DRAWS; i++) {
            Operation operation = (i % 2 == 0 ? new NominalFuzzer(createPet).generateTestSequences(1) :
                    new ExperienceFuzzer(createPet).generateTestSequences(1)).get(0).getFirst().getFuzzedOperation();
            Buffer buffer = new Buffer();
            new RequestManager(operation).buildRequest().body().writeTo(buffer);
            // The type adapter is strict, unlike JsonParser
            JsonElement body = new Gson().getAdapter(JsonElement.class).fromJson(buffer.readUtf8());
            assertTrue(body.getAsJsonObject().has("code"));
            assertTrue(body.getAsJsonObject().has("reason"));
            assertTrue(body.getAsJsonObject().getAsJsonObject("type").has("id"));
        }
    }

    private static Parameter resolvedProperty(String name) {
        Operation operation = createPet.deepClone();
        CombinedSchemasResolver.resolve(operation);
        Parameter property = property((ObjectParameter) operation.getRequestBody(), name);
        if (property != null) {
            assertSame(operation, property.getOperation());
        }
        return property;
    }

    private static Parameter property(ObjectParameter object, String name) {
        return object.getProperties().stream().filter(p -> p.getName().toString().equals(name)).findFirst().orElse(null);
    }

    private static Set<Class<?>> resolvedClasses(String name) {
        Set<Class<?>> classes = new HashSet<>();
        for (int i = 0; i < DRAWS; i++) {
            classes.add(resolvedProperty(name).getClass());
        }
        return classes;
    }

    private static Set<Set<String>> resolvedNames(String name) {
        Set<Set<String>> names = new HashSet<>();
        for (int i = 0; i < DRAWS; i++) {
            names.add(names(resolvedProperty(name)));
        }
        return names;
    }

    private static Set<String> names(Parameter object) {
        return ((ObjectParameter) object).getProperties().stream().map(p -> p.getName().toString()).collect(Collectors.toSet());
    }
}
