package io.resttestgen.implementation.parametervalueprovider.single;

import com.google.gson.*;
import com.google.gson.internal.LinkedTreeMap;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.http.client.jdk.JdkHttpClient;
import dev.langchain4j.http.client.jdk.JdkHttpClientBuilder;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatRequestParameters;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.parametervalueprovider.CountableParameterValueProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Type;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class LlmParameterValueProvider extends CountableParameterValueProvider {

    private static final Logger logger = LogManager.getLogger(LlmParameterValueProvider.class);

    private LinkedTreeMap<String, LinkedTreeMap<String, ArrayList<Object>>> llmDictionary;

    // Parameters (operation and name) already asked to the LLM, also without success
    private final Set<String> askedParameters = new HashSet<>();

    private final Gson gson;
    private ChatModel model;

    // The LLM is enabled by the environment variable LLM_URL, the address of any server with an API compatible with OpenAI
    // (e.g., http://localhost:1234/v1 for LM Studio)
    private static final String LLM_URL = getVariable("LLM_URL", "");
    private static final String LLM_API_KEY = getVariable("LLM_API_KEY", "none");
    private static final String LLM_MODEL = getVariable("LLM_MODEL", "default");

    private static final int VALUES_PER_PARAMETER = 10;
    private static final int PARAMETERS_PER_REQUEST = 6;
    private static final int PARALLEL_REQUESTS = 4;
    private static final int MAX_REQUESTS_PER_PARAMETER = 2;

    // With this number of valid values or less, the values of a parameter are asked to the LLM
    private static final int FEW_VALUES = 5;

    // Limits of the answers: without them, some answers never end
    private static final int MAX_STRING_LENGTH = 80;
    private static final int MAX_TOKENS_PER_VALUE = 20;

    private static final String SYSTEM_PROMPT = """
            You generate test values for the parameters of REST APIs. For each parameter of the given operation, write %d different values:
            - the first %d are realistic values that the API would accept: respect type, format, length, range, pattern and what the description says, and make them look like real data of this API; the values in the same position of different parameters must make sense together;
            - the last %d are valid but unusual: boundary values, symbols, non-English text, very short or long (at most 60 characters).
            Write every value in full: no code, no placeholders, no comments. Answer only with minified JSON, an object with one array of values per parameter: {"p1":[...],"p2":[...]}."""
            .formatted(VALUES_PER_PARAMETER, VALUES_PER_PARAMETER * 4 / 5, VALUES_PER_PARAMETER - VALUES_PER_PARAMETER * 4 / 5);

    private final boolean STORE_NEW_VALUES_TO_DICTIONARY_FILE = true;
    private final String DICTIONARY_PATH = Environment.getInstance().getApiUnderTest().getDir() + "/dictionaries/llm.json";

    public LlmParameterValueProvider() {
        gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            Type type = new TypeToken<LinkedTreeMap<String, LinkedTreeMap<String, ArrayList<Object>>>>() {}.getType();
            JsonReader reader = new JsonReader(new FileReader(DICTIONARY_PATH));
            llmDictionary = gson.fromJson(reader, type);
            if (llmDictionary == null) { // Empty file
                llmDictionary = new LinkedTreeMap<>();
            }
        } catch (FileNotFoundException e) {
            llmDictionary = new LinkedTreeMap<>();
            logger.warn("LLM dictionary for this API not found. Using an empty dictionary.");
        } catch (JsonSyntaxException e) {
            llmDictionary = new LinkedTreeMap<>();
            logger.warn("The provided LLM dictionary is not in the expected JSON format. Ignoring it.");
        } catch (ClassCastException e) {
            llmDictionary = new LinkedTreeMap<>();
            logger.warn("The schema of the provided LLM dictionary is not compliant. Dictionary will ignored and possibly overwritten.");
        }
    }

    @Override
    protected Collection<Object> collectValuesFor(LeafParameter leafParameter) {

        // If parameter is not string or number, LLM is not used
        if (!(leafParameter instanceof StringParameter || leafParameter instanceof NumberParameter)) {
            return List.of();
        }

        // Get values from dictionary (user provided or cached)
        List<Object> llmDictionaryValues = getValuesFromLlmDictionary(leafParameter);

        // If the parameter does not have enough values, generate them for its whole operation
        if (llmDictionaryValues.size() <= FEW_VALUES && isLlmEnabled() && !leafParameter.isEnum()
                && !askedParameters.contains(getKey(leafParameter))) {
            List<LeafParameter> parameters = new ArrayList<>(leafParameter.getOperation().getReferenceLeaves());
            parameters.add(leafParameter);
            generateValuesFor(parameters);
            llmDictionaryValues = getValuesFromLlmDictionary(leafParameter);
        }

        return llmDictionaryValues;
    }

    /**
     * Asks the LLM the values of the parameters that do not have enough of them, and stores them in the dictionary. Each
     * request contains more parameters of the same operation. Parameters already asked, enums, and parameters that are not
     * strings or numbers are ignored.
     */
    public void generateValuesFor(Collection<LeafParameter> parameters) {
        if (!isLlmEnabled()) {
            return;
        }

        // Values of enums are already known from the specification: no need to ask the LLM
        List<LeafParameter> missing = parameters.stream()
                .filter(p -> (p instanceof StringParameter || p instanceof NumberParameter) && !p.isEnum())
                .filter(this::hasFewValues)
                .filter(p -> askedParameters.add(getKey(p)))
                .collect(Collectors.toList());

        // Ask again only the parameters that still do not have enough values
        for (int i = 0; i < MAX_REQUESTS_PER_PARAMETER && !missing.isEmpty() && !Environment.getInstance().getTimeBudget().isOver(); i++) {
            askValuesFor(missing);
            missing = missing.stream().filter(this::hasFewValues).collect(Collectors.toList());
        }
    }

    private void askValuesFor(List<LeafParameter> parameters) {

        // Split the parameters of each operation into groups, one for each request
        List<List<LeafParameter>> groups = new ArrayList<>();
        parameters.stream().collect(Collectors.groupingBy(p -> p.getOperation().toString(), LinkedHashMap::new, Collectors.toList()))
                .values().forEach(leaves -> {
                    for (int i = 0; i < leaves.size(); i += PARAMETERS_PER_REQUEST) {
                        groups.add(leaves.subList(i, Math.min(i + PARAMETERS_PER_REQUEST, leaves.size())));
                    }
                });

        // Only requests are sent in parallel: values are checked and stored by this thread
        ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_REQUESTS);
        try {

            // Send all the requests
            List<Future<String>> answers = new ArrayList<>();
            for (List<LeafParameter> group : groups) {
                String prompt = getPrompt(group);
                String schema = getSchema(group);
                int maxTokens = 150 + group.size() * VALUES_PER_PARAMETER * MAX_TOKENS_PER_VALUE;
                answers.add(executor.submit(() -> askLlm(prompt, schema, maxTokens)));
            }

            // Store the values of each answer
            for (int i = 0; i < groups.size() && !Environment.getInstance().getTimeBudget().isOver(); i++) {
                List<LeafParameter> group = groups.get(i);
                logger.info("[{}/{}] Asking LLM for the values of {} parameters of operation {}.", i + 1, groups.size(),
                        group.size(), group.get(0).getOperation());

                // Without an answer, the test goes on with the other sources of values
                try {
                    storeValues(group, answers.get(i).get());
                } catch (ExecutionException e) {
                    logger.warn("The request to the LLM failed: {}", e.getCause().toString());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Stores in the dictionary the values in the answer that are new and compliant with their parameter.
     */
    private void storeValues(List<LeafParameter> group, String answer) {

        boolean stored = false;
        for (int i = 0; i < group.size(); i++) {
            LeafParameter parameter = group.get(i);

            // Get the values already in the dictionary
            Map<String, ArrayList<Object>> operationValues = llmDictionary.getOrDefault(parameter.getOperation().toString(), new LinkedTreeMap<>());
            Set<String> knownValues = operationValues.getOrDefault(parameter.getName().toString(), new ArrayList<>()).stream()
                    .map(String::valueOf).collect(Collectors.toSet());

            // Keep only values that are valid and new
            List<Object> newValues = parseValues(answer, "p" + (i + 1)).stream()
                    .filter(parameter::isValueCompliant)
                    .filter(value -> knownValues.add(value.toString()))
                    .collect(Collectors.toList());

            // Store the values in the in-memory dictionary
            if (newValues.isEmpty()) {
                logger.warn("No new valid values from the LLM for parameter '{}' of operation {}.", parameter.getName(), parameter.getOperation());
            } else {
                llmDictionary.computeIfAbsent(parameter.getOperation().toString(), k -> new LinkedTreeMap<>())
                        .computeIfAbsent(parameter.getName().toString(), k -> new ArrayList<>())
                        .addAll(newValues);
                stored = true;
            }
        }

        // Save in-memory dictionary to file
        if (stored && STORE_NEW_VALUES_TO_DICTIONARY_FILE) {
            try {
                Files.createDirectories(Path.of(DICTIONARY_PATH).getParent());
                Files.writeString(Path.of(DICTIONARY_PATH), gson.toJson(llmDictionary), StandardCharsets.UTF_8);
            } catch (IOException e) {
                logger.warn("Could not write new values to LLM dictionary file.");
            }
        }
    }

    private boolean hasFewValues(LeafParameter parameter) {
        return getValuesFromLlmDictionary(parameter).size() <= FEW_VALUES;
    }

    private static String getKey(LeafParameter parameter) {
        return parameter.getOperation() + " " + parameter.getName();
    }

    /**
     * Describes an operation and some of its parameters, named p1, p2, etc. to recognize them in the answer.
     */
    static String getPrompt(List<LeafParameter> group) {

        // Add operation
        Operation operation = group.get(0).getOperation();
        StringBuilder prompt = new StringBuilder("Operation: ").append(operation).append("\n");

        // Add operation description, if available and longer than 5 chars
        String operationDescription = shorten(operation.getDescription(), 400);
        if (operationDescription.length() > 5) {
            prompt.append("Description: ").append(operationDescription).append("\n");
        }

        // Add parameters
        prompt.append("Parameters:");
        for (int i = 0; i < group.size(); i++) {
            prompt.append("\n- p").append(i + 1).append(": ").append(describe(group.get(i)));
        }
        return prompt.toString();
    }

    private static String describe(LeafParameter parameter) {

        boolean inBody = parameter.getLocation() == ParameterLocation.REQUEST_BODY;
        List<String> features = new ArrayList<>();

        // Add type and format, if available
        features.add(parameter.getType().toString().toLowerCase());
        if (parameter.getFormat() != null && parameter.getFormat() != ParameterTypeFormat.MISSING && parameter.getFormat() != ParameterTypeFormat.UNKNOWN) {
            features.add("format " + parameter.getFormat().toString().toLowerCase());
        }

        // Add location
        features.add(inBody ? "in the body" : "in " + String.valueOf(parameter.getLocation()).toLowerCase());

        // Add constraints
        if (parameter instanceof StringParameter) {
            StringParameter string = (StringParameter) parameter;
            addFeature(features, "min length", string.getMinLength() != null && string.getMinLength() > 0 ? string.getMinLength() : null);
            addFeature(features, "max length", string.getMaxLength());
            addFeature(features, "pattern", string.getPattern());
        } else if (parameter instanceof NumberParameter) {
            NumberParameter number = (NumberParameter) parameter;
            addFeature(features, number.isExclusiveMinimum() ? "greater than" : "minimum", number.getMinimum());
            addFeature(features, number.isExclusiveMaximum() ? "less than" : "maximum", number.getMaximum());
        }

        // Add default value and examples
        addFeature(features, "default", parameter.getDefaultValue());
        if (!parameter.getExamples().isEmpty()) {
            addFeature(features, "examples:", shorten(parameter.getExamples().stream().limit(3).map(String::valueOf)
                    .collect(Collectors.joining(", ")), 200));
        }

        // The path of properties in the body also tells the objects that contain them
        String description = shorten(parameter.getDescription(), 300);
        String name = inBody ? parameter.getJsonPath() : String.valueOf(parameter.getName());
        String details = name + " (" + String.join("; ", features) + ")";
        return description.length() > 5 ? details + " " + description : details;
    }

    private static void addFeature(List<String> features, String name, Object value) {
        if (value != null) {
            features.add(name + " " + value);
        }
    }

    private static String shorten(String text, int maxLength) {
        String shortText = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return shortText.length() > maxLength ? shortText.substring(0, maxLength) : shortText;
    }

    /**
     * JSON schema of the answer.
     */
    static String getSchema(List<LeafParameter> group) {

        Map<String, Object> properties = new LinkedHashMap<>();
        for (int i = 0; i < group.size(); i++) {
            LeafParameter parameter = group.get(i);

            // Set the type of the values
            Map<String, Object> items = new LinkedHashMap<>();
            if (parameter instanceof NumberParameter) {
                items.put("type", parameter.getType() == ParameterType.INTEGER ? "integer" : "number");
            } else {
                Integer maxLength = ((StringParameter) parameter).getMaxLength();
                items.put("type", "string");
                items.put("maxLength", maxLength == null ? MAX_STRING_LENGTH : Math.min(maxLength, MAX_STRING_LENGTH));
            }

            // Each parameter has an array of values
            properties.put("p" + (i + 1), Map.of("type", "array", "items", items,
                    "minItems", VALUES_PER_PARAMETER, "maxItems", VALUES_PER_PARAMETER));
        }

        return new Gson().toJson(Map.of("type", "object", "properties", properties,
                "required", properties.keySet(), "additionalProperties", false));
    }

    protected boolean isLlmEnabled() {
        return !LLM_URL.isEmpty();
    }

    private static String getVariable(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value.strip();
    }

    /**
     * Sends the prompt to the LLM, and returns its answer. Called by more threads.
     */
    protected String askLlm(String prompt, String schema, int maxTokens) {
        return getModel().chat(ChatRequest.builder()
                .messages(SystemMessage.from(SYSTEM_PROMPT), UserMessage.from(prompt))
                .parameters(OpenAiChatRequestParameters.builder()
                        .maxOutputTokens(maxTokens)
                        .reasoningEffort("none")
                        .responseFormat(ResponseFormat.builder().type(ResponseFormatType.JSON)
                                .jsonSchema(JsonSchema.builder().name("values").rootElement(JsonRawSchema.from(schema)).build()).build())
                        .build())
                .build()).aiMessage().text();
    }

    private synchronized ChatModel getModel() {
        if (model == null) {

            // Setting HTTP version to 1.1 for LM Studio compatibility
            HttpClient.Builder httpClientBuilder = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1);
            JdkHttpClientBuilder jdkHttpClientBuilder = JdkHttpClient.builder().httpClientBuilder(httpClientBuilder);

            // No retries in the client: failed requests are sent again by this provider
            model = OpenAiChatModel.builder()
                    .httpClientBuilder(jdkHttpClientBuilder)
                    .timeout(Duration.ofMinutes(4))
                    .maxRetries(0)
                    .strictJsonSchema(true)
                    .baseUrl(LLM_URL)
                    .apiKey(LLM_API_KEY)
                    .modelName(LLM_MODEL)
                    .build();
        }
        return model;
    }

    /**
     * Extracts the values of a parameter from the answer of the LLM, also if surrounded by text or Markdown. If the array
     * is incomplete or malformed, the values before the error are kept.
     */
    static List<Object> parseValues(String answer, String parameter) {
        if (answer == null) {
            return List.of();
        }

        // Remove reasoning (<think>), also if interrupted
        String cleanAnswer = answer.replaceAll("(?s)<think>.*?(</think>|$)", "");

        Matcher matcher = Pattern.compile("\"" + parameter + "\"\\s*:\\s*(?=\\[)").matcher(cleanAnswer);
        return matcher.find() ? parseArray(cleanAnswer.substring(matcher.end())) : List.of();
    }

    private static List<Object> parseArray(String json) {

        List<Object> values = new ArrayList<>();
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setLenient(true);

        try {
            reader.beginArray();
            boolean hasNext = reader.hasNext();
            while (hasNext) {
                JsonElement element = JsonParser.parseReader(reader);

                // This fails if the answer ends here: the element could be incomplete (e.g., 12 of 123)
                hasNext = reader.hasNext();

                // Only strings and numbers are used
                if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                    values.add(element.getAsString());
                } else if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                    values.add(element.getAsNumber());
                }
            }
        } catch (IOException | JsonParseException | IllegalStateException e) {
            logger.debug("Malformed array in the answer of the LLM. Values before the error: {}", values.size());
        }

        return values;
    }

    private List<Object> getValuesFromLlmDictionary(LeafParameter leafParameter) {

        String operation = leafParameter.getOperation().toString();
        String parameterName = leafParameter.getName().toString();

        if (llmDictionary != null) {
            if (llmDictionary.containsKey(operation)) {
                if (llmDictionary.get(operation).containsKey(parameterName)) {
                    List<Object> values = llmDictionary.get(operation).get(parameterName);
                    values = values.stream().filter(leafParameter::isValueCompliant).collect(Collectors.toList());
                    return values;
                }
            }
        }

        return List.of();
    }
}
