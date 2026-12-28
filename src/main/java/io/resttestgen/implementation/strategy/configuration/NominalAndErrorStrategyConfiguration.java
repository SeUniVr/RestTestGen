package io.resttestgen.implementation.strategy.configuration;

import io.resttestgen.core.testing.StrategyConfiguration;

public class NominalAndErrorStrategyConfiguration extends StrategyConfiguration {

    private int numberOfSequences = 20;
    private int maxErrorTimePercentage = 40; // 0-100, only used with a time budget

    public int getNumberOfSequences() {
        return numberOfSequences;
    }

    public void setNumberOfSequences(int numberOfSequences) {
        this.numberOfSequences = numberOfSequences;
    }

    public int getMaxErrorTimePercentage() {
        return maxErrorTimePercentage;
    }

    public void setMaxErrorTimePercentage(int maxErrorTimePercentage) {
        this.maxErrorTimePercentage = maxErrorTimePercentage;
    }
}
