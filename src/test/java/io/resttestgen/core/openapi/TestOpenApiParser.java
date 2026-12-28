package io.resttestgen.core.openapi;

import com.google.gson.Gson;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.core.datatype.NormalizedParameterName;
import io.resttestgen.core.datatype.parameter.Parameter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class TestOpenApiParser {

    private static final Logger logger = LogManager.getLogger(TestOpenApiParser.class);

    @BeforeAll
    public static void setNormalizer() {
        Helper.setNormalizer();
    }

    @Test
    public void testPetstoreNormalizer() throws InvalidOpenApiException, IOException {
        logger.info("Testing PetStore parameter name normalizer.");
        OpenApi openAPI = OpenApiParser.parse(ApiUnderTest.loadApiFromFile("petstore-vuln"));

        Set<Parameter> params = new HashSet<>();
        for (Operation op : openAPI.getOperations()) {
            params.addAll(op.getReferenceLeaves());
            params.addAll(op.getOutputParametersSet());
        }

        Set<NormalizedParameterName> norm = new HashSet<>();
        for (Parameter p : params) {
            norm.add(p.getNormalizedName());
        }

        logger.debug(norm);

        assertTrue(norm.contains(new NormalizedParameterName("PetId")));
        assertTrue(norm.contains(new NormalizedParameterName("PetName")));
        assertTrue(norm.contains(new NormalizedParameterName("TagId")));
        assertTrue(norm.contains(new NormalizedParameterName("TagName")));
        assertTrue(norm.contains(new NormalizedParameterName("CategoriId")));
        assertTrue(norm.contains(new NormalizedParameterName("CategoriName")));
        assertTrue(norm.contains(new NormalizedParameterName("PhotoUrl")));
        assertTrue(norm.contains(new NormalizedParameterName("Statu")));
    }

    @Test
    public void testInvalidSpecifications() throws IOException {
        for (String name : List.of("not-a-json", "not-a-spec", "no-valid-server")) {
            ApiUnderTest api = ApiUnderTest.loadTestApiFromFile(name);
            assertThrows(InvalidOpenApiException.class, () -> OpenApiParser.parse(api), name);
        }
    }

    @Test
    public void testServerVariables() throws IOException {
        ApiUnderTest api = ApiUnderTest.loadTestApiFromFile("recursive-ref");
        api.setSpecificationFileName("../../../../src/test/resources/specifications/awsMigrationHub.json");
        assertEquals("http://mgh.us-east-1.amazonaws.com", OpenApiParser.parse(api).getDefaultServer().toString());
    }

    @Test
    public void testParsingOfRealSpecifications() throws IOException {
        for (String name : List.of("realworld", "atmosphere", "apis-guru", "billingo", "circleci", "configcat",
                "docker-engine", "exavault", "postman", "google-calendar", "justeat-uk")) {
            ApiUnderTest api = ApiUnderTest.loadTestApiFromFile(name);
            OpenApi openApi = OpenApiParser.parse(api);

            // Each method of each path is an operation
            int expected = 0;
            Map<String, Map<String, Object>> paths = (Map<String, Map<String, Object>>) Helper.getJSONMap(api.getComputedJsonSpecificationPath()).get("paths");
            for (Map<String, Object> path : paths.values()) {
                expected += (int) path.keySet().stream()
                        .filter(Set.of("get", "post", "put", "patch", "delete", "head", "options", "trace")::contains).count();
            }
            assertEquals(expected, openApi.getOperations().size(), name);
        }
    }
}
