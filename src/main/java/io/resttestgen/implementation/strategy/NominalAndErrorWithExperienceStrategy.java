package io.resttestgen.implementation.strategy;

import io.resttestgen.core.Environment;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.NominalPhase;
import io.resttestgen.core.testing.Strategy;
import io.resttestgen.core.testing.StrategyConfiguration;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.core.testing.TimeBudget;
import io.resttestgen.core.testing.operationsorter.OperationsSorter;
import io.resttestgen.implementation.fuzzer.ErrorFuzzer;
import io.resttestgen.implementation.fuzzer.ExperienceFuzzer;
import io.resttestgen.implementation.operationssorter.GraphBasedOperationsSorter;
import io.resttestgen.implementation.oracle.StatusCodeOracle;
import io.resttestgen.implementation.strategy.configuration.NominalAndErrorStrategyConfiguration;
import io.resttestgen.implementation.writer.CoverageReportWriter;
import io.resttestgen.implementation.writer.ReportWriter;
import io.resttestgen.implementation.writer.RestAssuredWriter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

@SuppressWarnings("unused")
public class NominalAndErrorWithExperienceStrategy extends Strategy {

    private static final Logger logger = LogManager.getLogger(NominalAndErrorWithExperienceStrategy.class);
    private final NominalAndErrorStrategyConfiguration config = StrategyConfiguration.loadConfiguration(NominalAndErrorStrategyConfiguration.class);

    private static final int ERROR_TEST_COUNT = 10;
    private TestSequence globalNominalTestSequence = new TestSequence();

    // Sequences of the current operation that are still to be executed
    private final Deque<TestSequence> nominalSequences = new ArrayDeque<>();

    public void start() {

        OperationsSorter sorter = new GraphBasedOperationsSorter();
        TimeBudget timeBudget = Environment.getInstance().getTimeBudget();
        NominalPhase nominalPhase = new NominalPhase(timeBudget, config.getMaxErrorTimePercentage());
        while (true) {
            executeNominalFuzzer(sorter, nominalPhase);

            // Keep only successful test interactions in the sequence
            globalNominalTestSequence.filterBySuccessfulStatusCode();

            //GraphTestCase.generateGraph(globalNominalTestSequence);

            double errorStart = timeBudget.getElapsedSeconds();
            int errorTests = new ErrorFuzzer(globalNominalTestSequence).generateTestSequences(ERROR_TEST_COUNT).size();

            // Resume nominal testing if it was stopped to leave time to error tests, and they ended early
            if (sorter.isEmpty() || isTimeOver()) {
                break;
            }
            nominalPhase.resume(errorTests, timeBudget.getElapsedSeconds() - errorStart);
            globalNominalTestSequence = new TestSequence();
        }

        try {
            CoverageReportWriter coverageReportWriter = new CoverageReportWriter(TestRunner.getInstance().getCoverage());
            coverageReportWriter.write();
        } catch (IOException e) {
            logger.warn("Could not write Coverage report to file.");
            e.printStackTrace();
        }
    }

    private void executeNominalFuzzer(OperationsSorter sorter, NominalPhase nominalPhase) {
        ErrorFuzzer errorFuzzer = new ErrorFuzzer(globalNominalTestSequence);

        // According to the order provided by the graph, execute the nominal fuzzer
        while (!sorter.isEmpty() && !nominalPhase.isOver()) {
            if (nominalSequences.isEmpty()) {
                Operation operationToTest = sorter.getFirst();
                logger.debug("Testing operation {}", operationToTest);
                ExperienceFuzzer experienceFuzzer = new ExperienceFuzzer(operationToTest);
                nominalSequences.addAll(experienceFuzzer.generateTestSequences(20));
            }

            while (!nominalSequences.isEmpty() && !nominalPhase.isOver()) {
                TestSequence testSequence = nominalSequences.removeFirst();

                // Run test sequence
                TestRunner testRunner = TestRunner.getInstance();
                testRunner.run(testSequence);
                // Evaluate sequence with oracles
                StatusCodeOracle statusCodeOracle = new StatusCodeOracle();
                statusCodeOracle.assertTestSequence(testSequence);

                // Write report to file
                try {
                    ReportWriter reportWriter = new ReportWriter(testSequence);
                    reportWriter.write();
                    RestAssuredWriter restAssuredWriter = new RestAssuredWriter(testSequence);
                    restAssuredWriter.write();
                } catch (IOException e) {
                    logger.warn("Could not write report to file.");
                    e.printStackTrace();
                }

                globalNominalTestSequence.append(testSequence);
                if (Environment.getInstance().getTimeBudget().isLimited()) {
                    nominalPhase.addNominalTest(errorFuzzer.countMutants(testSequence, ERROR_TEST_COUNT));
                }
            }
            if (nominalSequences.isEmpty()) {
                sorter.removeFirst();
            }
        }
    }
}
