package io.resttestgen.core.datatype.rule;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.helper.jsonserializer.RuleDeserializer;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import kotlin.Pair;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Rules are created from text, and validated by sending requests to an API that accepts only some combinations of
 * parameters.
 */
public class TestRuleValidation {

    private static final ParameterName A = new ParameterName("a");
    private static final ParameterName B = new ParameterName("b");
    private static final ParameterName C = new ParameterName("c");
    private static final ParameterName FORMAT = new ParameterName("format");
    private static final ParameterName PAGES = new ParameterName("pages");

    private HttpServer server;
    private Predicate<Map<String, String>> isAccepted;
    private int rejectionCode = 400;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            Map<String, String> values = new HashMap<>();
            for (String parameter : query == null ? new String[0] : query.split("&")) {
                String[] parts = parameter.split("=", 2);
                values.merge(parts[0], parts[1], (x, y) -> x + "," + y);
            }
            boolean isValid;
            try {
                isValid = isAccepted.test(values);
            } catch (NumberFormatException e) {
                isValid = false;
            }
            exchange.sendResponseHeaders(isValid ? 200 : rejectionCode, -1);
            exchange.close();
        });
        server.start();
        ApiUnderTest api = ApiUnderTest.loadTestApiFromFile("inter-parameter-dependencies");
        api.setHost("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
        Starter.initEnvironment(api);
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    /**
     * Whatever the initial rule on the two parameters is, the actual one is found.
     */
    @Test
    public void testSetRules() {
        for (String initial : List.of("Or(a,b);", "OnlyOne(a,b);", "AllOrNone(a,b);", "ZeroOrOne(a,b);")) {
            Rule rule = create("IPD", initial);
            assertEquals(Set.of(new OrRule(ab())), validate(rule, names -> !names.isEmpty()));
            assertEquals(Set.of(new OnlyOneRule(ab())), validate(rule, names -> names.size() == 1));
            assertEquals(Set.of(new AllOrNoneRule(ab())), validate(rule, names -> names.size() != 1));
            assertEquals(Set.of(new ZeroOrOneRule(ab())), validate(rule, names -> names.size() < 2));
            assertEquals(Set.of(), validate(rule, names -> true));
        }
    }

    @Test
    public void testSetRulesOfUnknownParameters() {
        assertEquals(Set.of(), validate(create("IPD", "Or(x,y);"), names -> true));
        assertEquals(Set.of(), validate(create("IPD", "OnlyOne(a,y);"), names -> true));
    }

    @Test
    public void testRequiresRule() {
        Rule rule = create("IPD", "IF a THEN b;");
        assertEquals(Set.of(rule), validate(rule, names -> !names.contains("a") || names.contains("b")));
        assertEquals(Set.of(), validate(rule, names -> true));
    }

    @Test
    public void testRulesFromText() {
        Rule or = create("IPD", "Or(a, b);");
        assertEquals(RuleType.OR, or.getRuleType());
        assertEquals(ab(), or.getParameterNames());
        assertEquals(RuleType.ONLY_ONE, create("IPD", "OnlyOne(a, b);").getRuleType());
        assertEquals(RuleType.ALL_OR_NONE, create("IPD", "AllOrNone(a, b);").getRuleType());
        assertEquals(RuleType.ZERO_OR_ONE, create("IPD", "ZeroOrOne(a, b);").getRuleType());
        assertEquals(RuleType.REQUIRES, create("IPD", "IF a THEN b;").getRuleType());
        assertEquals(new MinimumRule(A, 2.5), create("minimum", "2.5"));
        assertEquals(new RequiredRule(A, true), create("required", "true"));
        assertNull(create("IPD", "a > b"));
        assertNull(create("unknown", "a"));
        assertNull(new RuleFactory().createRule(new ParameterName(""), new Pair<>("required", "true")));
    }

    @Test
    public void testApplication() {
        Operation operation = getOperation();
        for (Rule rule : List.of(create("enum", "x"), create("example", "y"), create("default", "z"),
                create("required", "true"), create("minimum", "2"), create("maximum", "5"))) {
            assertFalse(rule.isApplied(operation), rule.toString());
            rule.apply(operation);
            assertTrue(rule.isApplied(operation), rule.toString());
        }
    }

    /**
     * Rules are the same after they are written to JSON and read again.
     */
    @Test
    public void testSerialization() {
        Gson gson = new GsonBuilder().registerTypeAdapter(Rule.class, new RuleDeserializer()).create();
        for (Rule rule : List.of(new OrRule(ab()), new OnlyOneRule(ab()), new AllOrNoneRule(ab()), new ZeroOrOneRule(ab()),
                new MinimumRule(A, 2), new MaximumRule(A, 5), new RequiredRule(A, true), new RemoveRule(A, true),
                new EnumRule(A, "x"), new ExampleRule(A, "x"), new DefaultRule(A, "x"), new RequiresRule("a", "b"),
                create("type", "integer"), create("format", "date"), create("collectionFormat", "csv"),
                create("exclusiveMinimum", "true"), create("exclusiveMaximum", "true"))) {
            Rule read = gson.fromJson(new Gson().toJson(rule), Rule.class);
            assertEquals(rule.getClass(), read.getClass());
            assertEquals(rule.toString(), read.toString());
        }
    }

    /**
     * The API only accepts integers without decimals.
     */
    @Test
    public void testLimitsOfNumbers() {
        Rule maximum = new MaximumRule(PAGES, 10);
        assertEquals(Set.of(maximum), validatePages(maximum, v -> v <= 10));
        assertEquals(Set.of(), validatePages(maximum, v -> true));
        assertEquals(Set.of(), validatePages(maximum, v -> v <= 7));

        Rule minimum = new MinimumRule(PAGES, 3);
        assertEquals(Set.of(minimum), validatePages(minimum, v -> v >= 3));
        assertEquals(Set.of(), validatePages(minimum, v -> true));
        assertEquals(Set.of(), validatePages(minimum, v -> v >= 4));

        // The actual limits are found
        for (long limit : new long[]{11, 12, 20, 21, 1000, Integer.MAX_VALUE}) {
            assertEquals(Set.of(new MaximumRule(PAGES, limit)), validatePages(maximum, v -> v <= limit));
        }
        for (long limit : new long[]{2, 1, 0, -1, -20, Integer.MIN_VALUE}) {
            assertEquals(Set.of(new MinimumRule(PAGES, limit)), validatePages(minimum, v -> v >= limit));
        }
    }

    @Test
    public void testLimitsOfLengths() {
        Rule maximum = new MaximumRule(FORMAT, 10);
        assertEquals(Set.of(maximum), validateValues(maximum, v -> decode(v, "format").length() <= 10));
        assertEquals(Set.of(), validateValues(maximum, v -> true));
        Rule minimum = new MinimumRule(FORMAT, 3);
        assertEquals(Set.of(minimum), validateValues(minimum, v -> decode(v, "format").length() >= 3));
        assertEquals(Set.of(), validateValues(minimum, v -> true));
        assertEquals(Set.of(), validateValues(new MinimumRule(FORMAT, 0), v -> true));
    }

    @Test
    public void testLimitsOfArrays() {
        Rule maximum = new MaximumRule(C, 3);
        assertEquals(Set.of(maximum), validate(getOperation(), maximum, v -> size(v) <= 3));
        assertEquals(Set.of(), validate(getOperation(), maximum, v -> true));
        Rule minimum = new MinimumRule(C, 2);
        assertEquals(Set.of(minimum), validate(getOperation(), minimum, v -> size(v) >= 2 || size(v) == 0));
        assertEquals(Set.of(), validate(getOperation(), minimum, v -> true));
    }

    /**
     * Parameters are required if requests without them are rejected, or cause a server error.
     */
    @Test
    public void testRequiredRule() {
        Rule required = new RequiredRule(PAGES, true);
        for (int code : new int[]{400, 422, 500}) {
            rejectionCode = code;
            assertEquals(Set.of(required), validateValues(required, v -> v.containsKey("pages")));
            assertEquals(Set.of(required), validateValues(new RequiredRule(PAGES, false), v -> v.containsKey("pages")));
            assertEquals(Set.of(), validateValues(required, v -> true));
        }
    }

    @Test
    public void testRequiresRuleWithValues() {
        Rule rule = create("IPD", "IF kind=='book' THEN format=='pdf';");
        assertEquals(Set.of(rule), validateValues(rule, v -> !"book".equals(v.get("kind")) || "pdf".equals(v.get("format"))));
        assertEquals(Set.of(), validateValues(rule, v -> true));
        Rule numericRule = create("IPD", "IF kind=='book' THEN pages==5;");

        // The first request has the value of the rule, the second one another value of the same type
        for (int i = 0; i < 50; i++) {
            List<String> pages = new ArrayList<>();
            assertEquals(Set.of(numericRule), validateValues(numericRule, v -> {
                pages.add(v.get("pages"));
                return "5".equals(v.get("pages"));
            }));
            assertEquals("5", pages.get(0));
            assertNotEquals(5, Long.parseLong(pages.get(1)));
        }
    }

    /**
     * The validation of a rule does not change the sequence, that is used to validate the next ones.
     */
    @Test
    public void testValidationOfMoreRules() {
        isAccepted = v -> v.containsKey("pages") && Long.parseLong(v.get("pages")) >= 3 && Long.parseLong(v.get("pages")) <= 10;
        TestSequence sequence = toSequence(getOperationWithValues());
        for (Rule rule : List.of(new MaximumRule(PAGES, 10), new MinimumRule(PAGES, 3), new RequiredRule(PAGES, true))) {
            assertEquals(Set.of(rule), rule.fineValidate(sequence, Set.of()));
        }
    }

    private static Rule create(String type, String value) {
        return new RuleFactory().createRule(A, new Pair<>(type, value));
    }

    private static HashSet<ParameterName> ab() {
        return new HashSet<>(Set.of(A, B));
    }

    private static Operation getOperation() {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals("Or")).findFirst().orElseThrow().deepClone();
    }

    /**
     * Finds the operation with the parameters kind, format and pages.
     * @return the operation.
     */
    private static Operation getOperationWithValues() {
        Operation operation = Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals("requires-value")).findFirst().orElseThrow().deepClone();
        Map<String, Object> values = Map.of("kind", "book", "format", "pdf", "pages", 5);
        operation.getLeaves().forEach(l -> l.setValueManually(values.get(l.getName().toString())));
        return operation;
    }

    private static String decode(Map<String, String> values, String name) {
        return URLDecoder.decode(values.getOrDefault(name, ""), StandardCharsets.UTF_8);
    }

    private static int size(Map<String, String> values) {
        return values.containsKey("c") ? values.get("c").split(",", -1).length : 0;
    }

    private Set<Rule> validatePages(Rule rule, LongPredicate isAccepted) {
        return validateValues(rule, v -> isAccepted.test(Long.parseLong(v.get("pages"))));
    }

    private Set<Rule> validateValues(Rule rule, Predicate<Map<String, String>> isAccepted) {
        return validate(getOperationWithValues(), rule, isAccepted);
    }

    private Set<Rule> validate(Operation operation, Rule rule, Predicate<Map<String, String>> isAccepted) {
        this.isAccepted = isAccepted;
        return rule.performFineValidationRoutine(toSequence(operation), Set.of());
    }

    private static TestSequence toSequence(Operation operation) {
        return new TestSequence(new NominalFuzzer(operation), new TestInteraction(operation));
    }

    private Set<Rule> validate(Rule rule, Predicate<Set<String>> isAccepted) {
        Operation operation = getOperation();
        operation.getQueryParameters().stream().filter(p -> p.getName().equals(A) || p.getName().equals(B))
                .forEach(p -> ((LeafParameter) p).setValueManually("v"));
        return validate(operation, rule, v -> isAccepted.test(v.keySet()));
    }
}
