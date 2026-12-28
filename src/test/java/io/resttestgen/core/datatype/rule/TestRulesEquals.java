package io.resttestgen.core.datatype.rule;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.ParameterName;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;

public class TestRulesEquals {

    private static Environment environment;

    @BeforeAll
    public static void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
    }

    @Test
    public void allOrNoneEquals() {
        HashSet<ParameterName> parameterNamesA = new HashSet<>();
        parameterNamesA.add(new ParameterName("a"));
        parameterNamesA.add(new ParameterName("B"));
        AllOrNoneRule a = new AllOrNoneRule(parameterNamesA);

        HashSet<ParameterName> parameterNamesB = new HashSet<>();
        parameterNamesB.add(new ParameterName("a"));
        parameterNamesB.add(new ParameterName("B"));
        AllOrNoneRule b = new AllOrNoneRule(parameterNamesB);

        Assertions.assertEquals(a, b);

        HashSet<Rule> rules = new HashSet<>();
        rules.add(a);
        rules.add(b);
        Assertions.assertEquals(1, rules.size());
    }

    @Test
    public void collectionFormatEquals() {
        Rule rule = new CollectionFormatRule(new ParameterName("a"), "csv");
        Assertions.assertEquals(rule, new CollectionFormatRule(new ParameterName("a"), "csv"));
        Assertions.assertEquals(rule.hashCode(), new CollectionFormatRule(new ParameterName("a"), "csv").hashCode());
        Assertions.assertNotEquals(rule, new CollectionFormatRule(new ParameterName("b"), "csv"));
        Assertions.assertNotEquals(rule, new CollectionFormatRule(new ParameterName("a"), "multi"));
    }

    @Test
    public void minimumIsNotMaximum() {
        Assertions.assertEquals(RuleType.MINIMUM, new MinimumRule(new ParameterName("a"), 1).getRuleType());
        Assertions.assertEquals(RuleType.MAXIMUM, new MaximumRule(new ParameterName("a"), 1).getRuleType());
    }

    @Test
    public void defaultEquals() {
        DefaultRule defaultRuleA = new DefaultRule(new ParameterName("a"), "ciao");
        DefaultRule defaultRuleB = new DefaultRule(new ParameterName("a"), "ciao");
        DefaultRule defaultRuleC = new DefaultRule(new ParameterName("aaaa"), "ciao");
        DefaultRule defaultRuleD = new DefaultRule(new ParameterName("a"), "ciaooooo");

        Assertions.assertEquals(defaultRuleA, defaultRuleB);
        Assertions.assertNotEquals(defaultRuleA, defaultRuleC);
        Assertions.assertNotEquals(defaultRuleA, defaultRuleD);

        HashSet<Rule> rules = new HashSet<>();
        rules.add(defaultRuleA);
        rules.add(defaultRuleB);

        Assertions.assertEquals(1, rules.size());

        rules.add(defaultRuleC);

        Assertions.assertEquals(2, rules.size());
    }

    @Test
    public void enumEquals() {
        EnumRule a = new EnumRule(new ParameterName("a"), "ciao");
        Assertions.assertEquals(a, new EnumRule(new ParameterName("a"), "ciao"));
        Assertions.assertEquals(a.hashCode(), new EnumRule(new ParameterName("a"), "ciao").hashCode());
        Assertions.assertNotEquals(a, new EnumRule(new ParameterName("b"), "ciao"));
        Assertions.assertNotEquals(a, new EnumRule(new ParameterName("a"), "hello"));
        Assertions.assertNotEquals(a, new ExampleRule(new ParameterName("a"), "ciao"));
    }
}
