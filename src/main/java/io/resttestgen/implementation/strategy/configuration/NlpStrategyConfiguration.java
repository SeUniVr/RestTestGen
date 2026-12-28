package io.resttestgen.implementation.strategy.configuration;

import io.resttestgen.core.testing.StrategyConfiguration;

public class NlpStrategyConfiguration extends StrategyConfiguration {

    private String ruleExtractorUrl; // The environment variable RULE_EXTRACTOR_URL prevails

    public String getRuleExtractorUrl() {
        return ruleExtractorUrl;
    }

    public void setRuleExtractorUrl(String ruleExtractorUrl) {
        this.ruleExtractorUrl = ruleExtractorUrl;
    }
}
