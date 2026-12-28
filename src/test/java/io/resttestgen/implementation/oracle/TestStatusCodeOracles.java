package io.resttestgen.implementation.oracle;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpStatusCode;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.Oracle;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestResult;
import io.resttestgen.core.testing.TestSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Timestamp;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Outcomes assigned by the oracles based on status codes, for nominal and erroneous sequences.
 */
public class TestStatusCodeOracles {

    private static final Oracle NOMINAL = new StatusCodeOracle();
    private static final Oracle ERROR = new ErrorStatusCodeOracle();

    private static Operation operation;

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadApiFromFile("bookstore"));
        operation = Environment.getInstance().getOpenAPI().getOperations().iterator().next();
    }

    @Test
    public void testNominalSequences() {
        for (int code : new int[]{200, 201, 204, 299}) {
            assertTrue(evaluate(NOMINAL, code).isPass(), "" + code);
        }
        for (int code : new int[]{400, 404, 499}) {
            assertTrue(evaluate(NOMINAL, code).isUnknown(), "" + code);
        }
        for (int code : new int[]{500, 503, 599}) {
            assertTrue(evaluate(NOMINAL, code).isFail(), "" + code);
        }
        assertTrue(evaluate(NOMINAL, 302).isPending());
    }

    @Test
    public void testNominalSequencesWithMoreInteractions() {
        assertTrue(evaluate(NOMINAL, 200, 201).isPass());
        assertTrue(evaluate(NOMINAL, 404, 400).isUnknown());

        // All the interactions must be successful, regardless of their order. Redirections are ignored
        assertTrue(evaluate(NOMINAL, 200, 404).isUnknown());
        assertTrue(evaluate(NOMINAL, 404, 200).isUnknown());
        assertTrue(evaluate(NOMINAL, 201, 404, 200).isUnknown());
        assertTrue(evaluate(NOMINAL, 200, 302).isPass());
        assertTrue(evaluate(NOMINAL, 302, 404).isUnknown());

        // A server error is always a failure, regardless of its position
        assertTrue(evaluate(NOMINAL, 500, 200).isFail());
        assertTrue(evaluate(NOMINAL, 200, 500).isFail());
        assertTrue(evaluate(NOMINAL, 404, 500, 200).isFail());
    }

    @Test
    public void testErroneousSequences() {
        assertTrue(evaluate(ERROR, 400).isPass());
        assertTrue(evaluate(ERROR, 200).isFail());
        assertTrue(evaluate(ERROR, 500).isFail());
        assertTrue(evaluate(ERROR, 302).isPending());

        // Only the last interaction is mutated
        assertTrue(evaluate(ERROR, 200, 400).isPass());
        assertTrue(evaluate(ERROR, 400, 200).isFail());
    }

    @Test
    public void testWithoutResponse() {
        for (Oracle oracle : new Oracle[]{NOMINAL, ERROR}) {
            assertTrue(evaluate(oracle, 0).isError());
            assertTrue(evaluate(oracle, 200, 0).isError());
            assertTrue(evaluate(oracle, 0, 500).isError());
        }
    }

    @Test
    public void testResultAddedToSequence() {
        for (Oracle oracle : new Oracle[]{NOMINAL, ERROR}) {
            TestSequence sequence = sequence(200);
            TestResult result = oracle.assertTestSequence(sequence);
            assertSame(result, sequence.getTestResults().get(oracle));
        }
    }

    private static TestResult evaluate(Oracle oracle, int... codes) {
        return oracle.assertTestSequence(sequence(codes));
    }

    /**
     * An interaction for each status code, not executed if 0.
     */
    private static TestSequence sequence(int... codes) {
        TestSequence sequence = new TestSequence();
        for (int code : codes) {
            TestInteraction interaction = new TestInteraction(operation.deepClone());
            if (code != 0) {
                Timestamp now = new Timestamp(System.currentTimeMillis());
                interaction.setResponseInfo("http/1.1", new HttpStatusCode(code), "", "", now, now);
            }
            sequence.append(interaction);
        }
        return sequence;
    }
}
