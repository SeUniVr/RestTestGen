package io.resttestgen.core.helper;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.openapi.Operation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class TestCrudInformationExtractor {

    private static Environment environment;

    @BeforeAll
    public static void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("bookstore"));
    }

    @Test
    public void testClustering() {
        CrudInformationExtractor crudInformationExtractor = new CrudInformationExtractor();
        crudInformationExtractor.extract();
        for (Operation operation : environment.getOpenAPI().getOperations()) {
            assertTrue(operation.getInferredCrudResourceType().startsWith("Cluster"), operation.toString());
        }

        // The identifier of the resource is found also in path parameters
        Operation getBookById = environment.getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals("getBookById")).findFirst().orElseThrow();
        assertTrue(((LeafParameter) getBookById.getPathParameters().iterator().next()).isInferredResourceIdentifier());
    }
}
