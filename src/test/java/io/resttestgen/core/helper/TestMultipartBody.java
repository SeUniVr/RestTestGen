package io.resttestgen.core.helper;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.core.testing.TestStatus;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.parametervalueprovider.single.RandomParameterValueProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bodies declared as multipart/form-data are sent with a part for each field, and files are chosen among the sample ones,
 * according to the specification.
 */
public class TestMultipartBody {

    private static final Set<String> IMAGES = Set.of("jpg", "png", "gif", "bmp", "webp", "tiff", "svg");

    private HttpServer server;
    private String contentType;
    private byte[] body;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            body = exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        ApiUnderTest api = ApiUnderTest.loadTestApiFromFile("multipart");
        api.setHost("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
        Starter.initEnvironment(api);
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void testParts() {
        Operation operation = getOperation("fields");
        set(operation, Map.of("title", "Caffè & \"tè\"", "count", 5, "price", 7.0, "public", true, "name", "Ann", "age", 3, "note", "# a"));
        addElements(operation, "tags", "a", "b,c");
        addElements(operation, "links", "x");
        send(operation);

        Map<String, List<Part>> parts = getParts();
        assertEquals(Set.of("title", "count", "price", "public", "owner", "tags", "links", "note"), parts.keySet());
        assertText("Caffè & \"tè\"", null, parts.get("title"));
        assertText("5", null, parts.get("count"));
        assertText("7", null, parts.get("price"));
        assertText("true", null, parts.get("public"));
        assertText("# a", "text/markdown", parts.get("note"));
        assertEquals(List.of("a", "b,c"), List.of(parts.get("tags").get(0).text(), parts.get("tags").get(1).text()));
        assertEquals("application/json", parts.get("owner").get(0).mediaType);
        assertEquals(JsonParser.parseString("{\"name\": \"Ann\", \"age\": 3}"), JsonParser.parseString(parts.get("owner").get(0).text()));
        assertEquals("application/json", parts.get("links").get(0).mediaType);
        assertEquals(JsonParser.parseString("{\"url\": \"x\"}"), JsonParser.parseString(parts.get("links").get(0).text()));
    }

    /**
     * All the sample files are received as they are, with their name and media type.
     */
    @Test
    public void testFiles() {
        for (String file : SampleFiles.getAll()) {
            Operation operation = getOperation("fields");
            set(operation, Map.of("attachment", file));
            addElements(operation, "attachments", file, "sample.txt");
            String report = send(operation).getRequestBody();

            Map<String, List<Part>> parts = getParts();
            for (Part part : List.of(parts.get("attachment").get(0), parts.get("attachments").get(0))) {
                assertEquals(file, part.fileName);
                assertEquals(SampleFiles.getMediaType(file), part.mediaType);
                assertArrayEquals(SampleFiles.getContent(file), part.content, file);
                assertTrue(part.content.length > 0);
            }
            assertEquals("sample.txt", parts.get("attachments").get(1).fileName);
            assertTrue(report.contains("filename=\"" + file + "\""), report);
        }

        // Binary files are not written to reports
        Operation operation = getOperation("fields");
        set(operation, Map.of("attachment", "sample.png"));
        String report = send(operation).getRequestBody();
        assertTrue(report.contains("(" + SampleFiles.getContent("sample.png").length + " bytes)"), report);
    }

    @Test
    public void testFilesAreValid() throws IOException {
        for (String image : List.of("jpg", "png", "gif", "bmp", "tiff")) {
            assertNotNull(ImageIO.read(new ByteArrayInputStream(SampleFiles.getContent("sample." + image))), image);
        }
        for (String archive : List.of("zip", "docx", "xlsx", "pptx")) {
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(SampleFiles.getContent("sample." + archive)))) {
                int entries = 0;
                while (zip.getNextEntry() != null) {
                    assertTrue(zip.readAllBytes().length > 0);
                    entries++;
                }
                assertTrue(entries > 1, archive);
            }
        }
        assertTrue(JsonParser.parseString(new String(SampleFiles.getContent("sample.json"), StandardCharsets.UTF_8)).isJsonObject());
        assertTrue(new String(SampleFiles.getContent("sample.pdf"), StandardCharsets.ISO_8859_1).startsWith("%PDF-"));
    }

    /**
     * Values that are not sample files (e.g., random, mutated, or from the specification) are the content of the file.
     */
    @Test
    public void testFilesWithOtherContent() {
        for (String value : List.of("0101", "sample.exe", "../sample.png")) {
            Operation operation = getOperation("fields");
            set(operation, Map.of("attachment", value));
            send(operation);
            Part part = getParts().get("attachment").get(0);
            assertEquals("file", part.fileName);
            assertEquals("application/octet-stream", part.mediaType);
            assertEquals(value, part.text());
        }
    }

    @Test
    public void testFilesDeclaredAsStrings() {
        Operation operation = getOperation("names");
        operation.getLeaves().forEach(l -> l.setValueManually("a"));
        send(operation);
        Map<String, List<Part>> parts = getParts();
        for (String name : List.of("file", "pic_file", "sourceFile")) {
            assertEquals("file", parts.get(name).get(0).fileName, name);
        }
        for (String name : List.of("profile", "filename", "kind_file", "encoded_file", "nested")) {
            assertNull(parts.get(name).get(0).fileName, name);
        }
    }

    @Test
    public void testWithoutFields() {
        assertEquals(TestStatus.EXECUTED, send(getOperation("fields")).getTestStatus());
        assertEquals("multipart/form-data; boundary=empty", contentType);
        assertEquals("--empty--\r\n", new String(body, StandardCharsets.UTF_8));
    }

    /**
     * JSON is used if the operation accepts it.
     */
    @Test
    public void testJsonIsPreferred() {
        Operation operation = getOperation("both");
        operation.getLeaves().forEach(l -> l.setValueManually("sample.png"));
        send(operation);
        assertEquals("application/json; charset=utf-8", contentType);
        assertEquals("{\"file\": \"sample.png\"}", new String(body, StandardCharsets.UTF_8));
        assertFalse(SampleFiles.isFile(getLeaf(operation, "file")));
    }

    @Test
    public void testChoiceOfFiles() {
        assertCandidates(Set.of("png", "jpg"), "declared", "file");
        assertCandidates(IMAGES, "declared", "cover");
        assertCandidates(Set.of("wav", "mp3", "m4a"), "described", "voice");
        assertCandidates(Set.of("xlsx", "json"), "described", "data");
        assertCandidates(IMAGES, "described", "sourceImage");
        assertCandidates(Set.of("pdf", "docx", "xlsx", "pptx", "txt"), "described", "report");
        assertCandidates(Set.of("jpg", "png"), "picture", "pic_file");
        assertCandidates(IMAGES, "crop", "file");
        assertEquals(26, SampleFiles.getCandidates(getLeaf(getOperation("any"), "file")).size());
        assertEquals(26, SampleFiles.getCandidates(getLeaf(getOperation("declared"), "other")).size());
    }

    @Test
    public void testGeneratedValues() {
        LeafParameter file = getLeaf(getOperation("picture"), "pic_file");
        Map<Boolean, Integer> samples = new HashMap<>(Map.of(true, 0, false, 0));
        for (int i = 0; i < 2000; i++) {
            String value = (String) new RandomParameterValueProvider().provideValueFor(file).getSecond();
            assertTrue(Set.of("sample.jpg", "sample.png").contains(value) || value.matches("[01]+"), value);
            samples.merge(SampleFiles.isSample(value), 1, Integer::sum);
        }
        assertEquals(0.9, samples.get(true) / 2000., 0.05);

        // Other strings are not files
        LeafParameter user = getLeaf(getOperation("picture"), "user");
        for (int i = 0; i < 200; i++) {
            assertFalse(SampleFiles.isSample((String) new RandomParameterValueProvider().provideValueFor(user).getSecond()));
        }
    }

    @Test
    public void testNominalFuzzer() {
        for (Operation operation : Environment.getInstance().getOpenAPI().getOperations()) {
            for (TestSequence sequence : new NominalFuzzer(operation).generateTestSequences(20)) {
                TestRunner.getInstance().run(sequence);
                assertTrue(sequence.isExecuted(), operation.toString());
                if (!operation.getOperationId().equals("both") && !contentType.endsWith("boundary=empty")) {
                    assertFalse(getParts().isEmpty());
                }
            }
        }
    }

    private static Operation getOperation(String id) {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals(id)).findFirst().orElseThrow().deepClone();
    }

    private static LeafParameter getLeaf(Operation operation, String name) {
        return operation.getLeaves().stream().filter(l -> l.getName().toString().equals(name)).findFirst().orElseThrow();
    }

    private static void set(Operation operation, Map<String, Object> values) {
        values.forEach((name, value) -> getLeaf(operation, name).setValueManually(value));
    }

    private static void addElements(Operation operation, String name, String... values) {
        ArrayParameter array = (ArrayParameter) ((ObjectParameter) operation.getRequestBody()).getProperties().stream()
                .filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
        for (String value : values) {
            array.addReferenceElements(1);
            var element = array.getElements().get(array.getElements().size() - 1);
            ((LeafParameter) (element instanceof ObjectParameter ? ((ObjectParameter) element).getProperties().get(0) : element))
                    .setValueManually(value);
        }
    }

    private static TestInteraction send(Operation operation) {
        TestSequence sequence = new TestSequence();
        sequence.append(new TestInteraction(operation));
        TestRunner.getInstance().run(sequence);
        return sequence.getFirst();
    }

    private static void assertCandidates(Set<String> expected, String operationId, String name) {
        assertEquals(new TreeSet<>(expected), SampleFiles.getCandidates(getLeaf(getOperation(operationId), name)));
    }

    private static void assertText(String text, String mediaType, List<Part> parts) {
        assertEquals(1, parts.size());
        assertEquals(text, parts.get(0).text());
        assertEquals(mediaType, parts.get(0).mediaType);
        assertNull(parts.get(0).fileName);
    }

    /**
     * Reads the received body, as a server would do. ISO 8859-1 keeps all the bytes.
     */
    private Map<String, List<Part>> getParts() {
        assertTrue(contentType.startsWith("multipart/form-data; boundary="), contentType);
        String delimiter = "\r\n--" + contentType.split("boundary=")[1];
        String[] sections = ("\r\n" + new String(body, StandardCharsets.ISO_8859_1)).split(Pattern.quote(delimiter), -1);
        assertEquals("", sections[0]);
        assertEquals("--\r\n", sections[sections.length - 1]);
        Map<String, List<Part>> parts = new HashMap<>();
        for (String section : Arrays.copyOfRange(sections, 1, sections.length - 1)) {
            Part part = new Part();
            int end = section.indexOf("\r\n\r\n");
            part.content = section.substring(end + 4).getBytes(StandardCharsets.ISO_8859_1);
            String name = null;
            for (String header : section.substring(2, end).split("\r\n")) {
                if (header.startsWith("Content-Type: ")) {
                    part.mediaType = header.substring(14);
                } else if (header.startsWith("Content-Disposition: form-data; ")) {
                    name = header.split("; name=\"")[1].split("\"")[0];
                    part.fileName = header.contains("filename=\"") ? header.split("filename=\"")[1].split("\"")[0] : null;
                }
            }
            parts.computeIfAbsent(name, n -> new ArrayList<>()).add(part);
        }
        return parts;
    }

    private static class Part {
        private String fileName;
        private String mediaType;
        private byte[] content;

        private String text() {
            return new String(content, StandardCharsets.UTF_8);
        }
    }
}
