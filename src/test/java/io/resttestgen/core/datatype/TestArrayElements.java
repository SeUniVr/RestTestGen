package io.resttestgen.core.datatype;

import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.dictionary.DictionaryEntry;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.implementation.interactionprocessor.RequestDictionaryInteractionProcessor;
import io.resttestgen.implementation.mutator.parameter.WrongTypeParameterMutator;
import okio.Buffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The elements of an array are distinct, even if they are equal because the value is ignored.
 */
public class TestArrayElements {

    @BeforeEach
    public void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("array-elements"));
    }

    @Test
    public void testReplacedElements() {
        for (List<String> values : List.of(List.of("a", "b", "c"), List.of("a", "a", "a"))) {
            for (int i = 0; i < 3; i++) {
                Operation operation = getOperation();
                ArrayParameter tags = getArray(operation, "tags", values);
                Parameter reference = tags.getReferenceElement();
                LeafParameter element = (LeafParameter) tags.getElements().get(i);
                NumberParameter number = new NumberParameter(element);
                number.setValueManually(42);
                assertTrue(element.replace(number));

                assertSame(number, tags.getElements().get(i));
                assertSame(tags, number.getParent());
                assertSame(operation, number.getOperation());
                assertSame(reference, tags.getReferenceElement());
                String expected = "\"" + values.get(0) + "\", \"" + values.get(1) + "\", \"" + values.get(2) + "\"";
                String[] elements = expected.split(", ");
                elements[i] = "42";
                assertEquals(JsonParser.parseString("{\"tags\": [" + String.join(", ", elements) + "]}"),
                        JsonParser.parseString(getBody(operation)));
            }
        }
    }

    /**
     * The new element can have the same type, and so be equal to the reference element.
     */
    @Test
    public void testReplacedWithSameType() {
        ArrayParameter tags = getArray(getOperation(), "tags", List.of("a", "b"));
        Parameter reference = tags.getReferenceElement();
        for (StringParameter element : List.of(new StringParameter(tags.getElements().get(1)),
                (StringParameter) tags.getElements().get(1).deepClone())) {
            element.setValueManually("c");
            assertTrue(tags.getElements().get(1).replace(element));
            assertSame(element, tags.getElements().get(1));
            assertSame(reference, tags.getReferenceElement());
            assertEquals(2, tags.getElements().size());
        }
    }

    /**
     * SubSequenceErrorFuzzer replaces again parameters that are already mutated.
     */
    @Test
    public void testRepeatedReplacement() {
        Operation operation = getOperation();
        ArrayParameter tags = getArray(operation, "tags", List.of("a", "b"));
        Parameter reference = tags.getReferenceElement();
        Parameter element = tags.getElements().get(1);
        assertTrue(element.replace(element));
        assertEquals("{\"tags\": [\"a\", \"b\"]}", getBody(operation));

        NumberParameter number = new NumberParameter(element);
        number.setValueManually(42);
        element.replace(number);
        element.replace(number);
        assertEquals("{\"tags\": [\"a\", 42]}", getBody(operation));
        assertSame(reference, tags.getReferenceElement());

        // Also for the properties of objects
        ArrayParameter owners = getArray(getOperation(), "owners", List.of("x"));
        ObjectParameter owner = (ObjectParameter) owners.getElements().get(0);
        Parameter name = owner.getProperties().get(0);
        assertTrue(name.replace(name));
        assertEquals(2, owner.getProperties().size());
        NumberParameter newName = new NumberParameter(name);
        name.replace(newName);
        name.replace(newName);
        assertEquals(2, owner.getProperties().size());
        assertTrue(owner.getProperties().contains(newName));
    }

    @Test
    public void testRemovedElements() {
        for (int i = 0; i < 3; i++) {
            ArrayParameter tags = getArray(getOperation(), "tags", List.of("a", "b", "c"));
            Parameter element = tags.getElements().get(i);
            Parameter reference = tags.getReferenceElement();
            element.remove();
            assertEquals(2, tags.getElements().size());
            assertTrue(tags.getElements().stream().noneMatch(e -> e == element));
            assertSame(reference, tags.getReferenceElement());
        }
    }

    /**
     * Without elements to replace or remove, the reference element is.
     */
    @Test
    public void testReferenceElement() {
        ArrayParameter tags = getArray(getOperation(), "tags", List.of("a"));
        NumberParameter number = new NumberParameter(tags.getReferenceElement());
        assertTrue(tags.getReferenceElement().replace(number));
        assertSame(number, tags.getReferenceElement());
        assertEquals(1, tags.getElements().size());
        assertTrue(tags.removeChild(number));
        assertNull(tags.getReferenceElement());
        assertFalse(tags.removeChild(new StringParameter()));
    }

    /**
     * Mutations are in the request, in arrays of the query and of the body, also in objects.
     */
    @Test
    public void testMutationsAreSent() {
        for (int i = 0; i < 100; i++) {
            for (String name : List.of("tags", "ids", "codes")) {
                Operation operation = getOperation();
                ArrayParameter array = getArray(operation, name, name.equals("tags") ? List.of("a", "b") : List.of(1, 2));
                String original = getRequest(operation);
                new WrongTypeParameterMutator().mutate(array.getElements().get(1));
                assertNotEquals(original, getRequest(operation), name);
                assertEquals(2, array.getElements().size());
            }
            Operation operation = getOperation();
            ArrayParameter owners = getArray(operation, "owners", List.of("x", "y"));
            String original = getRequest(operation);
            new WrongTypeParameterMutator().mutate(((ObjectParameter) owners.getElements().get(1)).getProperties().get(0));
            assertNotEquals(original, getRequest(operation));
        }
    }

    @Test
    public void testRequestDictionary() {
        Operation operation = getOperation();
        getArray(operation, "tags", Arrays.asList("a", "b", "b"));
        getArray(operation, "owners", List.of("x", "y"));
        new RequestDictionaryInteractionProcessor().process(new TestInteraction(operation));
        assertEquals(Set.of("a", "b"), getStoredValues("tags"));
        assertEquals(Set.of("x", "y"), getStoredValues("name"));
        assertEquals(Set.of(), getStoredValues("note"));
    }

    private static Set<Object> getStoredValues(String name) {
        List<DictionaryEntry> entries = Environment.getInstance().getGlobalRequestDictionary()
                .getEntriesByParameterName(new ParameterName(name), ParameterType.STRING);
        Set<Object> values = entries.stream().map(DictionaryEntry::getValue).collect(Collectors.toSet());
        assertEquals(values.size(), entries.size());
        return values;
    }

    private static Operation getOperation() {
        return Environment.getInstance().getOpenAPI().getOperations().iterator().next().deepClone();
    }

    /**
     * Sets the given elements to an array of the operation. The values of objects are those of their first property.
     * @return the array.
     */
    private static ArrayParameter getArray(Operation operation, String name, List<?> values) {
        ArrayParameter array = operation.getArrays().stream().filter(a -> a.getName().toString().equals(name)).findFirst().orElseThrow();
        array.addReferenceElements(values.size());
        for (int i = 0; i < values.size(); i++) {
            Parameter element = array.getElements().get(i);
            ((LeafParameter) (element instanceof ObjectParameter ? ((ObjectParameter) element).getProperties().get(0) : element))
                    .setValueManually(values.get(i));
        }
        return array;
    }

    private static String getRequest(Operation operation) {
        return new RequestManager(operation).buildRequest().url() + " " + getBody(operation);
    }

    private static String getBody(Operation operation) {
        Buffer buffer = new Buffer();
        try {
            new RequestManager(operation).buildRequest().body().writeTo(buffer);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return buffer.readUtf8();
    }
}
