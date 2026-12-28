package io.resttestgen.core.openapi;

import io.resttestgen.boot.ApiUnderTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Specification extensions (x-) in the paths object can have any value and are ignored.
 */
public class TestPathExtensions {

    @BeforeAll
    public static void setNormalizer() {
        Helper.setNormalizer();
    }

    @Test
    public void testStringExtensionInPaths() throws InvalidOpenApiException, IOException {
        OpenApi openApi = OpenApiParser.parse(ApiUnderTest.loadTestApiFromFile("path-extensions"));

        assertEquals(2, openApi.getOperations().size());
        // The parameter shared by the path is still copied to its operations
        openApi.getOperations().forEach(operation -> assertEquals(1, operation.getPathParameters().size()));
    }
}
