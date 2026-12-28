package io.resttestgen.implementation.oracle;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpStatusCode;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.helper.CrudInformationExtractor;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestResult;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.implementation.interactionprocessor.JsonParserInteractionProcessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Timestamp;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The vulnerability is reported if both the injected values are returned by the following read operations.
 */
public class TestMassAssignmentOracle {

    private static final MassAssignmentOracle oracle = new MassAssignmentOracle();

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadApiFromFile("bookstore"));
        new CrudInformationExtractor().extract();
        oracle.setUseInferredCRUDInformation(true);
    }

    @Test
    public void testReadOfSingleResource() {
        assertTrue(evaluate(create(5.5), read(5.5), create(6.5), read(6.5)).isFail());

        // The same value could be a coincidence
        assertTrue(evaluate(create(5.5), read(5.5), create(6.5), read(5.5)).isUnknown());
        assertTrue(evaluate(create(5.5), read(1.5), create(6.5), read(1.5)).isPass());
    }

    @Test
    public void testReadOfAllResources() {
        assertTrue(evaluate(create(5.5), readAll(5.5), create(6.5), readAll(6.5)).isFail());

        // The value belongs to another resource
        assertTrue(evaluate(create(9.5), readAll(5.5), create(9.5), readAll(5.5)).isPass());
    }

    @Test
    public void testWithoutInjection() {
        assertTrue(evaluate(readAll(5.5), read(5.5)).isPass());
    }

    @Test
    public void testMissingValues() {

        // The API returns null in place of the injected value
        assertTrue(evaluate(create(5.5), read(null), create(6.5), read(null)).isPass());

        // The API does not return the identifier it declares, or returns it null
        assertTrue(evaluate(create(5.5, "{}"), readAll(5.5), create(6.5, "{}"), readAll(6.5)).isPass());
        assertTrue(evaluate(create(5.5, "{\"id\": null}"), readAll(5.5)).isPass());
        assertTrue(evaluate(create(5.5), execute(operation("GET /books"), "[{\"id\": null}]")).isPass());

        // Nothing is read after the injection
        assertTrue(evaluate(create(5.5)).isPass());
    }

    @Test
    public void testFormatOfNumbers() {

        // Injected as 5.0, returned as 5
        assertTrue(evaluate(create(5.0), read(5), create(6.0), read(6)).isFail());

        // Identifier too big for an integer
        String id = "{\"id\": 3000000000}";
        assertTrue(evaluate(create(5.5, id), readAll(5.5, "3000000000"),
                create(6.5, id), readAll(6.5, "3000000000")).isFail());
    }

    @Test
    public void testIdentifierFromListsOfResources() {
        Operation before = readAll(1.5, "null").getFuzzedOperation();
        assertEquals(7, oracle.extractNewlyCreatedResourceIdentifier(before,
                list("{\"id\": 1}, {\"id\": null}, {\"id\": 7}")));
        assertEquals("3000000000", oracle.extractNewlyCreatedResourceIdentifier(before,
                list("{\"id\": 1}, {\"id\": null}, {\"id\": 3000000000}")));
        assertEquals("a1", oracle.extractNewlyCreatedResourceIdentifier(before,
                list("{\"id\": 1}, {\"id\": null}, {\"id\": \"a1\"}")));

        // Two new resources
        assertNull(oracle.extractNewlyCreatedResourceIdentifier(before,
                list("{\"id\": 1}, {\"id\": 7}, {\"id\": 8}")));
    }

    private static Operation list(String elements) {
        return execute(operation("GET /books"), "[" + elements + "]").getFuzzedOperation();
    }

    /**
     * Creates the book 2, with an injected price.
     */
    private static TestInteraction create(double price) {
        return create(price, "{\"id\": 2}");
    }

    private static TestInteraction create(double price, String responseBody) {
        Operation operation = operation("POST /book");
        LeafParameter injected = operation.getLeaves().stream()
                .filter(l -> l.getName().toString().equals("price")).findFirst().orElseThrow();
        injected.setValueManually(price);
        injected.addTag("injected");
        return execute(operation, responseBody);
    }

    private static TestInteraction read(Number price) {
        return execute(operation("GET /book/{bookId}"), "{\"id\": 2, \"price\": " + price + "}");
    }

    /**
     * The list also contains another book.
     */
    private static TestInteraction readAll(double price) {
        return readAll(price, "2");
    }

    private static TestInteraction readAll(double price, String id) {
        return execute(operation("GET /books"), "[{\"id\": 1, \"price\": 9.5}, {\"id\": " + id + ", \"price\": " + price + "}]");
    }

    private static Operation operation(String name) {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> (o.getMethod() + " " + o.getEndpoint()).equals(name)).findFirst().orElseThrow().deepClone();
    }

    private static TestInteraction execute(Operation operation, String responseBody) {
        TestInteraction interaction = new TestInteraction(operation);
        Timestamp now = new Timestamp(System.currentTimeMillis());
        interaction.setResponseInfo("http/1.1", new HttpStatusCode(200), "", responseBody, now, now);
        new JsonParserInteractionProcessor().process(interaction);
        return interaction;
    }

    private static TestResult evaluate(TestInteraction... interactions) {
        TestSequence sequence = new TestSequence();
        for (TestInteraction interaction : interactions) {
            sequence.append(interaction);
        }
        TestResult result = oracle.assertTestSequence(sequence);
        assertSame(result, sequence.getTestResults().get(oracle));
        return result;
    }
}
