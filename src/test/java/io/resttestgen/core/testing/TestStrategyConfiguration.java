package io.resttestgen.core.testing;

import io.resttestgen.boot.InvalidConfigurationException;
import io.resttestgen.implementation.strategy.configuration.DeepReinforcementLearningStrategyConfiguration;
import io.resttestgen.implementation.strategy.configuration.NlpStrategyConfiguration;
import io.resttestgen.implementation.strategy.configuration.NominalAndErrorStrategyConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class TestStrategyConfiguration {

    @TempDir
    private Path directory;

    private <T extends StrategyConfiguration> T load(Class<T> type, String content) throws IOException {
        return StrategyConfiguration.loadConfiguration(type, Files.writeString(directory.resolve("config.yml"), content).toFile());
    }

    @Test
    public void testValidOptions() throws IOException {
        assertEquals(3, load(NominalAndErrorStrategyConfiguration.class, "NominalAndErrorStrategy:\n  numberOfSequences: 3\n").getNumberOfSequences());
        DeepReinforcementLearningStrategyConfiguration deepRest = load(DeepReinforcementLearningStrategyConfiguration.class,
                "DeepReinforcementLearningStrategy:\n  disableDrl: true\n  namedPipesPath: [/pipes]\n  intensificationProbability: 7\n");
        assertTrue(deepRest.isDisableDrl());
        assertEquals("/pipes", deepRest.getNamedPipesPath().get(0));
        assertEquals(7, deepRest.getIntensificationProbability());

        assertEquals("http://rule-extractor:4000", load(NlpStrategyConfiguration.class,
                "NlpStrategy:\n  ruleExtractorUrl: http://rule-extractor:4000\n").getRuleExtractorUrl());

        // Default configuration: other strategies, empty sections and files, and the old time budget
        for (String content : new String[]{"", "OtherStrategy:\n  foo: 3\n", "NominalAndErrorStrategy:\n",
                "NominalAndErrorStrategy: {}\n", "NominalAndErrorStrategy:\n  timeBudget: 3600\n"}) {
            assertEquals(20, load(NominalAndErrorStrategyConfiguration.class, content).getNumberOfSequences(), content);
        }
    }

    /**
     * The section of DeepREST can also have the name of the strategy. The name of its configuration prevails.
     */
    @Test
    public void testDeepRestSection() throws IOException {
        Class<DeepReinforcementLearningStrategyConfiguration> type = DeepReinforcementLearningStrategyConfiguration.class;
        assertTrue(load(type, "DeepRestStrategy:\n  disableDrl: true\n").isDisableDrl());
        assertFalse(load(type, "DeepRestStrategy:\n  disableDrl: true\nDeepReinforcementLearningStrategy:\n  disableDrl: false\n").isDisableDrl());
    }

    @Test
    public void testInvalidOptions() {
        for (String content : new String[]{"NominalAndErrorStrategy:\n  foo: 3\n", "NominalAndErrorStrategy:\n  numberOfSequences: many\n",
                "NominalAndErrorStrategy: 100\n", "NominalAndErrorStrategy: [", "only text"}) {
            InvalidConfigurationException e = assertThrows(InvalidConfigurationException.class,
                    () -> load(NominalAndErrorStrategyConfiguration.class, content), content);
            assertTrue(e.getMessage().contains("strategy-config.yml"), e.getMessage());
        }
        assertTrue(assertThrows(InvalidConfigurationException.class, () -> load(NominalAndErrorStrategyConfiguration.class,
                "NominalAndErrorStrategy:\n  foo: 3\n")).getMessage().contains("maxErrorTimePercentage, numberOfSequences"));
    }
}
