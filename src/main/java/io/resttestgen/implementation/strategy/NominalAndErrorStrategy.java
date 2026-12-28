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
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.operationssorter.GraphBasedOperationsSorter;
import io.resttestgen.implementation.oracle.StatusCodeOracle;
import io.resttestgen.implementation.strategy.configuration.NominalAndErrorStrategyConfiguration;
import io.resttestgen.implementation.writer.CoverageReportWriter;
import io.resttestgen.implementation.writer.HtmlReportWriter;
import io.resttestgen.implementation.writer.ReportWriter;
import io.resttestgen.implementation.writer.RestAssuredWriter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

@SuppressWarnings("unused")
public class NominalAndErrorStrategy extends Strategy {

    private static final Logger logger = LogManager.getLogger(NominalAndErrorStrategy.class);
    private final NominalAndErrorStrategyConfiguration config = StrategyConfiguration.loadConfiguration(NominalAndErrorStrategyConfiguration.class);
    private static final int ERROR_TEST_COUNT = 10;
    private TestSequence globalNominalTestSequence = new TestSequence();

    // Sequences of the current operation that are still to be executed
    private final Deque<TestSequence> nominalSequences = new ArrayDeque<>();

    public void start() {
        HtmlReportWriter htmlReportWriter = initializeHtmlReportWriter();
        List<TestSequence> testSequencesToReport = new ArrayList<>();

        OperationsSorter sorter = new GraphBasedOperationsSorter();
        TimeBudget timeBudget = Environment.getInstance().getTimeBudget();
        NominalPhase nominalPhase = new NominalPhase(timeBudget, config.getMaxErrorTimePercentage());
        while (true) {
            executeNominalFuzzer(sorter, nominalPhase, testSequencesToReport);
            // Keep only successful test interactions in the sequence
            globalNominalTestSequence.filterBySuccessfulStatusCode();

            //GraphTestCase.generateGraph(globalNominalTestSequence);

            double errorStart = timeBudget.getElapsedSeconds();
            int errorTests = executeErrorFuzzer(testSequencesToReport);

            // Resume nominal testing if it was stopped to leave time to error tests, and they ended early
            if (sorter.isEmpty() || isTimeOver()) {
                break;
            }
            nominalPhase.resume(errorTests, timeBudget.getElapsedSeconds() - errorStart);
            globalNominalTestSequence = new TestSequence();
        }
        writeCoverageReport(htmlReportWriter);
        
        htmlReportWriter.populateCoverageCollection(TestRunner.getInstance().getCoverage());
        injectTestSequenceData(htmlReportWriter, testSequencesToReport);
    }

    private HtmlReportWriter initializeHtmlReportWriter() {
        HtmlReportWriter htmlReportWriter = new HtmlReportWriter(Environment.getInstance().getConfiguration());
        try {
            htmlReportWriter.createReportResourcesFiles();
        } catch (IOException e) {
            logger.warn("Could not copy folders from template-resources", e);
        }
        return htmlReportWriter;
    }

    private void executeNominalFuzzer(OperationsSorter sorter, NominalPhase nominalPhase, List<TestSequence> testSequencesToReport) {
        ErrorFuzzer errorFuzzer = new ErrorFuzzer(globalNominalTestSequence);

        // According to the order provided by the graph, execute the nominal fuzzer
        while (!sorter.isEmpty() && !nominalPhase.isOver()) {

            // Generate the sequences, unless some of the previous operation are left
            if (nominalSequences.isEmpty()) {
                Operation operationToTest = sorter.getFirst();
                logger.debug("Testing operation {}", operationToTest);
                NominalFuzzer nominalFuzzer = new NominalFuzzer(operationToTest);
                nominalSequences.addAll(nominalFuzzer.generateTestSequences(config.getNumberOfSequences()));
            }

            // Execute and evaluate the sequences
            while (!nominalSequences.isEmpty() && !nominalPhase.isOver()) {
                TestSequence testSequence = nominalSequences.removeFirst();
                runAndEvaluateTestSequence(testSequence);
                writeTestSequenceReport(testSequence);
                testSequencesToReport.add(testSequence);
                globalNominalTestSequence.append(testSequence);

                // Update the time needed by error tests
                if (Environment.getInstance().getTimeBudget().isLimited()) {
                    nominalPhase.addNominalTest(errorFuzzer.countMutants(testSequence, ERROR_TEST_COUNT));
                }
            }

            if (nominalSequences.isEmpty()) {
                sorter.removeFirst();
            }
        }
    }

    private void runAndEvaluateTestSequence(TestSequence testSequence) {
        TestRunner testRunner = TestRunner.getInstance();
        testRunner.run(testSequence);

        StatusCodeOracle statusCodeOracle = new StatusCodeOracle();
        statusCodeOracle.assertTestSequence(testSequence);
    }

    private void writeTestSequenceReport(TestSequence testSequence) {
        try {
            ReportWriter reportWriter = new ReportWriter(testSequence);
            reportWriter.write();
            RestAssuredWriter restAssuredWriter = new RestAssuredWriter(testSequence);
            restAssuredWriter.write();
        } catch (IOException e) {
            logger.warn("Could not write test sequence report to file.", e);
        }
    }

    private int executeErrorFuzzer(List<TestSequence> testSequencesToReport) {
        ErrorFuzzer errorFuzzer = new ErrorFuzzer(globalNominalTestSequence);
        List<TestSequence> errorFuzzerTestSequences = errorFuzzer.generateTestSequences(ERROR_TEST_COUNT);
        testSequencesToReport.addAll(errorFuzzerTestSequences);
        return errorFuzzerTestSequences.size();
    }

    private void writeCoverageReport(HtmlReportWriter htmlReportWriter) {
        try {
            CoverageReportWriter coverageReportWriter = new CoverageReportWriter(TestRunner.getInstance().getCoverage());
            coverageReportWriter.write();
        } catch (IOException e) {
            logger.warn("Could not write test coverage report to file.", e);
        }
    }

    private void injectTestSequenceData(HtmlReportWriter htmlReportWriter, List<TestSequence> testSequencesToReport) {
        logger.debug("Injecting test sequences into JS constants file.");
        try {
            htmlReportWriter.injectTestSequenceData(testSequencesToReport);
        } catch (IOException e) {
            logger.warn("Could not write test sequence data to JavaScript constants file.", e);
        }
        logger.debug("Done injecting test sequences into JS constants file.");
    }
}
