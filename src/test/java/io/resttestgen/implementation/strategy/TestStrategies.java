package io.resttestgen.implementation.strategy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Configuration;
import io.resttestgen.boot.InvalidConfigurationException;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.core.testing.TimeBudget;
import io.resttestgen.implementation.fuzzer.ErrorFuzzer;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.strategy.configuration.DeepReinforcementLearningStrategyConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Executes whole strategies against a local implementation of the bookstore API, and checks the files they write.
 */
public class TestStrategies {

    private static final Set<String> OPERATIONS =
            Set.of("GET /books", "GET /book/{}", "POST /book", "PUT /book", "DELETE /book");

    // The files are written here, and not among those of the API
    @TempDir
    private Path outputDir;
    private String userDir;

    private HttpServer server;
    private final Map<Long, JsonObject> books = new TreeMap<>();
    private final AtomicLong lastId = new AtomicLong();
    private boolean isVulnerable = true;
    private int requestDelay = 0;
    private int delayedRequests = Integer.MAX_VALUE;
    private String timeBudget = "0";
    private boolean compressResults = false;

    // Method, URL and status code of the received requests, and the operations they belong to
    private final List<String> requests = new ArrayList<>();
    private final Map<String, Set<Integer>> statusCodes = new TreeMap<>();

    @BeforeEach
    public void setUp() throws IOException {
        userDir = System.getProperty("user.dir");
        System.setProperty("user.dir", outputDir.toString());
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        resetBooks();
        server.start();
    }

    @AfterEach
    public void tearDown() {
        System.setProperty("user.dir", userDir);
        server.stop(0);
    }

    @Test
    public void testNominalAndErrorStrategy() throws IOException {
        start("NominalAndErrorStrategy");

        // All the operations are tested, with the identifiers returned by the API too
        assertEquals(OPERATIONS, statusCodes.keySet());
        assertTrue(statusCodes.get("GET /book/{}").contains(200));

        List<JsonObject> nominal = checkReports("nominal-fuzzer");
        List<JsonObject> error = checkReports("error-fuzzer");
        assertEquals(20 * OPERATIONS.size(), nominal.size());
        assertFalse(error.isEmpty());
        assertEquals(0, error.size() % 10);

        // The reports contain all and only the requests received by the server
        List<String> reported = Stream.concat(nominal.stream(), error.stream()).map(TestStrategies::getInteraction)
                .map(TestStrategies::describe).sorted().collect(Collectors.toList());
        assertEquals(requests.stream().sorted().collect(Collectors.toList()), reported);

        for (JsonObject report : nominal) {
            int status = getInteraction(report).get("responseStatusCode").getAsJsonObject().get("code").getAsInt();
            assertEquals(status < 300 ? "PASS" : "UNKNOWN", getResult(report, "StatusCodeOracle"), report.toString());
        }
        for (JsonObject report : error) {
            int status = getInteraction(report).get("responseStatusCode").getAsJsonObject().get("code").getAsInt();
            assertEquals(status >= 400 && status < 500 ? "PASS" : "FAIL", getResult(report, "ErrorStatusCodeOracle"), report.toString());
        }

        checkCoverage();
        checkHtmlReport(nominal.size(), error.size());
    }

    /**
     * Wrong names and classes that are not strategies are errors, and not executions without tests.
     */
    @Test
    public void testUnknownStrategy() {
        for (String name : List.of("UnknownStrategy", "configuration.NominalAndErrorStrategyConfiguration")) {
            assertThrows(InvalidConfigurationException.class, () -> start(name), name);
        }
        assertTrue(requests.isEmpty());
    }

    @Test
    public void testNominalStrategies() throws IOException {
        Map<String, String> fuzzers = Map.of("NominalStrategy", "nominal-fuzzer",
                "ExperienceNominalTestingStrategy", "experience-fuzzer");
        for (Map.Entry<String, String> strategy : fuzzers.entrySet()) {
            clear();
            start(strategy.getKey());
            assertEquals(OPERATIONS, statusCodes.keySet(), strategy.getKey());
            assertEquals(50 * OPERATIONS.size(), requests.size(), strategy.getKey());
            assertEquals(requests.size(), checkReports(strategy.getValue()).size(), strategy.getKey());
        }
    }

    @Test
    public void testNominalAndErrorWithExperienceStrategy() throws IOException {
        start("NominalAndErrorWithExperienceStrategy");
        assertEquals(20 * OPERATIONS.size(), checkReports("experience-fuzzer").size());
        assertEquals(requests.size(), 20 * OPERATIONS.size() + checkReports("error-fuzzer").size());
    }

    /**
     * By default, reports and tests are in archives, complete at the end of the strategy.
     */
    @Test
    public void testCompressedResults() throws Exception {
        compressResults = Configuration.defaultConfiguration().isCompressResults();
        start("NominalStrategy");
        for (String name : List.of("json-reports", "rest-assured")) {
            assertFalse(Files.exists(getOutputPath(name)));
            assertEquals(0, new ProcessBuilder("tar", "xzf", name + ".tar.gz").directory(getOutputPath("").toFile()).start().waitFor());
        }
        assertEquals(requests.size(), checkReports("nominal-fuzzer").size());
    }

    /**
     * All the strategies stop soon after the end of the time budget, and write their reports.
     */
    @Test
    @Timeout(60)
    public void testTimeBudget() throws IOException {
        for (String strategyClassName : List.of("NominalAndErrorStrategy", "NominalAndErrorWithExperienceStrategy",
                "NominalStrategy", "ExperienceNominalTestingStrategy", "NominalAndIntensificationStrategy",
                "MassAssignmentSecurityTestingStrategy")) {
            clear();
            requestDelay = 100;
            timeBudget = "1";
            long start = System.nanoTime();
            start(strategyClassName);
            double seconds = (System.nanoTime() - start) / 1e9;
            assertTrue(seconds < 5, strategyClassName + ": " + seconds);

            // A request at most is sent after the end, or a few for mass assignment, that completes the current sequence
            assertFalse(requests.isEmpty());
            assertTrue(requests.size() <= (strategyClassName.startsWith("Mass") ? 20 : 11), strategyClassName + ": " + requests.size());

            if (strategyClassName.startsWith("NominalAndError")) {
                assertTrue(Files.exists(getOutputPath("coverage-reports/stats.json")));
                String fuzzer = strategyClassName.contains("Experience") ? "experience-fuzzer" : "nominal-fuzzer";
                // Only the first operation is tested, that has no parameters to mutate
                assertEquals(requests.size(), checkReports(fuzzer).size());
                if (strategyClassName.equals("NominalAndErrorStrategy")) {
                    checkHtmlReport(requests.size(), 0);
                }
            }
        }
    }

    /**
     * Part of the budget is left to error tests, on more operations.
     */
    @Test
    @Timeout(60)
    public void testTimeForErrorTests() throws IOException {
        requestDelay = 10;
        timeBudget = "2";
        for (String strategyClassName : List.of("NominalAndErrorStrategy", "NominalAndErrorWithExperienceStrategy")) {
            clear();
            start(strategyClassName);
            int nominal = checkReports(strategyClassName.contains("Experience") ? "experience-fuzzer" : "nominal-fuzzer").size();
            List<JsonObject> error = checkReports("error-fuzzer");
            assertEquals(requests.size(), nominal + error.size());
            assertTrue(nominal >= 40 && error.size() >= 20 && requests.size() <= 201, strategyClassName + ": " + nominal + ", " + error.size());
            assertTrue(error.stream().map(TestStrategies::getInteraction).map(TestStrategies::describe)
                    .map(request -> request.split("[?\\s/]")[0]).distinct().count() > 1);
        }
    }

    /**
     * If error tests are faster than expected, nominal tests are resumed.
     */
    @Test
    @Timeout(60)
    public void testResumedNominalTests() throws IOException {
        requestDelay = 50;
        delayedRequests = 50;
        timeBudget = "4";
        for (String strategyClassName : List.of("NominalAndErrorStrategy", "NominalAndErrorWithExperienceStrategy")) {
            clear();
            start(strategyClassName);

            // The first phase lasts 2.4 seconds, that are enough for less than 50 nominal tests
            int nominal = checkReports(strategyClassName.contains("Experience") ? "experience-fuzzer" : "nominal-fuzzer").size();
            assertTrue(nominal >= 60, strategyClassName + ": " + nominal);
            assertEquals(requests.size(), nominal + checkReports("error-fuzzer").size());
        }
    }

    /**
     * The budget can also end during error tests.
     */
    @Test
    @Timeout(60)
    public void testTimeBudgetInErrorTests() throws IOException {
        initEnvironment();
        TestSequence nominal = new NominalFuzzer(Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(operation -> operation.getEndpoint().equals("/book/{bookId}")).findFirst().orElseThrow())
                .generateTestSequences(1).get(0);
        TestRunner.getInstance().run(nominal);
        requestDelay = 100;
        assertEquals(10, new ErrorFuzzer(nominal).generateTestSequences(10).size());
        Environment.getInstance().setTimeBudget(new TimeBudget(1));
        assertTrue(new ErrorFuzzer(nominal).generateTestSequences(1000).size() <= 11);
    }

    /**
     * With a time budget, there is an error test of each operation at a time, and the same number of tests for each
     * one.
     */
    @Test
    public void testErrorTestsInRounds() throws IOException {
        initEnvironment();
        TestSequence nominal = new TestSequence();
        for (Operation operation : Environment.getInstance().getOpenAPI().getOperations()) {
            for (int i = 0; i < (operation.getEndpoint().equals("/book/{bookId}") ? 1 : 3); i++) {
                TestSequence sequence = new NominalFuzzer(operation).generateTestSequences(1).get(0);
                TestRunner.getInstance().run(sequence);
                nominal.append(sequence);
            }
        }
        Map<Operation, Long> withoutBudget = countByOperation(new ErrorFuzzer(nominal).generateTestSequences(10));
        Environment.getInstance().setTimeBudget(new TimeBudget(600));
        List<TestSequence> inRounds = new ErrorFuzzer(nominal).generateTestSequences(10);
        assertEquals(withoutBudget, countByOperation(inRounds));
        assertTrue(withoutBudget.size() > 2);
        assertEquals(withoutBudget.keySet(), countByOperation(inRounds.subList(0, withoutBudget.size())).keySet());
    }

    private static Map<Operation, Long> countByOperation(List<TestSequence> sequences) {
        return sequences.stream().collect(Collectors.groupingBy(s -> s.getFirst().getFuzzedOperation(), Collectors.counting()));
    }

    @Test
    @Timeout(60)
    public void testTimeBudgetWithDeepRest() throws Exception {
        requestDelay = 100;
        timeBudget = "1";
        initEnvironment();
        DeepReinforcementLearningStrategyConfiguration configuration = new DeepReinforcementLearningStrategyConfiguration();
        configuration.setDisableDrl(true);
        DeepRestStrategy strategy = new DeepRestStrategy();
        Field config = DeepRestStrategy.class.getDeclaredField("config");
        config.setAccessible(true);
        config.set(strategy, configuration);
        strategy.start();

        // The request that ends the budget can be followed by a new one only if it is over during its generation
        assertFalse(requests.isEmpty());
        assertTrue(requests.size() <= 11, "Requests: " + requests.size());
        assertTrue(Files.exists(getOutputPath("coverage-reports/stats.json")));
        assertTrue(Files.exists(getOutputPath("html-report/report.html")));
    }

    /**
     * Operations are tested in random order until the budget is over, without the Python component.
     */
    @Test
    @Timeout(60)
    public void testDeepRestStrategyWithoutDrl() throws Exception {
        initEnvironment();
        DeepReinforcementLearningStrategyConfiguration configuration = new DeepReinforcementLearningStrategyConfiguration();
        configuration.setDisableDrl(true);
        configuration.setIntensification(false);

        // Files instead of pipes, to find out if they are used
        List<Path> pipes = List.of(outputDir.resolve("j2p"), outputDir.resolve("p2j"));
        for (Path pipe : pipes) {
            Files.createFile(pipe);
        }
        configuration.setNamedPipesPath(List.of(outputDir.toString()));
        DeepRestStrategy strategy = new DeepRestStrategy();
        Field config = DeepRestStrategy.class.getDeclaredField("config");
        config.setAccessible(true);
        config.set(strategy, configuration);

        // The budget is compared with the identifiers of the sequences, shared with the other tests
        Field nextId = TestSequence.class.getDeclaredField("nextId");
        nextId.setAccessible(true);
        int budget = 50 * OPERATIONS.size() * OPERATIONS.size();
        ((AtomicLong) nextId.get(null)).set(budget - 249);

        strategy.start();
        assertEquals(OPERATIONS, statusCodes.keySet());
        assertEquals(251, requests.size());
        assertEquals(251, checkReports("experience-fuzzer").size());
        Map<String, Long> attempts = requests.stream().collect(Collectors.groupingBy(
                request -> request.split("[?\\s/]")[0] + " " + request.split("[?\\s/]")[2], Collectors.counting()));
        assertTrue(attempts.values().stream().allMatch(count -> count == 50 || count == 51), attempts.toString());
        for (Path pipe : pipes) {
            assertEquals(0, Files.size(pipe));
        }
    }

    @Test
    public void testNominalAndIntensificationStrategy() throws IOException {
        start("NominalAndIntensificationStrategy");
        assertTrue(statusCodes.keySet().containsAll(OPERATIONS));

        // Other methods are tried on the paths of successful requests
        assertTrue(statusCodes.keySet().stream().anyMatch(operation -> !OPERATIONS.contains(operation)));
        assertFalse(checkReports("nominal-fuzzer").isEmpty());
    }

    /**
     * Each execution has its own graph, dictionaries, experience, and coverage.
     */
    @Test
    public void testConsecutiveExecutions() throws IOException {
        for (int i = 0; i < 2; i++) {
            clear();
            start("NominalAndErrorStrategy");
            assertEquals(20 * OPERATIONS.size(), checkReports("nominal-fuzzer").size());
            assertEquals(requests.size(), 20 * OPERATIONS.size() + checkReports("error-fuzzer").size());
            assertEquals(requests.size(), TestRunner.globalTestSequenceForDebug.size());
            checkCoverage();
        }
    }

    /**
     * The update of a book also changes the number of copies sold, that is only declared in the books that are read.
     */
    @Test
    public void testMassAssignment() throws IOException {
        start("MassAssignmentSecurityTestingStrategy");
        assertEquals(Set.of("FAIL"), getMassAssignmentResults());

        clear();
        isVulnerable = false;
        start("MassAssignmentSecurityTestingStrategy");
        assertEquals(Set.of("PASS"), getMassAssignmentResults());
    }

    private Set<String> getMassAssignmentResults() throws IOException {
        Set<String> results = new TreeSet<>();
        try (Stream<Path> files = Files.walk(getOutputPath("json-reports"))) {
            for (Path file : files.filter(Files::isRegularFile).collect(Collectors.toList())) {
                JsonObject report = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (report.getAsJsonObject("testResults").has("MassAssignmentOracle")) {
                    results.add(getResult(report, "MassAssignmentOracle"));
                }
            }
        }
        return results;
    }

    /**
     * Restores the initial state of the API, and deletes the requests and the files of the previous execution.
     */
    private void clear() throws IOException {
        resetBooks();
        requests.clear();
        statusCodes.clear();
        if (Files.exists(getOutputPath(""))) {
            try (Stream<Path> files = Files.walk(getOutputPath(""))) {
                files.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
            }
        }
    }

    private void start(String strategyClassName) throws IOException {
        ApiUnderTest api = ApiUnderTest.loadApiFromFile("bookstore");
        api.setHost("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
        Configuration configuration = Configuration.defaultConfiguration();
        configuration.setTestingSessionName("session");
        configuration.setCompressResults(compressResults);
        configuration.setTimeBudget(timeBudget);
        Starter.start(configuration, api, strategyClassName);
    }

    private void initEnvironment() throws IOException {
        ApiUnderTest api = ApiUnderTest.loadApiFromFile("bookstore");
        api.setHost("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
        Configuration configuration = Configuration.defaultConfiguration();
        configuration.setTestingSessionName("session");
        configuration.setCompressResults(compressResults);
        configuration.setTimeBudget(timeBudget);
        Starter.initEnvironment(configuration, api);
    }

    private Path getOutputPath(String path) {
        return outputDir.resolve("apis/bookstore/results/session").resolve(path);
    }

    /**
     * Each test sequence has a JSON report and a REST Assured test.
     * @return the content of the JSON reports.
     */
    private List<JsonObject> checkReports(String fuzzer) throws IOException {
        List<JsonObject> reports = new ArrayList<>();
        for (Path file : list(getOutputPath("json-reports/" + fuzzer))) {
            reports.add(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
        }
        assertEquals(reports.size(), list(getOutputPath("rest-assured/" + fuzzer)).size());
        return reports;
    }

    private void checkCoverage() throws IOException {
        JsonObject coverage = JsonParser.parseString(Files.readString(getOutputPath("coverage-reports/stats.json"))).getAsJsonObject();
        for (String metric : List.of("PathCoverage", "OperationCoverage", "StatusCodeCoverage", "ParameterCoverage")) {
            JsonObject raw = coverage.getAsJsonObject(metric).getAsJsonObject("raw");
            assertEquals(raw.get("documented"), raw.get("documentedTested"), metric);
        }
    }

    private void checkHtmlReport(int nominal, int error) throws IOException {
        assertTrue(Files.exists(getOutputPath("html-report/report.html")));
        String constants = Files.readString(getOutputPath("html-report/report-resources/js/constants.js"));
        assertFalse(constants.contains("{{"));
        assertTrue(constants.contains("apiName: \"bookstore\""));

        // The lenient parser ignores the last comma of the list
        String sequences = constants.substring(constants.indexOf("testSequences: [") + "testSequences: ".length(),
                constants.indexOf("],\n\n    /**\n     * SVG icons") + 1).replaceAll(",\\s*\\]$", "]");
        JsonArray data = JsonParser.parseString(sequences).getAsJsonArray();
        assertEquals(nominal + error, data.size());
        Map<String, Long> types = new TreeMap<>(Map.of("+", 0L, "-", 0L));
        for (JsonElement element : data) {
            types.merge(element.getAsJsonObject().get("testType").getAsString(), 1L, Long::sum);
        }
        assertEquals(Map.of("+", (long) nominal, "-", (long) error), types);
    }

    private static List<Path> list(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.collect(Collectors.toList());
        }
    }

    private static JsonObject getInteraction(JsonObject report) {
        JsonArray interactions = report.getAsJsonArray("testInteractions");
        assertEquals(1, interactions.size());
        return interactions.get(0).getAsJsonObject();
    }

    private static String describe(JsonObject interaction) {
        URI uri = URI.create(interaction.get("requestURL").getAsString());
        return interaction.get("requestMethod").getAsString() + " " + uri.getRawPath() +
                (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()) + " " +
                interaction.get("responseStatusCode").getAsJsonObject().get("code");
    }

    private static String getResult(JsonObject report, String oracle) {
        return report.getAsJsonObject("testResults").getAsJsonObject(oracle).get("result").getAsString();
    }

    /**
     * Implementation of the bookstore API.
     */
    private synchronized void handle(HttpExchange exchange) throws IOException {
        try {
            Thread.sleep(requests.size() < delayedRequests ? requestDelay : 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        int status = 200;
        String response = "";
        try {
            Map<String, String> query = getQuery(exchange.getRequestURI().getQuery());
            if (method.equals("GET") && path.equals("/books")) {
                response = books.values().toString();
            } else if (method.equals("GET") && path.startsWith("/book/")) {
                JsonObject book = books.get(Long.parseLong(path.substring("/book/".length())));
                status = book == null ? 404 : 200;
                response = book == null ? "" : book.toString();
            } else if (method.equals("POST") && path.equals("/book")) {
                response = create(get(query, "title"), get(query, "author"), Double.parseDouble(get(query, "price"))).toString();
            } else if (method.equals("PUT") && path.equals("/book")) {
                JsonObject book = JsonParser.parseString(body).getAsJsonObject();
                if (!isVulnerable) {
                    book.keySet().retainAll(Set.of("id", "title", "author", "price"));
                }
                status = books.replace(book.get("id").getAsLong(), book) == null ? 404 : 200;
                response = book.toString();
            } else if (method.equals("DELETE") && path.equals("/book")) {
                status = books.remove(Long.parseLong(get(query, "id"))) == null ? 404 : 200;
            } else {
                status = 404;
            }
        } catch (RuntimeException e) {
            status = 400;
        }
        requests.add(method + " " + exchange.getRequestURI() + " " + status);
        statusCodes.computeIfAbsent(method + " " + (path.startsWith("/book/") ? "/book/{}" : path), k -> new TreeSet<>()).add(status);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    /**
     * Without books, some operations can not succeed, and are tested several times.
     */
    private void resetBooks() {
        books.clear();
        lastId.set(0);
        create("A book", "An author", 10);
    }

    private JsonObject create(String title, String author, double price) {
        JsonObject book = new JsonObject();
        book.addProperty("id", lastId.incrementAndGet());
        book.addProperty("title", title);
        book.addProperty("author", author);
        book.addProperty("price", price);
        books.put(lastId.get(), book);
        return book;
    }

    private static Map<String, String> getQuery(String query) {
        Map<String, String> parameters = new TreeMap<>();
        for (String parameter : query == null ? new String[0] : query.split("&")) {
            parameters.put(parameter.split("=", 2)[0], parameter.split("=", 2)[1]);
        }
        return parameters;
    }

    private static String get(Map<String, String> query, String name) {
        if (!query.containsKey(name)) {
            throw new IllegalArgumentException(name);
        }
        return query.get(name);
    }
}
