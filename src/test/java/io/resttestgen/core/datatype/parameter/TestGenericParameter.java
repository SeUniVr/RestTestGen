package io.resttestgen.core.datatype.parameter;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.resttestgen.core.datatype.parameter.leaves.GenericParameter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Values of parameters without type are written as valid JSON.
 */
public class TestGenericParameter {

    @Test
    public void testJsonString() throws IOException {
        assertJson("'say \\\"hi\\\"'", "say \"hi\"");
        assertJson("3", 3);
        assertJson("true", true);
        Map<String, Object> object = new HashMap<>();
        object.put("k", "v");
        object.put("n", null);
        assertJson("{'k': 'v', 'n': null}", object);
        assertJson("[1, 'a']", List.of(1, "a"));
    }

    private static void assertJson(String expected, Object value) throws IOException {
        GenericParameter parameter = new GenericParameter(new HashMap<>(Map.of("in", "request_body")), "note");
        parameter.setValueManually(value);
        // The type adapter is strict, unlike JsonParser
        assertEquals(JsonParser.parseString("{'note': " + expected + "}"),
                new Gson().getAdapter(JsonElement.class).fromJson("{" + parameter.getJsonString() + "}"));
    }
}
