package io.resttestgen.core.requestmanager;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.openapi.OpenApi;
import io.resttestgen.core.openapi.Operation;
import okhttp3.HttpUrl;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Values of path and query parameters reach the server unchanged, whatever characters they contain.
 */
public class TestUrlEncoding {

    private static final List<String> VALUES = List.of("abc", "a&b=c", "50%", "a%20b", "a+b", "a#b", "a?b", "a b", "à",
            "cost$5", "$1", "a/b", "/", "a\\b", "{tagId}", "a|b", "[a]", "a,b", "a;b", "...");

    private static OpenApi openApi;

    @BeforeAll
    public static void setUp() throws IOException {
        openApi = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("url-encoding")).getOpenAPI();
    }

    @Test
    public void testQueryParameters() {
        for (String value : VALUES) {
            HttpUrl url = url(value, "q");
            assertEquals(List.of(value), url.queryParameterValues("q"));
            assertEquals(Set.of("q"), url.queryParameterNames());
        }
    }

    @Test
    public void testPathParameters() {
        for (String value : VALUES) {
            assertEquals(List.of("api", "pets", value, "tags", "1"), url(value, "petId").pathSegments());
        }
    }

    @Test
    public void testPathParametersThatChangeTheEndpoint() {
        for (String value : List.of("", ".", "..")) {
            assertEquals(List.of("api", "pets", "petId", "tags", "1"), url(value, "petId").pathSegments());
        }
    }

    @Test
    public void testPathParametersWithoutValue() {
        assertEquals(List.of("api", "styles", ".label", ";matrix=matrix", "list"),
                new RequestManager(operation("/styles")).buildRequest().url().pathSegments());
    }

    @Test
    public void testOriginalValueIsKept() {
        Operation operation = operation("/pets");
        operation.getReferenceLeaves().forEach(leaf -> leaf.setValueManually("a/b&c"));
        new RequestManager(operation).buildRequest();
        operation.getReferenceLeaves().forEach(leaf -> assertEquals("a/b&c", leaf.getValue()));
    }

    @Test
    public void testStyles() {
        Operation operation = operation("/styles");
        for (Parameter parameter : operation.getAllRequestParameters()) {
            if (parameter instanceof ArrayParameter) {
                for (String value : List.of("x&", "y z")) {
                    LeafParameter element = (LeafParameter) ((ArrayParameter) parameter).getReferenceElement().deepClone();
                    element.setValueManually(value);
                    ((ArrayParameter) parameter).addElement(element);
                }
            }
        }
        operation.getLeaves().stream().filter(leaf -> leaf.getValue() == null).forEach(leaf -> leaf.setValueManually("v/w"));
        HttpUrl url = new RequestManager(operation).buildRequest().url();

        assertEquals(List.of("api", "styles", ".v/w", ";matrix=v/w", "x&,y z"), url.pathSegments());
        assertEquals(List.of("x&", "y z"), url.queryParameterValues("exploded"));
        assertEquals(List.of("x&,y z"), url.queryParameterValues("commas"));
        assertEquals(List.of("x&|y z"), url.queryParameterValues("pipes"));
        assertEquals(List.of("x& y z"), url.queryParameterValues("spaces"));
        assertEquals(List.of("v/w"), url.queryParameterValues("deep[a]"));
        assertEquals(Set.of("exploded", "commas", "pipes", "spaces", "deep[a]"), url.queryParameterNames());
    }

    private static HttpUrl url(String value, String parameterName) {
        Operation operation = operation("/pets");
        operation.getReferenceLeaves().forEach(leaf ->
                leaf.setValueManually(leaf.getName().toString().equals(parameterName) ? value : "1"));
        return new RequestManager(operation).buildRequest().url();
    }

    private static Operation operation(String endpoint) {
        return openApi.getOperations().stream().filter(o -> o.getEndpoint().startsWith(endpoint)).findFirst().orElseThrow()
                .deepClone();
    }
}
