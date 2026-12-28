package io.resttestgen.core.datatype.parameter;

import com.google.gson.Gson;
import io.resttestgen.core.datatype.parameter.combined.CombinedSchemaParameter;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Clones of combined schemas keep the schemas they combine.
 */
public class TestCombinedSchemaClone {

    @Test
    @SuppressWarnings("unchecked")
    public void testClone() {
        for (String keyword : new String[]{"allOf", "oneOf", "anyOf"}) {
            Map<String, Object> schema = new Gson().fromJson(
                    "{in: request_body, " + keyword + ": [{type: string}, {type: integer}]}", Map.class);
            CombinedSchemaParameter combined = (CombinedSchemaParameter) ParameterFactory.getParameter(schema, "code");
            CombinedSchemaParameter clone = (CombinedSchemaParameter) combined.deepClone();
            assertEquals(2, clone.getParametersSchemas().size());
            for (int i = 0; i < 2; i++) {
                assertNotSame(combined.getParametersSchemas().get(i), clone.getParametersSchemas().get(i));
                assertSame(combined.getParametersSchemas().get(i).getClass(), clone.getParametersSchemas().get(i).getClass());
                assertSame(clone, clone.getParametersSchemas().get(i).getParent());
            }
        }
    }
}
