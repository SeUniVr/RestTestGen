package io.resttestgen.boot;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AuthenticationInfo {

    private static final Logger logger = LogManager.getLogger(AuthenticationInfo.class);

    private static final Pattern ARGUMENT = Pattern.compile("\"([^\"]*)\"(?=\\s|$)|'([^']*)'(?=\\s|$)|\\S+");

    private String description;
    private String command;
    private ParameterName parameterName;
    private String value;
    private ParameterLocation in;
    private Long duration;
    private Long lastAuthUnixTimeStamp = 0L;

    private final static String ignoredAuthInfoError = "This authentication information will be probably ignored.";

    public AuthenticationInfo(String description, String command) {
        this.description = description;
        this.command = command;
    }

    /**
     * Performs authentication by running the authentication script.
     * @return true if the authentication succeeded, false otherwise.
     */
    public boolean authenticate() {

        // Store current time to be used as authentication time if authentication is successful
        long currentUnixTime = getCurrentUnixTimeStamp();

        // Proceed only if the command is not null or too short
        if (command == null || command.trim().length() <= 1) {
            logger.warn("Invalid authentication command specified in the API configuration for '{}'. " + ignoredAuthInfoError, description);
            return false;
        }

        StringBuilder stringBuilder = new StringBuilder();

        try {
            Process process = Runtime.getRuntime().exec(splitCommand(command));
            BufferedReader stdInput = new BufferedReader(new InputStreamReader(process.getInputStream()));
            BufferedReader stdError = new BufferedReader(new InputStreamReader(process.getErrorStream()));
            String s;
            while ((s = stdError.readLine()) != null) {
                logger.error(s);
            }
            while ((s = stdInput.readLine()) != null) {
                stringBuilder.append(s);
            }
        } catch (IOException e) {
            logger.error("Could not execute authentication script for '{}'. " + ignoredAuthInfoError, description);
        }

        // The value and the duration can be both strings and numbers
        String newName, newValue;
        ParameterLocation newLocation;
        long newDuration;
        try {
            JsonObject output = new Gson().fromJson(stringBuilder.toString(), JsonObject.class);
            newName = output.get("name").getAsString();
            newValue = output.get("value").getAsString();
            newLocation = ParameterLocation.getLocationFromString(output.get("in").getAsString());
            newDuration = (long) output.get("duration").getAsDouble();
        } catch (JsonParseException | NullPointerException | IllegalStateException | UnsupportedOperationException |
                 NumberFormatException e) {
            logger.error("Authorization script must return a JSON object with the fields 'name', 'value', 'in', 'duration', in the format specified in the README.md file. Instead, its result was: {}. " + ignoredAuthInfoError, stringBuilder);
            return false;
        }
        if (newLocation == ParameterLocation.UNKNOWN) {
            logger.error("Authorization script returned an unsupported location. " + ignoredAuthInfoError);
            return false;
        }

        // Use info to fill instance of the class
        setParameterName(new ParameterName(newName));
        setValue(newValue);
        setIn(newLocation);
        setDuration(newDuration);

        // Finally, set authentication time with the time in which this method was called
        this.lastAuthUnixTimeStamp = currentUnixTime;

        return true;
    }

    /**
     * Splits a command at spaces, except for the arguments in single or double quotes. Quotes in the middle of an
     * argument are part of it.
     */
    static String[] splitCommand(String command) {

        List<String> arguments = new ArrayList<>();
        Matcher matcher = ARGUMENT.matcher(command);

        while (matcher.find()) {
            if (matcher.group(1) != null) {
                arguments.add(matcher.group(1));
            } else if (matcher.group(2) != null) {
                arguments.add(matcher.group(2));
            } else {
                arguments.add(matcher.group());
            }
        }

        return arguments.toArray(new String[0]);
    }

    /**
     * Checks if the system is authenticated by verifying that all the relevant attributes of the class are set, and
     * the authentication is not expired.
     * @return true if the system is currently authenticated.
     */
    public boolean isAuthenticated() {
        return parameterName != null && value != null && in != null && duration != null &&
                getCurrentUnixTimeStamp() < lastAuthUnixTimeStamp + duration;
    }

    /**
     * Performs authentication if the system is not authenticated.
     * @return true if authentication succeeded, or if authentication was already processed.
     */
    public boolean authenticateIfNot() {
        if (!isAuthenticated()) {
            return authenticate();
        }
        return true;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCommand() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command;
    }

    public ParameterName getParameterName() {
        authenticateIfNot();
        return parameterName;
    }

    public void setParameterName(ParameterName parameterName) {
        this.parameterName = parameterName;
    }

    public String getValue() {
        authenticateIfNot();
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public ParameterLocation getIn() {
        authenticateIfNot();
        return in;
    }

    public void setIn(ParameterLocation in) {
        this.in = in;
    }

    public Long getDuration() {
        return duration;
    }

    public void setDuration(Long duration) {
        this.duration = duration;
    }

    public Long getLastAuthUnixTimeStamp() {
        return lastAuthUnixTimeStamp;
    }

    private long getCurrentUnixTimeStamp() {
        return Instant.now().getEpochSecond();
    }
}
