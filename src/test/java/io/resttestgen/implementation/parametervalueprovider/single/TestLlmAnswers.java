package io.resttestgen.implementation.parametervalueprovider.single;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static io.resttestgen.implementation.parametervalueprovider.single.LlmParameterValueProvider.parseValues;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The parameters of an operation are asked together to the LLM, except enums. Imperfect answers are used as far as
 * possible, only valid values are kept, and failed requests do not stop the test. No LLM is contacted.
 */
public class TestLlmAnswers {

    private Path dictionary;
    private LeafParameter leaf;
    private final List<String> prompts = new CopyOnWriteArrayList<>();

    @BeforeEach
    public void setUp() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("values-in-description"));
        dictionary = environment.getApiUnderTest().getDir().toPath().resolve("dictionaries/llm.json");
        leaf = environment.getOpenAPI().getOperations().iterator().next().deepClone().getLeaves().stream()
                .filter(l -> l.getName().toString().equals("noValues")).findFirst().orElseThrow();
        tearDown();
    }

    @AfterEach
    public void tearDown() throws IOException {
        Files.deleteIfExists(dictionary);
        Files.deleteIfExists(dictionary.getParent());
    }

    @Test
    public void testAnswerFormats() {
        List<Object> expected = List.of("a", "b]", "c");
        String json = "{\"p1\": [1], \"p2\": [\"a\", \"b]\", \"c\"], \"p3\": []}";
        assertEquals(expected, parseValues(json, "p2"));
        assertEquals(expected, parseValues("```json\n" + json + "\n```", "p2"));
        assertEquals(expected, parseValues("Here are [3] values: " + json + ". Enjoy!", "p2"));
        assertEquals(expected, parseValues("<think>Maybe {\"p2\": [1, 2]}?</think>" + json, "p2"));
        assertEquals(expected, parseValues("{\"p2\":[\"a\", null, true, {\"x\": 1}, \"b]\", \"c\"]}", "p2"));
        assertEquals("[1]", parseValues(json, "p1").toString());
        assertTrue(parseValues(json, "p3").isEmpty());
        assertTrue(parseValues(json, "p4").isEmpty());
    }

    @Test
    public void testIncompleteAnswers() {
        assertEquals(List.of("a", "b"), parseValues("{\"p1\": [\"a\", \"b\", \"c", "p1"));
        assertEquals("[1, 2.5]", parseValues("{\"p1\": [1, 2.5, 12", "p1").toString());
        assertEquals(List.of("a", "b"), parseValues("{\"p1\": [\"a\", \"b\", \"c\" \"d\"]}", "p1"));
        for (String answer : new String[]{null, "", "I cannot help.", "{\"p1\": []}", "{\"p1\": [", "<think>{\"p1\": [1, 2"}) {
            assertTrue(parseValues(answer, "p1").isEmpty(), answer);
        }
    }

    @Test
    public void testOnlyValidAndDistinctValuesAreStored() throws IOException {
        ((StringParameter) leaf).setMaxLength(3);
        LlmParameterValueProvider provider = provider("\"a\", \"b\", \"a\", \"too long\", \"c\", \"d\", \"e\", \"f\"");
        assertEquals(List.of("a", "b", "c", "d", "e", "f"), List.copyOf(provider.collectValuesFor(leaf)));
        String values = JsonParser.parseString(Files.readString(dictionary)).getAsJsonObject()
                .getAsJsonObject(leaf.getOperation().toString()).get("noValues").toString();
        assertEquals("[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]", values);
    }

    @Test
    public void testParametersOfTheSameOperationAreAskedTogether() {
        List<LeafParameter> parameters = leaf.getOperation().getReferenceLeaves().stream()
                .filter(p -> p instanceof StringParameter || p instanceof NumberParameter).toList();
        assertTrue(parameters.size() > 1);
        LlmParameterValueProvider provider = provider("\"1\", \"2\", \"3\", \"4\", \"5\", \"6\"");
        provider.collectValuesFor(leaf);
        int expectedRequests = (parameters.size() + 5) / 6;
        assertEquals(expectedRequests, prompts.size());

        // The other parameters of the operation already have their values
        for (LeafParameter parameter : parameters) {
            assertEquals(6, provider.collectValuesFor(parameter).size());
            assertEquals(1, prompts.stream().filter(p -> p.contains(": " + parameter.getName() + " (")).count());
        }
        assertEquals(expectedRequests, prompts.size());
    }

    @Test
    public void testParametersWithFewValuesAreAskedTwiceAtMost() {
        LlmParameterValueProvider provider = provider("\"1\", \"2\"");
        assertEquals(List.of("1", "2"), List.copyOf(provider.collectValuesFor(leaf)));
        int requests = prompts.size();
        for (LeafParameter parameter : leaf.getOperation().getReferenceLeaves()) {
            provider.collectValuesFor(parameter);
        }
        assertEquals(requests, prompts.size());
        assertEquals(2, prompts.stream().filter(p -> p.contains(": noValues (")).count());
    }

    @Test
    public void testEnumsAreNotAsked() {
        leaf.addEnumValue("a");
        leaf.addEnumValue("b");
        assertTrue(provider("\"a\", \"b\"").collectValuesFor(leaf).isEmpty());
        assertTrue(prompts.isEmpty());
    }

    @Test
    public void testFailedRequests() {
        LlmParameterValueProvider provider = provider(null);
        for (int i = 0; i < 5; i++) {
            assertTrue(provider.collectValuesFor(leaf).isEmpty());
        }
        assertEquals(2, prompts.stream().filter(p -> p.contains(": noValues (")).count());
        assertFalse(Files.exists(dictionary.getParent()));
    }

    @Test
    public void testPromptAndSchema() {
        ((StringParameter) leaf).setMaxLength(12);
        String prompt = LlmParameterValueProvider.getPrompt(List.of(leaf));
        assertTrue(prompt.startsWith("Operation: " + leaf.getOperation()), prompt);
        assertTrue(prompt.contains("- p1: noValues (string; in query; max length 12"), prompt);
        assertTrue(prompt.endsWith(") The name of the item"), prompt);
        JsonObject p1 = JsonParser.parseString(LlmParameterValueProvider.getSchema(List.of(leaf))).getAsJsonObject()
                .getAsJsonObject("properties").getAsJsonObject("p1");
        assertEquals("{\"type\":\"string\",\"maxLength\":12}", p1.get("items").toString());
        assertEquals(10, p1.get("maxItems").getAsInt());
    }

    /**
     * Creates a provider whose LLM gives the same values for all parameters, or fails if they are null.
     * @return the created provider.
     */
    private LlmParameterValueProvider provider(String values) {
        return new LlmParameterValueProvider() {
            @Override
            protected boolean isLlmEnabled() {
                return true;
            }

            @Override
            protected String askLlm(String prompt, String schema, int maxTokens) {
                prompts.add(prompt);
                if (values == null) {
                    throw new RuntimeException("Connection refused");
                }
                return IntStream.rangeClosed(1, 6).mapToObj(i -> "\"p" + i + "\": [" + values + "]")
                        .collect(Collectors.joining(", ", "{", "}"));
            }
        };
    }
}
