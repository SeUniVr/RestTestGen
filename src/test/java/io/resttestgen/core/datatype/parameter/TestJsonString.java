package io.resttestgen.core.datatype.parameter;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Parameters are written as valid JSON: the elements of arrays have no name, whatever their type.
 */
public class TestJsonString {

    @Test
    public void testArraysOfLeaves() throws IOException {
        assertArray("{type: integer}", "[138, 4]", 138, 4);
        assertArray("{type: number}", "[0.5, 2]", 0.5, 2.0);
        assertArray("{type: boolean}", "[true, false]", true, false);
        assertArray("{type: 'null'}", "[null]", (Object) null);
        assertArray("{type: string}", "['a', 'b']", "a", "b");
    }

    @Test
    public void testArrayOfArrays() throws IOException {
        ArrayParameter matrix = (ArrayParameter) parameter("{type: array, items: {type: array, items: {type: integer}}}", "m");
        ArrayParameter row = (ArrayParameter) matrix.getReferenceElement().deepClone();
        addElement(row, 1);
        addElement(row, 2);
        matrix.addElement(row);
        assertJson("{'m': [[1, 2]]}", "{" + matrix.getJsonString() + "}");
    }

    @Test
    public void testArrayOfObjects() throws IOException {
        ArrayParameter array = (ArrayParameter) parameter(
                "{type: array, items: {type: object, properties: {id: {type: integer}, tags: {type: array, items: {type: integer}}}}}", "pets");
        ObjectParameter pet = (ObjectParameter) array.getReferenceElement().deepClone();
        for (Parameter property : pet.getProperties()) {
            if (property instanceof ArrayParameter) {
                addElement((ArrayParameter) property, 7);
            } else {
                ((LeafParameter) property).setValueManually(1);
            }
        }
        array.addElement(pet);
        assertJson("{'pets': [{'id': 1, 'tags': [7]}]}", "{" + array.getJsonString() + "}");
    }

    @Test
    public void testRootArray() throws IOException {
        ArrayParameter array = (ArrayParameter) parameter("{type: array, items: {type: integer}}", "");
        addElement(array, 1);
        assertJson("[1]", array.getJsonString());
    }

    private static void assertArray(String items, String expected, Object... values) throws IOException {
        ArrayParameter array = (ArrayParameter) parameter("{type: array, items: " + items + "}", "ids");
        for (Object value : values) {
            addElement(array, value);
        }
        assertJson("{'ids': " + expected + "}", "{" + array.getJsonString() + "}");
    }

    private static void addElement(ArrayParameter array, Object value) {
        LeafParameter element = (LeafParameter) array.getReferenceElement().deepClone();
        element.setValueManually(value);
        array.addElement(element);
    }

    @SuppressWarnings("unchecked")
    private static Parameter parameter(String schema, String name) {
        Map<String, Object> map = new Gson().fromJson(schema, Map.class);
        map.put("in", "request_body");
        return ParameterFactory.getParameter(map, name);
    }

    private static void assertJson(String expected, String actual) throws IOException {
        // The type adapter is strict, unlike JsonParser
        assertEquals(JsonParser.parseString(expected), new Gson().getAdapter(JsonElement.class).fromJson(actual));
    }
}
