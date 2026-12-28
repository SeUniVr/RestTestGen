package io.resttestgen.boot.cli;

import io.resttestgen.boot.InvalidConfigurationException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@SuppressWarnings("unchecked")

public class CommandOptions {

    protected ArrayList<String> arguments;
    public CommandOptions(String[] args) {
        parse(args);
    }

    public void parse(String[] args) {
        arguments = new ArrayList<>();
        arguments.addAll(Arrays.asList(args));
    }

    public int size() {
        return arguments.size();
    }

    public boolean hasOption(String option) {
        int index = searchOption(option);
        return index >= 0;
    }

    public int searchOption(String option) {
        String str;
        for (int i = 0; i < arguments.size(); i++) {
            str = arguments.get(i);
            if (str.equalsIgnoreCase(option)) {
                return i;
            }
        }
        return -1;
    }

    public String valueOf(String option) {
        int index = searchOption(option);
        if (index >= 0) {
            if (index + 1 >= arguments.size() || isOption(arguments.get(index + 1))) {
                throw new InvalidConfigurationException("The argument " + option + " needs a value.");
            }
            return arguments.get(index + 1);
        }
        return null;
    }

    /**
     * @param optionsWithValue the supported options, all followed by a value.
     * @return the arguments that are not supported options nor their values.
     */
    public List<String> getUnknownArguments(List<String> optionsWithValue) {
        List<String> unknown = new ArrayList<>();
        for (int i = 0; i < arguments.size(); i++) {
            if (optionsWithValue.contains(arguments.get(i).toLowerCase())) {
                i++;
            } else {
                unknown.add(arguments.get(i));
            }
        }
        return unknown;
    }

    private static boolean isOption(String argument) {
        return argument.matches("--?[a-zA-Z].*");
    }
}