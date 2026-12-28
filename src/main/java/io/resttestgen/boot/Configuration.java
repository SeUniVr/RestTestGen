package io.resttestgen.boot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class Configuration {

    private static final Logger logger = LogManager.getLogger(Configuration.class);
    private static final Yaml yaml = new Yaml();
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private static final File ymlConfig = new File("./rtg-config.yml");
    private static final File yamlConfig = new File("./rtg-config.yaml");
    private static final File jsonConfig = new File("./rtg-config.json");

    private static final List<String> LOG_LEVELS = List.of("DEBUG", "INFO", "WARN", "ERROR");
    private static final List<String> OPTIONS = List.of("apiUnderTest", "logVerbosity", "testingSessionName", "resultsLocation",
            "strategyClassName", "timeBudget", "qualifiableNames", "qualifiableParameterNames", "odgFileName", "compressResults");

    private Level logVerbosity;
    private String apiUnderTest;
    private String strategyClassName;
    private LocalDateTime timestamp;
    private String testingSessionName;
    private final List<String> qualifiableParameterNames;
    private boolean globalOutputPath;
    private String odgFileName;
    private long timeBudget;
    private boolean compressResults = true;

    /**
     * Initializes the default configuration
     */
    private Configuration() {

        logVerbosity = Level.INFO;

        apiUnderTest = "bookstore";

        // Choose random testing session name with date and random number
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
        timestamp = LocalDateTime.now();
        testingSessionName = "testing-session-" + dtf.format(timestamp);

        // Use the local path (API path) by default
        globalOutputPath = false;

        strategyClassName = "NominalAndErrorStrategy";

        odgFileName = "odg.dot";

        // No limit by default
        timeBudget = 0;

        qualifiableParameterNames = new ArrayList<>();
        qualifiableParameterNames.add("id");
        qualifiableParameterNames.add("name");
    }

    public Level getLogVerbosity() {
        return logVerbosity;
    }

    public void setLogVerbosity(Level logVerbosity) {
        this.logVerbosity = logVerbosity;
    }

    /**
     * Sets the verbosity of the log. Values that are not valid are ignored.
     * @param logVerbosity DEBUG, INFO, WARN, or ERROR.
     */
    public void setLogVerbosity(String logVerbosity) {
        if (LOG_LEVELS.contains(logVerbosity.toUpperCase())) {
            this.logVerbosity = Level.getLevel(logVerbosity.toUpperCase());
        } else {
            logger.warn("The log verbosity '{}' is not valid. The available ones are: {}.", logVerbosity, String.join(", ", LOG_LEVELS));
        }
    }

    public String getTestingSessionName() {
        return testingSessionName;
    }

    public void setTestingSessionName(String testingSessionName) {
        this.testingSessionName = testingSessionName;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public String getOutputPath() {
        StringBuilder outputPath = new StringBuilder(System.getProperty("user.dir")).append("/");
        if (!globalOutputPath) {
            outputPath.append("apis/").append(apiUnderTest).append("/");
        }
        outputPath.append("results/");
        return outputPath.toString();
    }

    public String getStrategyClassName() {
        return strategyClassName;
    }

    public void setStrategyClassName(String strategyClassName) {
        this.strategyClassName = strategyClassName;
    }

    public void setResultsLocation(String location) {
        if (location.trim().equalsIgnoreCase("global")) {
            this.globalOutputPath = true;
            return;
        }
        this.globalOutputPath = false;
    }

    public boolean isCompressResults() {
        return compressResults;
    }

    /**
     * @param compressResults true to write JSON reports and REST Assured tests in compressed archives, false for a file each.
     */
    public void setCompressResults(boolean compressResults) {
        this.compressResults = compressResults;
    }

    public List<String> getQualifiableParameterNames() {
        return Collections.unmodifiableList(this.qualifiableParameterNames);
    }

    public void clearQualifiableParameterNames() {
        this.qualifiableParameterNames.clear();
    }

    public void addQualifiableParameterName(String qualifiableParameterName) {
        this.qualifiableParameterNames.add(qualifiableParameterName);
    }

    public String getOdgFileName() {
        return odgFileName;
    }

    public void setOdgFileName(String odgFileName) {
        this.odgFileName = odgFileName;
    }

    /**
     * Returns the maximum duration of the test.
     * @return the duration in seconds, 0 for no limit.
     */
    public long getTimeBudget() {
        return timeBudget;
    }

    /**
     * Sets the maximum duration of the test. Values that are not valid are ignored.
     * @param timeBudget the number of seconds, 0 for no limit.
     */
    public void setTimeBudget(String timeBudget) {
        if (timeBudget != null && timeBudget.matches("\\d{1,9}(\\.0)?")) { // Integers in JSON are read as decimals
            this.timeBudget = Long.parseLong(timeBudget.replace(".0", ""));
        } else {
            logger.warn("The time budget '{}' is not a valid number of seconds. Ignoring it.", timeBudget);
        }
    }

    public String getApiUnderTest() {
        return apiUnderTest;
    }

    public void setApiUnderTest(String apiUnderTest) {
        this.apiUnderTest = apiUnderTest;
    }

    public static Configuration defaultConfiguration() {
        return new Configuration();
    }

    @SuppressWarnings("unchecked")
    public static Configuration fromFile() throws IOException {

        // Load default configuration
        Configuration configuration = Configuration.defaultConfiguration();

        Object content;

        // Search for the configuration file
        try {
            if (ymlConfig.exists()) {
                content = yaml.load(new FileInputStream(ymlConfig));
            } else if (yamlConfig.exists()) {
                content = yaml.load(new FileInputStream(yamlConfig));
            } else if (jsonConfig.exists()) {
                content = gson.fromJson(Files.newBufferedReader(jsonConfig.toPath()), Object.class);
            } else {
                logger.warn("RestTestGen configuration file not found. Using default configuration.");
                return configuration;
            }
        } catch (YAMLException | JsonParseException e) {
            throw new InvalidConfigurationException("Could not read the RestTestGen configuration file: " + e.getMessage());
        }

        // An empty file
        if (content == null) {
            logger.warn("The RestTestGen configuration file is empty. Using default configuration.");
            return configuration;
        }

        if (!(content instanceof Map)) {
            throw new InvalidConfigurationException("The RestTestGen configuration file must contain a list of options with their values.");
        }
        configuration.update((Map<String, Object>) content);
        return configuration;
    }

    /**
     * Overwrites the configuration with the options read from a file.
     */
    void update(Map<String, Object> configMap) {

        // Warn about unknown options
        for (Object option : configMap.keySet()) {
            if (!OPTIONS.contains(String.valueOf(option))) {
                logger.warn("Ignoring unknown option '{}' in the RestTestGen configuration file. The available options are: {}.",
                        option, String.join(", ", OPTIONS));
            }
        }

        // Set the options that are available
        if (configMap.get("apiUnderTest") != null) {
            setApiUnderTest(configMap.get("apiUnderTest").toString());
        }
        if (configMap.get("logVerbosity") != null) {
            setLogVerbosity(configMap.get("logVerbosity").toString());
        }
        if (configMap.get("testingSessionName") != null) {
            setTestingSessionName(configMap.get("testingSessionName").toString());
        }
        if (configMap.get("strategyClassName") != null) {
            setStrategyClassName(configMap.get("strategyClassName").toString());
        }
        if (configMap.get("timeBudget") != null) {
            setTimeBudget(configMap.get("timeBudget").toString());
        }
        if (configMap.get("odgFileName") != null) {
            setOdgFileName(configMap.get("odgFileName").toString());
        }

        // Get qualifiable names (the option has two names)
        for (String option : List.of("qualifiableNames", "qualifiableParameterNames")) {
            Object names = configMap.get(option);
            if (names != null) {
                (names instanceof List ? (List<?>) names : List.of(names)).stream().filter(Objects::nonNull)
                        .forEach(name -> addQualifiableParameterName(name.toString()));
            }
        }

        if (configMap.get("resultsLocation") != null) {
            setResultsLocation(configMap.get("resultsLocation").toString());
        }
        if (configMap.get("compressResults") != null) {
            String value = configMap.get("compressResults").toString();
            if (!value.matches("(?i)true|false")) {
                throw new InvalidConfigurationException("The option compressResults must be true or false, not '" + value + "'.");
            }
            setCompressResults(Boolean.parseBoolean(value));
        }
    }
}
