package io.resttestgen.boot;

/**
 * An error in the configuration or in the arguments, that the user can fix. The message describes it.
 */
public class InvalidConfigurationException extends IllegalArgumentException {

    public InvalidConfigurationException(String message) {
        super(message);
    }
}
