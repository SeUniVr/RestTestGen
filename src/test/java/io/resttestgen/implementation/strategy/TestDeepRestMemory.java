package io.resttestgen.implementation.strategy;

import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.ParameterFactory;
import io.resttestgen.core.datatype.parameter.ParameterUtils;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestSequence;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The parsed responses are freed after each request of DeepREST, and the values stored in the dictionary do not change.
 */
public class TestDeepRestMemory {

    private Operation operation;

    @BeforeEach
    public void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("exported-tests"));
        operation = Environment.getInstance().getOpenAPI().getOperations().iterator().next().deepClone();
    }

    @Test
    public void testDetachedLeaves() {
        List<LeafParameter> leaves = respond("[{\"id\": 1, \"owner\": {\"id\": 2}, \"tags\": [\"a\", \"b\"]}, {\"id\": 3}]");
        List<String> paths = leaves.stream().map(LeafParameter::getJsonPath).toList();
        List<Object> values = leaves.stream().map(LeafParameter::getConcreteValue).toList();
        List<Integer> hashCodes = leaves.stream().map(LeafParameter::hashCode).toList();
        int distinct = new HashSet<>(leaves).size();
        assertTrue(paths.contains("$[0]['owner']['id']") && paths.contains("$[0]['tags'][1]"), paths.toString());

        free();
        for (int i = 0; i < leaves.size(); i++) {
            assertNull(leaves.get(i).getParent());
            assertSame(operation, leaves.get(i).getOperation());
            assertEquals(paths.get(i), leaves.get(i).getJsonPath());
            assertEquals(values.get(i), leaves.get(i).getConcreteValue());
            assertEquals(hashCodes.get(i), leaves.get(i).hashCode());
        }
        assertEquals(distinct, new HashSet<>(leaves).size());
    }

    @Test
    public void testFreedResponses() {
        respond("[{\"id\": 1}, {\"id\": 2}, {\"id\": 3}]");
        free();
        assertTrue(operation.getOutputParameters().isEmpty());

        // Exported tests need to know if the response was empty
        assertEquals(1, ParameterUtils.getLeaves(operation.getResponseBody()).size());
        respond("[]");
        free();
        assertTrue(operation.getResponseBody().isEmpty());
        operation.setResponseBody(null);
        free();
        assertNull(operation.getResponseBody());
    }

    private List<LeafParameter> respond(String json) {
        operation.setResponseBody((StructuredParameter) ParameterFactory.getParameter(JsonParser.parseString(json), null));
        return new ArrayList<>(ParameterUtils.getLeaves(operation.getResponseBody()));
    }

    private void free() {
        TestSequence sequence = new TestSequence();
        sequence.append(new TestInteraction(operation));
        DeepRestStrategy.freeResponses(sequence);
    }
}
