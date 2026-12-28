package io.resttestgen.implementation.strategy;

import com.google.gson.JsonObject;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpStatusCode;
import io.resttestgen.core.datatype.parameter.ParameterUtils;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.helper.DeepReinforcementLearningProxy;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.*;
import io.resttestgen.core.testing.operationsorter.OperationsSorter;
import io.resttestgen.implementation.fuzzer.ExperienceFuzzer;
import io.resttestgen.implementation.fuzzer.IntensificationFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.operationssorter.DeepReinforcementLearningOperationsSorter;
import io.resttestgen.implementation.operationssorter.RandomOperationsSorter;
import io.resttestgen.implementation.oracle.StatusCodeOracle;
import io.resttestgen.implementation.strategy.configuration.DeepReinforcementLearningStrategyConfiguration;
import io.resttestgen.implementation.writer.CoverageReportWriter;
import io.resttestgen.implementation.writer.HtmlReportWriter;
import io.resttestgen.implementation.writer.ReportWriter;
import io.resttestgen.implementation.writer.RestAssuredWriter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class DeepRestStrategy extends Strategy {

    private static final Logger logger = LogManager.getLogger(DeepRestStrategy.class);

    private final DeepReinforcementLearningStrategyConfiguration config =
            StrategyConfiguration.loadConfiguration(DeepReinforcementLearningStrategyConfiguration.class);

    HashSet<Operation> intensificatedOperations = new HashSet<>();

    StatusCodeOracle statusCodeOracle = new StatusCodeOracle();

    @Override
    public void start() {

        HtmlReportWriter htmlReportWriter = initializeHtmlReportWriter();
        List<TestSequence> testSequencesToReport = new ArrayList<>();

        // Request test budget (max of requests sendable by the tool), now set to 50 * (no. of API operations)^2
        final long REQUEST_BUDGET = 50L * Environment.getInstance().getOpenAPI().getOperations().size() * Environment.getInstance().getOpenAPI().getOperations().size();

        // If DRL is disabled, use random sorter, and never contact the Python component
        OperationsSorter sorter;
        if (config.isDisableDrl()) {
            sorter = new RandomOperationsSorter();
        } else {
            DeepReinforcementLearningProxy.initializeDeepReinforcementLearning(config.getNamedPipesPath(),
                    Environment.getInstance().getOpenAPI().getOperations().size());
            sorter = new DeepReinforcementLearningOperationsSorter();
        }

        while (!sorter.isEmpty()) {

            Operation operationToTest = sorter.getFirst();

            logger.debug("Testing operation {}", operationToTest);
            TestSequence nominalSequence;
            if (config.getFuzzer().equals("experience")) {
                ExperienceFuzzer experienceFuzzer = new ExperienceFuzzer(operationToTest);
                nominalSequence = experienceFuzzer.generateTestSequences(1).get(0);
            } else {
                NominalFuzzer nominalFuzzer = new NominalFuzzer(operationToTest);
                nominalSequence = nominalFuzzer.generateTestSequences(1).get(0);
            }

            TestRunner.getInstance().run(nominalSequence);
            HttpStatusCode statusCode = nominalSequence.get(0).getResponseStatusCode();
            if (statusCode == null) {
                //logger.warn("Found NULL status code");
                // Fallback
                statusCode = new HttpStatusCode(400);
            }
            if (!config.isDisableDrl()) {
                DeepReinforcementLearningProxy.sendResult(statusCode);
            }
            testSequencesToReport.add(nominalSequence);
            writeTestSequenceReport(nominalSequence);

            // In case of successful interaction, invoke intensification testing, but only the first time, and then with
            // a low probability. Of course, only if intensification is enabled by configuration
            if (statusCode.isSuccessful() && config.isIntensification()) {
                if (!intensificatedOperations.contains(operationToTest) || (Environment.getInstance().getRandom().nextInt(0, 100) < config.getIntensificationProbability())) {

                    logger.info("Performed successful interaction. Starting intensification for {}.", operationToTest);

                    IntensificationFuzzer intensificationFuzzer = new IntensificationFuzzer(nominalSequence);
                    List<TestSequence> intensificatedSequences = intensificationFuzzer.generateTestSequences(0); // Input to this method is currently ignored

                    intensificatedOperations.add(operationToTest);

                    testSequencesToReport.addAll(intensificatedSequences);
                    intensificatedSequences.forEach(this::writeTestSequenceReport);
                    intensificatedSequences.forEach(DeepRestStrategy::freeResponses);

                    logger.info("Intensification completed. Continuing with testing.");
                }
            }

            freeResponses(nominalSequence);
            sorter.removeFirst();

            // Each operation is provided once: continue with a new order until the budget is over
            if (config.isDisableDrl() && sorter.isEmpty()) {
                sorter = new RandomOperationsSorter();
            }

            if (nominalSequence.getId() > REQUEST_BUDGET) {
                logger.info("Test budget of {} requests is over. Exiting.", REQUEST_BUDGET);
                break;
            }

            // Here the Python component already received the result of the last request
            if (isTimeOver()) {
                break;
            }
        }

        writeCoverageReport(htmlReportWriter);

        htmlReportWriter.populateCoverageCollection(TestRunner.getInstance().getCoverage());
        injectTestSequenceData(htmlReportWriter, testSequencesToReport);
    }

    /**
     * Frees the parsed responses of a sequence, that would fill the memory: sequences are kept until the final report, that
     * only needs the text of the responses. Values in the dictionary are kept, with their path in the response.
     */
    static void freeResponses(TestSequence sequence) {
        for (TestInteraction interaction : sequence.getTestInteractions()) {
            Operation operation = interaction.getFuzzedOperation();
            operation.getOutputParameters().clear();

            StructuredParameter responseBody = operation.getResponseBody();
            if (responseBody == null || responseBody.isEmpty()) {
                continue;
            }

            // Paths contain the position in arrays: get all of them before detaching the leaves
            Map<LeafParameter, String> jsonPaths = new IdentityHashMap<>();
            ParameterUtils.getLeaves(responseBody).forEach(leaf -> jsonPaths.put(leaf, leaf.getJsonPath()));
            jsonPaths.forEach(LeafParameter::detach);

            // REST Assured tests of the next sequences can only read values from responses that are not empty
            JsonObject placeholder = new JsonObject();
            placeholder.addProperty("freed", true);
            operation.setResponseBody(new ObjectParameter(placeholder, null));
        }
    }

    private void writeTestSequenceReport(TestSequence testSequence) {
        try {
            statusCodeOracle.assertTestSequence(testSequence);
            ReportWriter reportWriter = new ReportWriter(testSequence);
            reportWriter.write();
            RestAssuredWriter restAssuredWriter = new RestAssuredWriter(testSequence);
            restAssuredWriter.write();
        } catch (IOException e) {
            logger.warn("Could not write test sequence report to file.", e);
        }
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
