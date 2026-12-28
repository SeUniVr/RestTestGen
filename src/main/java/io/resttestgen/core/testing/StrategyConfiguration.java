package io.resttestgen.core.testing;

import io.resttestgen.boot.InvalidConfigurationException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

public abstract class StrategyConfiguration {

    private static final Logger logger = LogManager.getLogger(StrategyConfiguration.class);
    private static final String strategyConfigurationFile = "strategy-config.yml";

    private static final String DEEPREST_SECTION = "DeepReinforcementLearningStrategy";
    private static final String DEEPREST_STRATEGY = "DeepRestStrategy";
    private static final List<String> SECTIONS = List.of("NominalAndErrorStrategy", "NlpStrategy", DEEPREST_STRATEGY, DEEPREST_SECTION);

    /**
     * Loads strategy configuration from file. If configuration is not available on file, returns default configuration.
     * @param type the type of the StrategyConfiguration.
     * @return the configuration.
     * @param <T> only supports subclasses of StrategyConfiguration.
     */
    public static <T extends StrategyConfiguration> T loadConfiguration(Class<T> type) {
        return loadConfiguration(type, new File(strategyConfigurationFile));
    }

    @SuppressWarnings("unchecked")
    static <T extends StrategyConfiguration> T loadConfiguration(Class<T> type, File file) {

        Yaml yaml = new Yaml();
        if (file.exists()) {
            String strategyName = type.getSimpleName().substring(0, type.getSimpleName().length() - "Configuration".length());
            try {
                InputStream inputStream = new FileInputStream(file);
                Map<String, Object> fileContent = yaml.load(inputStream);
                if (fileContent != null) {
                    warnAboutUnknownSections(fileContent.keySet(), strategyName);

                    // The name of the strategy is accepted too
                    if (strategyName.equals(DEEPREST_SECTION) && !fileContent.containsKey(DEEPREST_SECTION)) {
                        strategyName = DEEPREST_STRATEGY;
                    }
                    Object thisConfigurationContent = fileContent.get(strategyName);
                    if (thisConfigurationContent != null) {

                        // Until v25.12 it was an option of some strategies
                        if (thisConfigurationContent instanceof Map && ((Map<?, ?>) thisConfigurationContent).remove("timeBudget") != null) {
                            logger.warn("The option 'timeBudget' in {} is ignored. Use the one of rtg-config.yml, or the argument -t.", strategyConfigurationFile);
                        }
                        String thisConfigurationYaml = yaml.dump(thisConfigurationContent);
                        if (thisConfigurationYaml.length() > 2) {
                            checkOptions(strategyName, thisConfigurationContent, type);
                            return yaml.loadAs(thisConfigurationYaml, type);
                        }
                    }
                }
            } catch (YAMLException | ClassCastException e) {
                throw new InvalidConfigurationException("Could not read " + strategyConfigurationFile + ": " + e.getMessage());
            } catch (FileNotFoundException e) {
                logger.warn("Strategy configuration file not found. Using default configuration for strategy.");
            }
        }

        Constructor<?> constructor = null;
        try {
            constructor = type.getConstructor();
            return (T) constructor.newInstance();
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException | NoSuchMethodException e) {
            // This should never happen... Added to remove "might be null" warning.
            e.printStackTrace();
            throw new RuntimeException();
        }
    }

    private static void warnAboutUnknownSections(Set<String> sections, String strategyName) {
        for (Object section : sections) {
            if (!SECTIONS.contains(String.valueOf(section)) && !strategyName.equals(section)) {
                logger.warn("Ignoring unknown section '{}' in {}. The available sections are: {}.", section,
                        strategyConfigurationFile, String.join(", ", SECTIONS));
            }
        }
        if (sections.contains(DEEPREST_STRATEGY) && sections.contains(DEEPREST_SECTION)) {
            logger.warn("Ignoring section '{}' in {}, since there is also '{}'.", DEEPREST_STRATEGY, strategyConfigurationFile, DEEPREST_SECTION);
        }
    }

    private static void checkOptions(String strategyName, Object content, Class<?> type) {

        if (!(content instanceof Map)) {
            throw new InvalidConfigurationException("The section '" + strategyName + "' of " + strategyConfigurationFile +
                    " must contain a list of options with their values.");
        }

        // Get the available options from the setters of the configuration
        Set<String> options = Arrays.stream(type.getMethods()).map(Method::getName)
                .filter(name -> name.startsWith("set") && name.length() > 3)
                .map(name -> Character.toLowerCase(name.charAt(3)) + name.substring(4))
                .collect(Collectors.toCollection(TreeSet::new));

        // Check that all the options in the file are available
        for (Object option : ((Map<?, ?>) content).keySet()) {
            if (!options.contains(String.valueOf(option))) {
                throw new InvalidConfigurationException("Unknown option '" + option + "' in the section '" + strategyName +
                        "' of " + strategyConfigurationFile + ". The available options are: " + String.join(", ", options) + ".");
            }
        }
    }
}
