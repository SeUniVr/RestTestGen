package io.resttestgen.core.requestmanager;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.Operation;
import okhttp3.Request;
import okio.Buffer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

public class TestRequestManager {

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
    }

    @Test
    public void testPathParameter() {
        RequestManager requestManager = getRequestManager("getPetById");
        ((NumberParameter) requestManager.getOperation().getPathParameters().iterator().next()).setValueManually(10);
        Request request = requestManager.buildRequest();
        assertEquals("GET", request.method());
        assertEquals("/v2/pet/10", request.url().encodedPath());
        assertNull(request.body());
    }

    @Test
    public void testQueryParameter() {
        RequestManager requestManager = getRequestManager("findPetsByTags");
        ArrayParameter tags = (ArrayParameter) requestManager.getOperation().getQueryParameters().iterator().next();
        for (int i = 1; i < 3; i++) {
            StringParameter tag = (StringParameter) tags.getReferenceElement().deepClone();
            tags.addElement(tag);
            tag.setValueManually("tag" + i);
        }
        assertEquals("tags=tag1&tags=tag2", requestManager.buildRequest().url().encodedQuery());

        requestManager.setNullParameter(tags);
        assertEquals("tags=null", requestManager.buildRequest().url().encodedQuery());
    }

    @Test
    public void testAddAndRemoveParameter() {
        RequestManager requestManager = getRequestManager("findPetsByTags");
        ArrayParameter tags = (ArrayParameter) requestManager.getOperation().getQueryParameters().iterator().next();
        requestManager.removeParameter(tags);
        assertNull(requestManager.buildRequest().url().encodedQuery());
        assertFalse(requestManager.isWellFormed());

        // The operation of the specification does not change
        assertEquals(1, getOperation("findPetsByTags").getQueryParameters().size());

        requestManager.addParameter(tags);
        assertTrue(requestManager.getOperation().getQueryParameters().contains(tags));
    }

    @Test
    public void testBody() throws IOException {
        RequestManager requestManager = getRequestManager("addPet");
        ObjectParameter pet = (ObjectParameter) requestManager.getOperation().getRequestBody();
        ((LeafParameter) pet.getProperties().stream().filter(p -> p.getName().toString().equals("name")).findFirst()
                .orElseThrow()).setValueManually("a \"pet\"");
        Request request = requestManager.buildRequest();
        assertEquals("POST", request.method());
        Buffer buffer = new Buffer();
        request.body().writeTo(buffer);
        assertEquals("{\"name\":\"a \\\"pet\\\"\"}", buffer.readUtf8().replaceAll("\\s*([{}:])\\s*", "$1"));
    }

    private static Operation getOperation(String operationId) {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals(operationId)).findFirst().orElseThrow();
    }

    private static RequestManager getRequestManager(String operationId) {
        return new RequestManager(getOperation(operationId));
    }
}
