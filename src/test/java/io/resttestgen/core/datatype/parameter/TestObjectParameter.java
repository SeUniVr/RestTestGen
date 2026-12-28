package io.resttestgen.core.datatype.parameter;

import com.google.gson.JsonParser;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class TestObjectParameter {

    @Test
    public void testAddChild() {
        ObjectParameter objectParameter = new ObjectParameter();
        StringParameter str1 = new StringParameter();
        str1.setName(new ParameterName("name"));

        objectParameter.addChild(str1);
        assertEquals(1, objectParameter.getChildren().size());
        assertEquals(str1, objectParameter.getChildren().stream().findFirst().get());

        StringParameter str2 = new StringParameter();
        str2.setName(new ParameterName("name"));
        objectParameter.addChild(str2);

        assertEquals(1, objectParameter.getChildren().size());
        assertEquals(str1.merge(str2), objectParameter.getChildren().stream().findFirst().get());

        NumberParameter num1 = new NumberParameter();
        num1.setName(new ParameterName("other"));
        objectParameter.addChild(num1);
        assertEquals(2, objectParameter.getChildren().size());
        assertEquals(1, objectParameter.getChildren().stream().filter(p -> p.equals(num1)).count());
    }

    @Test
    public void testJsonPropertiesWithEquivalentNames() {

        // Names are trimmed: properties whose names only differ in spaces are the same, the first one is kept
        for (String other : new String[]{"null", "1", "true", "{}", "[]", "\"text\""}) {
            ObjectParameter object = parse("{\"\": \"first\", \"   \": " + other + ", \"id\": 7}");
            assertEquals(2, object.getChildren().size(), other);
            assertEquals("first", getValue(object, ""), other);
            assertEquals(7.0, ((Number) getValue(object, "id")).doubleValue(), other);
        }

        // Also when the incompatible properties are nested
        ObjectParameter nested = parse("{\"a\": {\"x\": 1}, \"a \": {\"x\": \"text\"}, \"id\": 7}");
        assertEquals(2, nested.getChildren().size());
    }

    private static ObjectParameter parse(String json) {
        return (ObjectParameter) ParameterFactory.getParameter(JsonParser.parseString(json), null);
    }

    private static Object getValue(ObjectParameter object, String name) {
        return ((LeafParameter) object.getChildren().stream().filter(p -> p.getName().toString().equals(name))
                .findFirst().get()).getConcreteValue();
    }
}
