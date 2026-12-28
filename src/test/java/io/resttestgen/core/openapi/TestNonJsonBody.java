package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.helper.RequestManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bodies declared with a media type other than application/json: JSON variants are parsed as JSON, other media types
 * when their schema is an object or an array, plain strings never. JSON variants are sent with their own media type.
 */
public class TestNonJsonBody {

    private static OpenApi openApi;

    @BeforeAll
    public static void parse() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("non-json-body")).getOpenAPI();
    }

    @Test
    public void testOctetStreamWithObjectSchema() {
        Operation operation = operation("/files/{fileId}");
        assertProperties(operation.getRequestBody(), Set.of("name", "trashed", "parents"));
        assertEquals("application/octet-stream", operation.getRequestContentType());
    }

    @Test
    public void testJsonSuffixResponse() {
        assertProperties(operation("/files/{fileId}").getOutputParameters().get("200"),
                Set.of("name", "trashed", "parents"));
    }

    @Test
    public void testJsonVariantPreferredToPlainText() {
        Operation operation = operation("/notes/{noteId}");
        assertProperties(operation.getRequestBody(), Set.of("text"));
        assertEquals("application/merge-patch+json", operation.getRequestContentType());
    }

    @Test
    public void testContentTypeOfRequests() {
        assertEquals("application/merge-patch+json; charset=utf-8", sentContentType("/notes/{noteId}"));
        assertEquals("application/json; charset=utf-8", sentContentType("/tags"));
        assertEquals("application/json; charset=utf-8", sentContentType("/files/{fileId}"));
    }

    @Test
    public void testEmptyContentSkipped() {
        Operation operation = operation("/search");
        assertProperties(operation.getRequestBody(), Set.of("text"));
        assertEquals("application/x-www-form-urlencoded", operation.getRequestContentType());
    }

    @Test
    public void testPlainString() {
        assertInstanceOf(StringParameter.class, operation("/checkout").getRequestBody());
        assertEquals("text/plain", operation("/checkout").getRequestContentType());
    }

    private static Operation operation(String endpoint) {
        return openApi.getOperations().stream().filter(o -> o.getEndpoint().equals(endpoint)).findFirst().orElseThrow();
    }

    /**
     * Content-Type of the request built for the operation, with a value for every string of its path and body.
     */
    private static String sentContentType(String endpoint) {
        Operation operation = operation(endpoint).deepClone();
        operation.getLeaves().stream().filter(StringParameter.class::isInstance).forEach(l -> l.setValueManually("a"));
        return new RequestManager(operation).buildRequest().body().contentType().toString();
    }

    private static void assertProperties(Parameter body, Set<String> properties) {
        ObjectParameter object = assertInstanceOf(ObjectParameter.class, body);
        assertEquals(properties, object.getProperties().stream()
                .map(p -> p.getName().toString())
                .collect(Collectors.toSet()));
    }
}
