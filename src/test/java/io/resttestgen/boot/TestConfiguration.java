package io.resttestgen.boot;

import io.resttestgen.boot.cli.CommandOptions;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class TestConfiguration {

    private static Configuration getConfiguration(Map<String, Object> options) {
        Configuration configuration = Configuration.defaultConfiguration();
        configuration.update(options);
        return configuration;
    }

    @Test
    public void testOptions() {
        Configuration configuration = getConfiguration(Map.of("apiUnderTest", "api", "strategyClassName", "NominalStrategy",
                "logVerbosity", "warn", "timeBudget", 60, "odgFileName", "graph.dot", "testingSessionName", "session", "foo", 3));
        assertEquals("api", configuration.getApiUnderTest());
        assertEquals("NominalStrategy", configuration.getStrategyClassName());
        assertEquals(Level.WARN, configuration.getLogVerbosity());
        assertEquals(60, configuration.getTimeBudget());
        assertEquals("graph.dot", configuration.getOdgFileName());
        assertEquals("session", configuration.getTestingSessionName());

        assertTrue(configuration.isCompressResults());
        assertFalse(getConfiguration(Map.of("compressResults", false)).isCompressResults());
        assertThrows(InvalidConfigurationException.class, () -> getConfiguration(Map.of("compressResults", "no")));

        // Values that are not valid are ignored
        assertEquals(Level.INFO, getConfiguration(Map.of("logVerbosity", "LOUD")).getLogVerbosity());
    }

    /**
     * Both names of the option are supported, with a list or a single name.
     */
    @Test
    public void testQualifiableNames() {
        for (String option : List.of("qualifiableNames", "qualifiableParameterNames")) {
            assertEquals(List.of("id", "name", "code", "key"),
                    getConfiguration(Map.of(option, List.of("code", "key"))).getQualifiableParameterNames());
            assertEquals(List.of("id", "name", "code"), getConfiguration(Map.of(option, "code")).getQualifiableParameterNames());
        }
    }

    @Test
    public void testArguments() {
        List<String> options = List.of("-a", "-s", "-l", "-t");
        CommandOptions valid = new CommandOptions(new String[]{"-a", "api", "-T", "60"});
        assertEquals("api", valid.valueOf("-a"));
        assertEquals("60", valid.valueOf("-t"));
        assertEquals(List.of(), valid.getUnknownArguments(options));

        CommandOptions unknown = new CommandOptions(new String[]{"-x", "3", "-a", "api", "--foo"});
        assertEquals(List.of("-x", "3", "--foo"), unknown.getUnknownArguments(options));

        for (String[] arguments : new String[][]{{"-t"}, {"-t", "-a", "api"}}) {
            assertTrue(assertThrows(InvalidConfigurationException.class, () -> new CommandOptions(arguments).valueOf("-t"))
                    .getMessage().contains("-t"));
        }
    }
}
