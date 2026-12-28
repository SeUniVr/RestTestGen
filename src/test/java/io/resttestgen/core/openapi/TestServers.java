package io.resttestgen.core.openapi;

import com.google.gson.Gson;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.helper.RequestManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class TestServers {

    private static final String HOST = "https://example.com:8443";

    @TempDir
    static Path directory;

    @BeforeAll
    public static void setNormalizer() {
        Helper.setNormalizer();
    }

    @Test
    public void testAbsoluteUrls() throws IOException {
        assertEquals("http://localhost:8080/api", parse(HOST, "http://localhost:8080/api"));
        assertEquals("http://localhost:8080/api", parse(null, "http://localhost:8080/api"));
    }

    @Test
    public void testUrlsWithoutProtocol() throws IOException {
        assertEquals("http://localhost:8080/api", parse(null, "//localhost:8080/api"));
        assertEquals("https://localhost:8080/api", parse(HOST, "//localhost:8080/api"));

        // An invalid host is ignored
        assertEquals("http://localhost:8080/api", parse("localhost", "//localhost:8080/api"));
    }

    @Test
    public void testUrlsWithoutHost() throws IOException {
        assertEquals(HOST + "/api/v1", parse(HOST, "/api/v1"));
        assertEquals(HOST + "/api/v1", parse(HOST, "api/v1"));
        assertEquals(HOST + "/", parse(HOST, "/"));

        for (String url : List.of("/api/v1", "api/v1", "/")) {
            InvalidOpenApiException e = assertThrows(InvalidOpenApiException.class, () -> parse(null, url), url);
            assertTrue(e.getMessage().contains("host"));
            assertThrows(InvalidOpenApiException.class, () -> parse("localhost", url), url);
        }

        // Relative URLs that cannot be completed do not prevent the use of the other servers
        assertEquals("http://localhost:8080", parse(null, "/api", "http://localhost:8080"));
    }

    @Test
    public void testInvalidUrls() throws IOException {
        for (String url : List.of("not valid", "http ?", "localhost:8080/api", "{scheme}://localhost")) {
            assertThrows(InvalidOpenApiException.class, () -> parse(HOST, url), url);
        }
    }

    @Test
    public void testMissingServers() throws IOException {
        assertEquals(HOST + "/", parse(HOST));
        assertEquals(HOST + "/", parse(HOST, (String[]) null));
        assertThrows(InvalidOpenApiException.class, () -> parse(null));
        assertThrows(InvalidOpenApiException.class, () -> parse(null, (String[]) null));
    }

    @Test
    public void testServerOfRequests() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("values-in-description"));
        ApiUnderTest api = environment.getApiUnderTest();
        String host = api.getHost();
        List<URL> servers = environment.getOpenAPI().getServers();
        List<URL> originalServers = List.copyOf(servers);
        try {
            api.setHost(HOST);
            servers.clear();
            servers.addAll(load(HOST, "//localhost:8080/api").getServers());
            assertEquals(HOST + "/api", RequestManager.getServer().toString());
        } finally {
            api.setHost(host);
            servers.clear();
            servers.addAll(originalServers);
        }
    }

    private static String parse(String host, String... urls) throws IOException {
        return load(host, urls).getDefaultServer().toString();
    }

    /**
     * Parses a specification with the given servers. The field is missing if they are null.
     */
    private static OpenApi load(String host, String... urls) throws IOException {
        Map<String, Object> specification = new HashMap<>(Map.of("openapi", "3.0.0",
                "info", Map.of("title", "Servers", "version", "1.0"),
                "paths", Map.of("/books", Map.of("get", Map.of("responses", Map.of("200", Map.of("description", "OK")))))));
        if (urls != null) {
            specification.put("servers", List.of(urls).stream().map(url -> Map.of("url", url)).toList());
        }
        Path file = directory.resolve("openapi.json");
        Files.writeString(file, new Gson().toJson(specification));

        ApiUnderTest api = ApiUnderTest.loadTestApiFromFile("recursive-ref");
        api.setSpecificationFileName(Path.of(api.getComputedJsonSpecificationPath()).toAbsolutePath().normalize()
                .getParent().relativize(file.toAbsolutePath()).toString());
        api.setHost(host);
        return OpenApiParser.parse(api);
    }
}
