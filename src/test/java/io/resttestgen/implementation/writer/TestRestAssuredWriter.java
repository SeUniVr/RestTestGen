package io.resttestgen.implementation.writer;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.helper.SampleFiles;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.*;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The exported REST Assured tests compile, and send the same values of the original requests.
 */
public class TestRestAssuredWriter {

    @TempDir
    private Path classes;

    private Path exported;

    @BeforeEach
    public void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("exported-tests"));
    }

    @AfterEach
    public void tearDown() throws IOException {
        if (exported != null) {
            Files.deleteIfExists(exported);
        }
    }

    @Test
    public void testLiterals() {
        assertEquals("5", RestAssuredWriter.toLiteral(5));
        assertEquals("-2147483648", RestAssuredWriter.toLiteral(Integer.MIN_VALUE));
        assertEquals("2147483648L", RestAssuredWriter.toLiteral(2147483648.0));
        assertEquals("-3599927217403808997L", RestAssuredWriter.toLiteral(-3599927217403808997L));
        assertEquals("1.5E30", RestAssuredWriter.toLiteral(1.5E30));
        assertEquals("true", RestAssuredWriter.toLiteral(true));
        assertEquals("null", RestAssuredWriter.toLiteral(null));
        assertEquals("\"a\\\"b\\\\c\\n\\u00e8\"", RestAssuredWriter.toLiteral("a\"b\\c\nè"));
    }

    @Test
    public void testValuesAndNames() throws IOException {
        Operation get = operation("/items/{item-id}");
        parameter(get, "item-id").setValueManually(9999999999L);
        parameter(get, "X-Request-Id").setValueManually("a\"b\\");
        ArrayParameter ids = (ArrayParameter) get.getQueryParameters().stream()
                .filter(p -> p.getName().toString().equals("ids")).findFirst().orElseThrow();
        addElement(ids, "x&y");
        addElement(ids, "z");

        String code = export("items.get-2", get);
        assertTrue(code.contains("Object request0_path_item_id = 9999999999L;"), code);
        assertTrue(code.contains(".pathParam(\"item-id\" , request0_path_item_id);"), code);
        assertTrue(code.contains("Object request0_header_X_Request_Id = \"a\\\"b\\\\\";"), code);
        assertTrue(code.contains(".queryParam(\"ids\" , \"x&y\");"), code);
        assertTrue(code.contains(".queryParam(\"ids\" , \"z\");"), code);

        // Without a value, not sent
        assertFalse(code.contains("\"note\""), code);
    }

    @Test
    public void testReferences() throws IOException {
        Operation post = operation("/items");
        ObjectParameter owner = (ObjectParameter) property(post.getRequestBody(), "owner");
        ((LeafParameter) property(post.getRequestBody(), "name")).setValueManually("a");
        ((LeafParameter) property(owner, "name")).setValueManually("b");
        post.setResponseBody((ObjectParameter) post.getOutputParameters().get("200").deepClone());
        LeafParameter returnedId = (LeafParameter) property(post.getResponseBody(), "item-id");
        returnedId.setValueManually(7);

        // References to a nested property of the request, and to the response
        Operation get = operation("/items/{item-id}");
        parameter(get, "item-id").setValueManually(returnedId);
        parameter(get, "note").setValueManually(property(owner, "name"));

        String code = export("get-item", get);
        assertTrue(code.contains("Object request0_path_item_id = JsonPath.read(response1_response_body , "), code);
        assertTrue(code.contains("Object request0_query_note = request1_request_body_owner_name;"), code);
    }

    @Test
    public void testReferenceToAnotherExecution() throws IOException {
        Operation first = operation("/items");
        ((LeafParameter) property(first.getRequestBody(), "name")).setValueManually("first");
        Operation second = operation("/items");
        ((LeafParameter) property(second.getRequestBody(), "name")).setValueManually("second");

        // Only one execution of each operation is replayed: the value of the other is written as it is
        Operation get = operation("/items/{item-id}");
        parameter(get, "item-id").setValueManually(1);
        parameter(get, "X-Request-Id").setValueManually(property(first.getRequestBody(), "name"));
        parameter(get, "note").setValueManually(property(second.getRequestBody(), "name"));

        String code = export("get-item", get);
        assertTrue(Stream.of("header_X_Request_Id = \"first\"", "query_note = \"second\"").filter(code::contains).count() == 1, code);
        assertTrue(code.contains("= request1_request_body_name;"), code);
    }

    /**
     * With two references for each operation, the paths double at each step.
     */
    @Test
    public void testLongChainOfReferences() {
        Operation last = operation("/items/{item-id}");
        parameter(last, "item-id").setValueManually(1);
        parameter(last, "note").setValueManually("a");
        for (int i = 0; i < 60; i++) {
            Operation next = operation("/items/{item-id}");
            parameter(next, "item-id").setValueManually(parameter(last, "item-id"));
            parameter(next, "note").setValueManually(parameter(last, "note"));
            last = next;
        }
        Operation get = last;
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> export("get-item", get));
    }

    @Test
    public void testBracesInPath() throws IOException {
        Operation get = operation("/items/{item-id}").deepClone();
        StringParameter id = new StringParameter(parameter(get, "item-id"));
        id.setValueManually("{uuid}");
        get.setPathParameters(Set.of(id));
        String code = export("get-item", get);
        assertTrue(code.contains(".urlEncodingEnabled(false)"), code);
        assertTrue(code.contains(".pathParam(\"item-id\" , java.net.URLEncoder.encode(String.valueOf(request0_path_item_id)"), code);
    }

    @Test
    public void testPlainBodies() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("plain-bodies"));
        Operation note = operation("/orders/{orderId}/note");
        ((LeafParameter) note.getRequestBody()).setValueManually("a");
        String code = export("json-body", note);
        assertTrue(code.contains(".contentType(\"application/json\").body(JSONObject.valueToString(request0_request_body)"), code);

        Operation contract = operation("/contracts");
        ((LeafParameter) contract.getRequestBody()).setValueManually("a");
        code = export("text-body", contract);
        assertTrue(code.contains(".contentType(\"application/x-yaml\").body(String.valueOf(request0_request_body)"), code);

        Operation file = operation("/uploads");
        ((LeafParameter) file.getRequestBody()).setValueManually("sample.txt");
        code = export("file-body", file);
        assertTrue(code.contains(".contentType(\"text/plain\").body(java.util.Base64.getDecoder().decode(\"" +
                Base64.getEncoder().encodeToString(SampleFiles.getContent("sample.txt")) + "\"));"), code);
    }

    @Test
    public void testForm() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("non-json-body"));
        Operation search = operation("/search");
        LeafParameter field = (LeafParameter) ((ObjectParameter) search.getRequestBody()).getProperties().stream()
                .filter(p -> p instanceof StringParameter).findFirst().orElseThrow();
        String name = field.getName().toString();
        assertFalse(export("empty-form", search).contains(".formParam("));
        tearDown();

        field.setValueManually("a&b=è");
        String code = export("form", search);
        assertTrue(code.contains(".contentType(\"application/x-www-form-urlencoded; charset=UTF-8\")"), code);
        assertTrue(code.contains(" = \"a&b=\\u00e8\";"), code);
        assertTrue(code.contains(".formParam(\"" + name + "\" , request0_request_body_"), code);
        assertFalse(code.contains(".body("), code);
    }

    @Test
    public void testMultipart() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("multipart"));
        Operation fields = operation("/fields");
        ((LeafParameter) property(fields.getRequestBody(), "title")).setValueManually("a");
        ((LeafParameter) property(fields.getRequestBody(), "note")).setValueManually("b");
        ((LeafParameter) property(fields.getRequestBody(), "attachment")).setValueManually("sample.txt");
        ((LeafParameter) property(property(fields.getRequestBody(), "owner"), "name")).setValueManually("c");
        addElement((ArrayParameter) property(fields.getRequestBody(), "tags"), "d");
        addElement((ArrayParameter) property(fields.getRequestBody(), "tags"), "e");
        String code = export("multipart", fields);
        assertTrue(code.contains(".controlName(\"title\").mimeType(\"text/plain\")"), code);
        assertTrue(code.contains(".controlName(\"note\").mimeType(\"text/markdown\")"), code);
        assertTrue(code.contains(".controlName(\"owner\").mimeType(\"application/json\")"), code);
        assertEquals(3, code.split("controlName\\(\"tags\"\\)", -1).length, code);
        assertTrue(code.contains(".multiPart(\"attachment\" , \"sample.txt\" , java.util.Base64.getDecoder().decode(\"" +
                Base64.getEncoder().encodeToString(SampleFiles.getContent("sample.txt")) + "\") , \"text/plain\");"), code);

        // Without a value
        assertFalse(code.contains("controlName(\"count\")"), code);
        assertFalse(code.contains(".body("), code);
        tearDown();
        code = export("empty-multipart", operation("/crop"));
        assertTrue(code.contains(".contentType(\"multipart/form-data; boundary=empty\")"), code);
    }

    @Test
    public void testServer() throws IOException {
        Operation get = operation("/items/{item-id}");
        parameter(get, "item-id").setValueManually(1);
        assertTrue(export("get-item", get).contains("String baseURL = \"http://localhost:8080/api\";"));
        Files.delete(exported);

        // Host of the API configuration
        Environment.getInstance().getApiUnderTest().setHost("http://127.0.0.1:9090");
        assertTrue(export("get-item", get).contains("String baseURL = \"http://127.0.0.1:9090/api\";"));
    }

    @Test
    public void testAuthentication() throws IOException {
        String header = exportWithAuthentication("{\"name\": \"X-Request-Id\", \"value\": \"to\\\"ken\", \"in\": \"header\", \"duration\": 600}");
        assertTrue(header.contains("RestAssured.given().header(\"X-Request-Id\", \"to\\\"ken\");"), header);
        assertTrue(header.contains("request0.queryParam(\"note\" , "), header);

        // The token replaces the parameter with the same name
        assertFalse(header.contains("request0.header("), header);

        String query = exportWithAuthentication("{\"name\": \"note\", \"value\": \"a&b\", \"in\": \"query\", \"duration\": 600}");
        assertTrue(query.contains("RestAssured.given().queryParam(\"note\", \"a&b\");"), query);
        assertFalse(query.contains("request0.queryParam("), query);
        assertTrue(query.contains("request0.header(\"X-Request-Id\" , "), query);

        // Without a valid token, only the parameters of the request
        String invalid = exportWithAuthentication("error");
        assertTrue(invalid.contains("RestAssured.given();"), invalid);
        assertTrue(invalid.contains("request0.queryParam(\"note\" , ") && invalid.contains("request0.header(\"X-Request-Id\" , "), invalid);
    }

    private String exportWithAuthentication(String output) throws IOException {
        tearDown();
        Path file = Files.writeString(classes.resolve("auth.json"), output);
        ApiUnderTest api = ApiUnderTest.loadTestApiFromFile("exported-tests");
        api.addAuthenticationCommand("default", "cat " + file);
        Starter.initEnvironment(api);
        Operation get = operation("/items/{item-id}");
        parameter(get, "item-id").setValueManually(1);
        parameter(get, "note").setValueManually("a");
        parameter(get, "X-Request-Id").setValueManually("b");
        return export("get-item", get);
    }

    private static Operation operation(String endpoint) {
        return Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getEndpoint().equals(endpoint)).findFirst().orElseThrow().deepClone();
    }

    private static LeafParameter parameter(Operation operation, String name) {
        return operation.getLeaves().stream().filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
    }

    private static Parameter property(Parameter object, String name) {
        return ((ObjectParameter) object).getProperties().stream()
                .filter(p -> p.getName().toString().equals(name)).findFirst().orElseThrow();
    }

    private static void addElement(ArrayParameter array, String value) {
        LeafParameter element = (LeafParameter) array.getReferenceElement().deepClone();
        array.addElement(element);
        element.setValueManually(value);
    }

    /**
     * Exports the operation as a test, and checks that it compiles.
     */
    private String export(String name, Operation operation) throws IOException {
        TestSequence sequence = new TestSequence();
        sequence.append(new TestInteraction(operation));
        sequence.setName(name);
        sequence.setGenerator(new NominalFuzzer(operation));
        Environment.getInstance().getConfiguration().setCompressResults(false);
        RestAssuredWriter writer = new RestAssuredWriter(sequence);
        writer.write();
        try (Stream<Path> files = Files.list(Path.of(writer.getOutputPath()))) {
            exported = files.filter(f -> f.toString().endsWith("_" + sequence.getId() + ".java")).findFirst().orElseThrow();
        }
        String code = Files.readString(exported);
        assertCompiles(exported.getFileName().toString().replace(".java", ""), code);
        return code;
    }

    private void assertCompiles(String className, String code) {
        List<JavaFileObject> sources = new ArrayList<>();
        sources.add(source("NominalFuzzer/" + className, code));

        // Only the used methods of the libraries, that are not dependencies of this project
        sources.add(source("io/restassured/RestAssured", "package io.restassured; public class RestAssured {" +
                "public static io.restassured.specification.RequestSpecification given() { return null; } }"));
        sources.add(source("io/restassured/specification/RequestSpecification", "package io.restassured.specification;" +
                "public interface RequestSpecification { RequestSpecification when(); RequestSpecification urlEncodingEnabled(boolean e); RequestSpecification body(String b); RequestSpecification body(byte[] b); RequestSpecification contentType(String c);" +
                "RequestSpecification formParam(String n, Object... v); RequestSpecification multiPart(io.restassured.specification.MultiPartSpecification p);" +
                "RequestSpecification multiPart(String n, String f, byte[] b, String t);" +
                "RequestSpecification pathParam(String n, Object v); RequestSpecification queryParam(String n, Object... v);" +
                "RequestSpecification header(String n, Object v, Object... o); RequestSpecification contentType(io.restassured.http.ContentType c);" +
                "io.restassured.response.Response get(String p, Object... o); io.restassured.response.Response post(String p, Object... o); io.restassured.response.Response put(String p, Object... o); }"));
        sources.add(source("io/restassured/specification/MultiPartSpecification", "package io.restassured.specification; public interface MultiPartSpecification {}"));
        sources.add(source("io/restassured/builder/MultiPartSpecBuilder", "package io.restassured.builder; public class MultiPartSpecBuilder {" +
                "public MultiPartSpecBuilder(String c) {} public MultiPartSpecBuilder controlName(String n) { return this; } public MultiPartSpecBuilder mimeType(String t) { return this; }" +
                "public MultiPartSpecBuilder charset(String c) { return this; } public io.restassured.specification.MultiPartSpecification build() { return null; } }"));
        sources.add(source("io/restassured/response/Response", "package io.restassured.response;" +
                "public interface Response { int getStatusCode(); Response getBody(); String asString(); }"));
        sources.add(source("io/restassured/http/ContentType", "package io.restassured.http; public enum ContentType { JSON }"));
        sources.add(source("io/restassured/common/mapper/TypeRef", "package io.restassured.common.mapper; public class TypeRef {}"));
        sources.add(source("io/restassured/matcher/RestAssuredMatchers", "package io.restassured.matcher; public class RestAssuredMatchers {}"));
        sources.add(source("org/hamcrest/Matchers", "package org.hamcrest; public class Matchers {}"));
        sources.add(source("org/json/JSONException", "package org.json; public class JSONException extends RuntimeException {}"));
        sources.add(source("org/json/JSONObject", "package org.json; public class JSONObject { public void put(String n, Object v) {} public static String valueToString(Object v) { return null; } }"));
        sources.add(source("org/json/JSONArray", "package org.json; public class JSONArray { public void put(Object v) {} }"));

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        assertTrue(ToolProvider.getSystemJavaCompiler().getTask(null, null, diagnostics, List.of("-d", classes.toString(),
                        "-cp", System.getProperty("java.class.path"), "-proc:none"), null, sources).call(),
                () -> diagnostics.getDiagnostics() + "\n" + code);
    }

    private static JavaFileObject source(String path, String code) {
        return new SimpleJavaFileObject(URI.create("string:///" + path + ".java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return code;
            }
        };
    }
}
