package io.resttestgen.core.helper;

import com.google.gson.*;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.rule.Rule;
import io.resttestgen.core.datatype.rule.RuleFactory;
import io.resttestgen.core.openapi.Operation;
import kotlin.Pair;
import okhttp3.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

public class RuleExtractorProxy {

    private static final Logger logger = LogManager.getLogger(RuleExtractorProxy.class);
    private static final OkHttpClient httpClient = new OkHttpClient();
    private static final String DEFAULT_BASE_URL = "http://localhost:4000";
    private static String baseUrl = getBaseUrl(System.getenv("RULE_EXTRACTOR_URL"), null);
    private static final Gson gson = new Gson();
    private static final RuleFactory ruleFactory = new RuleFactory();

    private static final Map<String, String> localCache = new HashMap<>();
    private static int serverCount = 0;
    private static int cacheCount = 0;

    /**
     * @param variable the value of the environment variable RULE_EXTRACTOR_URL, that prevails. Null if it is not set.
     * @param configured the address in the configuration of the strategy, null if it is not set.
     * @return the address of the Rule Extractor, without final slashes.
     */
    static String getBaseUrl(String variable, String configured) {
        String url = variable != null && !variable.isBlank() ? variable : configured;
        return url == null || url.isBlank() ? DEFAULT_BASE_URL : url.trim().replaceAll("/+$", "");
    }

    /**
     * Sets the address of the Rule Extractor, unless it is given by the environment variable RULE_EXTRACTOR_URL.
     * @param url the address in the configuration of the strategy, null for the default one.
     */
    public static void setBaseUrl(String url) {
        baseUrl = getBaseUrl(System.getenv("RULE_EXTRACTOR_URL"), url);
    }

    public static String getBaseUrl() {
        return baseUrl;
    }

    /**
     * Checks if the rule extractor is online.
     * @return true if the Rule Extractor is online and operational, false otherwise.
     */
    public static boolean isOnline() {
        return isOnline(baseUrl);
    }

    static boolean isOnline(String url) {
        // The address may also be invalid (e.g., without http://)
        try (Response response = httpClient.newCall(new Request.Builder().url(url + "/status").build()).execute()) {
            return response.isSuccessful();
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }

    @NotNull
    public static HashSet<Rule> extractRulesFromParameterText(Parameter parameter) {

        HashSet<Rule> rules = new HashSet<>();

        // Continues only if description has at least 3 chars
        if (parameter.getDescription().trim().length() > 3) {

            Map<String, Object> jsonMap = new TreeMap<>();
            jsonMap.put("param_names", getParameterNamesList(parameter.getOperation()));
            jsonMap.put("param_name", parameter.getName().toString());
            jsonMap.put("description", parameter.getDescription());

            String jsonBody = gson.toJson(jsonMap);

            System.out.println(jsonBody);

            String responseBody = localCache.get(jsonBody);

            if (responseBody == null) {
                serverCount++;
                RequestBody body = RequestBody.create(jsonBody, MediaType.parse("application/json"));
                Request request = new Request.Builder().url(baseUrl + "/extract_rules").post(body).build();
                Call call = httpClient.newCall(request);
                try {
                    Response response = call.execute();
                    responseBody = response.body().string();
                    localCache.put(jsonBody, responseBody);
                    System.out.println("[P] --- " + parameter.getDescription() + " ---> " + responseBody);
                } catch (IOException ignored) {
                }
            } else {
                cacheCount++;
            }

            if (responseBody != null) {
                for (Pair<ParameterName, Pair<String, String>> rulePair : normalizeRules(responseBody)) {
                    Rule rule = ruleFactory.createRule(rulePair.getFirst(), rulePair.getSecond());
                    if (rule != null) {
                        rules.add(rule);
                    }
                }
            }
        }

        return rules;
    }

    @NotNull
    public static HashSet<Rule> extractRulesFromOperationText(Operation operation) {

        HashSet<Rule> rules = new HashSet<>();

        // Continues only if operation has request parameters and description has at least 3 chars
        if (!operation.getAllRequestParameters().isEmpty() && operation.getDescription().trim().length() > 3) {

            Map<String, Object> jsonMap = new TreeMap<>();
            jsonMap.put("param_names", getParameterNamesList(operation));
            jsonMap.put("param_name", getResponseParameterNamesList(operation));
            jsonMap.put("description", operation.getDescription());

            String jsonBody = gson.toJson(jsonMap);

            String responseBody = localCache.get(jsonBody);

            if (responseBody == null) {
                serverCount++;
                RequestBody body = RequestBody.create(jsonBody, MediaType.parse("application/json"));
                Request request = new Request.Builder().url(baseUrl + "/extract_rules").post(body).build();
                Call call = httpClient.newCall(request);
                try {
                    Response response = call.execute();
                    responseBody = response.body().string();
                    localCache.put(jsonBody, responseBody);
                    System.out.println("[O] --- " + operation.getDescription() + " ---> " + responseBody);

                } catch (JsonSyntaxException e) {
                    logger.warn("Could not parse JSON body of response.");
                } catch (IOException ignored) {
                }
            } else {
                cacheCount++;
            }

            if (responseBody != null) {
                for (Pair<ParameterName, Pair<String, String>> rulePair : normalizeRules(responseBody)) {
                    Rule rule = ruleFactory.createRule(rulePair.getFirst(), rulePair.getSecond());
                    if (rule != null) {
                        rules.add(rule);
                    }
                }
            }
        }

        return rules;
    }

    @NotNull
    public static HashSet<Rule> extractRulesFromRequestBodyDescription(Operation operation) {

        HashSet<Rule> rules = new HashSet<>();

        // Continues only if request body is defined and description has at least 3 chars
        if (operation.getRequestBody() != null && operation.getRequestBodyDescription().trim().length() > 3) {

            Map<String, Object> jsonMap = new TreeMap<>();
            jsonMap.put("param_names", getParameterNamesList(operation));
            jsonMap.put("param_name", operation.getRequestBody().getName().toString());
            jsonMap.put("description", operation.getRequestBodyDescription());

            String jsonBody = gson.toJson(jsonMap);
            System.out.println(jsonBody);
            String responseBody = localCache.get(jsonBody);

            if (responseBody == null) {
                serverCount++;
                RequestBody body = RequestBody.create(jsonBody, MediaType.parse("application/json"));
                Request request = new Request.Builder().url(baseUrl + "/extract_rules").post(body).build();
                Call call = httpClient.newCall(request);
                try {
                    Response response = call.execute();
                    responseBody = response.body().string();
                    localCache.put(jsonBody, responseBody);
                    System.out.println("[R] --- " + operation.getRequestBodyDescription() + " ---> " + responseBody);
                } catch (IOException ignored) {
                }
            } else {
                cacheCount++;
            }

            if (responseBody != null) {
                for (Pair<ParameterName, Pair<String, String>> rulePair : normalizeRules(responseBody)) {
                    Rule rule = ruleFactory.createRule(rulePair.getFirst(), rulePair.getSecond());
                    if (rule != null) {
                        rules.add(rule);
                    }
                }
            }
        }

        return rules;
    }

    @NotNull
    public static HashSet<Rule> extractRulesFromServerMessage(Operation operation, String serverMessage) {

        HashSet<Rule> rules = new HashSet<>();

        // Continues only if operation has request parameters and description has at least 3 chars
        if (!operation.getAllRequestParameters().isEmpty() && serverMessage.trim().length() > 3) {

            Map<String, Object> jsonMap = new TreeMap<>();
            jsonMap.put("param_names", getParameterNamesList(operation));
            jsonMap.put("param_name", getUsedRequestParameterNamesList(operation));
            jsonMap.put("description", serverMessage);

            String jsonBody = gson.toJson(jsonMap);

            String responseBody = localCache.get(jsonBody);

            if (responseBody == null) {
                serverCount++;
                RequestBody body = RequestBody.create(jsonBody, MediaType.parse("application/json"));
                Request request = new Request.Builder().url(baseUrl + "/extract_rules").post(body).build();
                Call call = httpClient.newCall(request);
                try {
                    Response response = call.execute();
                    responseBody = response.body().string();
                    localCache.put(jsonBody, responseBody);
                    System.out.println("[S] --- " + serverMessage + " ---> " + responseBody);
                } catch (JsonSyntaxException e) {
                    logger.warn("Could not parse JSON body of response.");
                } catch (IOException ignored) {
                }
            } else {
                cacheCount++;
            }

            if (responseBody != null) {
                for (Pair<ParameterName, Pair<String, String>> rulePair : normalizeRules(responseBody)) {
                    Rule rule = ruleFactory.createRule(rulePair.getFirst(), rulePair.getSecond());
                    if (rule != null) {
                        rules.add(rule);
                    }
                }
            }
        }

        return rules;
    }

    private static List<String> getParameterNamesList(Operation operation) {

        /*final Operation finalOperation = operation;
        Optional<Operation> originalOperation = Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.equals(finalOperation)).findFirst();
        if (originalOperation.isPresent()) {
            operation = originalOperation.get();
        }*/

        List<String> parameterNames = operation.getAllRequestParameters().stream()
                .filter(e -> !(e.getParent() instanceof ArrayParameter))
                .map(e -> e.getName().toString())
                .distinct().sorted()
                .collect(Collectors.toList());
        parameterNames.remove("");
        return parameterNames;
    }

    private static String getResponseParameterNamesList(Operation operation) {
        StringJoiner stringJoiner = new StringJoiner(",");
        if (operation.getSuccessfulOutputParameters() != null) {
            List<String> parameterNames = operation.getSuccessfulOutputParameters().getAllParameters().stream()
                    .filter(e -> !(e.getParent() instanceof ArrayParameter) && !e.getName().toString().trim().isEmpty())
                    .map(e -> e.getName().toString())
                    .distinct().sorted()
                    .collect(Collectors.toList());
            parameterNames.forEach(stringJoiner::add);
        }
        return stringJoiner.toString();
    }

    private static String getUsedRequestParameterNamesList(Operation operation) {
        StringJoiner stringJoiner = new StringJoiner(",");
        List<String> parameterNames = operation.getAllRequestParameters().stream()
                .filter(e -> e.getValue() != null && !(e.getParent() instanceof ArrayParameter) && !e.getName().toString().trim().isEmpty())
                .map(e -> e.getName().toString())
                .distinct().sorted()
                .collect(Collectors.toList());
        parameterNames.forEach(stringJoiner::add);
        return stringJoiner.toString();
    }

    private static Collection<Pair<ParameterName, Pair<String, String>>> normalizeRules(String rulesJson) {
        LinkedList<Pair<ParameterName, Pair<String, String>>> rules = new LinkedList<>();
        try {
            JsonObject parsedJson = gson.fromJson(rulesJson, JsonObject.class);
            for (String parameterName : parsedJson.keySet()) {
                JsonObject object = parsedJson.getAsJsonObject(parameterName);
                for (String keyword : object.keySet()) {
                    JsonArray array = object.getAsJsonArray(keyword);
                    for (JsonElement primitive : array) {
                        rules.add(new Pair<>(new ParameterName(parameterName), new Pair<>(keyword, primitive.getAsString())));
                    }
                }
            }
        } catch (JsonSyntaxException e) {
            logger.warn("Could not parse JSON.");
        }
        return rules;
    }

    public static void printStatistics() {
        logger.info("STATISTICS: {}/{} (server/cache)", serverCount, cacheCount);
    }
}
