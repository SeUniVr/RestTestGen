package io.resttestgen.core.helper;

import com.sun.net.httpserver.HttpServer;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.*;
import io.resttestgen.core.dictionary.Dictionary;
import io.resttestgen.core.dictionary.DictionaryEntry;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.mutator.parameter.MissingRequiredParameterMutator;
import io.resttestgen.implementation.mutator.parameter.WrongTypeParameterMutator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Request bodies that are a string, a number, a boolean, or a file are generated, and sent as declared in the
 * specification.
 */
public class TestPlainBody {

    private HttpServer server;

    // Last request received by the server
    private String contentType;
    private byte[] content;
    private String body;

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            content = exchange.getRequestBody().readAllBytes();
            body = new String(content, StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();

        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("plain-bodies"));
        environment.getOpenAPI().getServers().clear();
        environment.getOpenAPI().addServer(new URL("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort()));
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    @Test
    public void testJson() {
        assertSent("/orders/{orderId}/note", "say \"hi\"", "application/json; charset=utf-8", "\"say \\\"hi\\\"\"");
        assertSent("/transfers", 5.0, "application/json; charset=utf-8", "5");
        assertSent("/settings/active", true, "application/merge-patch+json; charset=utf-8", "true");
        assertSent("/migrations", "a", "application/json; charset=utf-8", "\"a\"");
    }

    @Test
    public void testText() {
        assertSent("/roles", "say \"h\u00e8\"", "text/plain; charset=utf-8", "say \"h\u00e8\"");
        assertSent("/forms", "a=1&b=2", "application/x-www-form-urlencoded; charset=utf-8", "a=1&b=2");
        assertSent("/contracts", "a: 1\nb: 2", "application/x-yaml; charset=utf-8", "a: 1\nb: 2");
    }

    @Test
    public void testFiles() {
        assertEquals("(306 bytes)", assertSentFile("/imports", "sample.zip", "application/zip").getRequestBody());
        assertSentFile("/uploads", "sample.png", "image/png");
        assertSentFile("/uploads", "101", "application/octet-stream");
        assertSentFile("/manuals", "sample.pdf", "application/octet-stream");
        assertSentFile("/builds", "101", "application/x-tar");

        assertSentFile("/covers", "sample.jpg", "image/jpeg");
        assertArrayEquals(SampleFiles.getContent("sample.jpg"), Base64.getDecoder().decode(body));
    }

    @Test
    public void testChosenFiles() {
        assertEquals(Set.of("zip"), SampleFiles.getCandidates(operation("/imports").getRequestBody()));
        assertEquals(Set.of("jpg"), SampleFiles.getCandidates(operation("/covers").getRequestBody()));
        assertEquals(Set.of("pdf"), SampleFiles.getCandidates(operation("/manuals").getRequestBody()));
        assertEquals(Set.of("jpg", "png", "gif", "bmp", "webp", "tiff", "svg"), SampleFiles.getCandidates(operation("/icons").getRequestBody()));
        assertEquals(SampleFiles.getAll().size(), SampleFiles.getCandidates(operation("/assets").getRequestBody()).size());

        // Random content if there are no files of that type
        assertTrue(SampleFiles.getCandidates(operation("/builds").getRequestBody()).isEmpty());
        for (int i = 0; i < 50; i++) {
            run(generate("/builds"));
            assertTrue(body.matches("[01]+"), body);
        }
        assertNull(operation("/avatars").getRequestBody());

        // Any content is valid without a specific type
        Set<String> values = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            Operation upload = generate("/uploads");
            values.add(upload.getRequestBody().getValue().toString());
            assertFalse(new WrongTypeParameterMutator().isParameterMutable(upload.getRequestBody()));
        }
        assertTrue(values.stream().filter(SampleFiles::isSample).count() > 10, values.toString());
        assertTrue(new WrongTypeParameterMutator().isParameterMutable(generate("/imports").getRequestBody()));
    }

    @Test
    public void testGeneratedValues() {
        Set<String> statuses = new HashSet<>();
        Set<String> roles = new HashSet<>();
        boolean isNoteMissing = false;
        for (int i = 0; i < 100; i++) {
            run(generate("/orders/{orderId}/status"));
            statuses.add(body);
            run(generate("/roles"));
            roles.add(body);
            run(generate("/orders/{orderId}/note"));
            isNoteMissing |= body.isEmpty();
        }

        // Required bodies are always sent, optional ones are not
        assertTrue(statuses.containsAll(Set.of("\"SHIPPED\"", "\"DELIVERED\"")), statuses.toString());
        assertTrue(roles.contains("admin") && !roles.contains(""), roles.toString());
        assertTrue(isNoteMissing);
    }

    @Test
    public void testMutators() {
        Operation status = generate("/orders/{orderId}/status");
        new WrongTypeParameterMutator().mutate(status.getRequestBody());
        assertFalse(status.getRequestBody() instanceof StringParameter);
        run(status);
        assertFalse(body.isEmpty() || body.startsWith("\""), body);

        // Any value is a valid text
        assertFalse(new WrongTypeParameterMutator().isParameterMutable(generate("/roles").getRequestBody()));

        Operation role = generate("/roles");
        new MissingRequiredParameterMutator().mutate(role.getRequestBody());
        run(role);
        assertEquals("", body);
    }

    @Test
    public void testRemove() {
        Operation role = generate("/roles");
        role.getRequestBody().remove();
        assertNull(role.getRequestBody());
    }

    /**
     * Bodies have no name, so they must not be mixed with each other, or with the elements of arrays.
     */
    @Test
    public void testNames() {
        LeafParameter role = (LeafParameter) operation("/roles").getRequestBody();
        LeafParameter contract = (LeafParameter) operation("/contracts").getRequestBody();
        assertNotEquals(role.getNormalizedName(), contract.getNormalizedName());
        assertTrue(Environment.getInstance().getOperationDependencyGraph().getGraph().edgeSet().isEmpty());

        role = (LeafParameter) generate("/roles").getRequestBody();
        Dictionary dictionary = new Dictionary();
        dictionary.addEntry(new DictionaryEntry(role));
        assertEquals(1, dictionary.getEntriesByNormalizedParameterName(role.getNormalizedName(), role.getType()).size());
        assertTrue(dictionary.getEntriesByParameterName(contract.getName(), contract.getType()).isEmpty());
    }

    private void assertSent(String endpoint, Object value, String contentType, String body) {
        Operation operation = operation(endpoint).deepClone();
        operation.getPathParameters().forEach(p -> ((LeafParameter) p).setValueManually("a"));
        ((LeafParameter) operation.getRequestBody()).setValueManually(value);
        TestInteraction interaction = run(operation);
        assertEquals(contentType, this.contentType);
        assertEquals(body, this.body);
        assertEquals(body, interaction.getRequestBody());
    }

    private TestInteraction assertSentFile(String endpoint, String value, String contentType) {
        Operation operation = operation(endpoint).deepClone();
        ((LeafParameter) operation.getRequestBody()).setValueManually(value);
        TestInteraction interaction = run(operation);
        assertEquals(contentType, this.contentType);
        if (operation.getRequestBody().getFormat() == ParameterTypeFormat.BINARY) {
            assertArrayEquals(SampleFiles.isSample(value) ? SampleFiles.getContent(value) : value.getBytes(), content);
        }
        return interaction;
    }

    private static Operation generate(String endpoint) {
        return new NominalFuzzer(operation(endpoint)).generateTestSequences(1).get(0).getFirst().getFuzzedOperation();
    }

    private static Operation operation(String endpoint) {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getEndpoint().equals(endpoint)).findFirst().orElseThrow();
    }

    private static TestInteraction run(Operation operation) {
        TestSequence sequence = new TestSequence();
        sequence.append(new TestInteraction(operation));
        TestRunner.getInstance().run(sequence);
        return sequence.getFirst();
    }
}
