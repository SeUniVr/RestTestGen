package io.resttestgen.implementation.writer;

import io.resttestgen.boot.AuthenticationInfo;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.*;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.leaves.BooleanParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.helper.MultipartRequestBody;
import io.resttestgen.core.helper.ObjectHelper;
import io.resttestgen.core.helper.RequestManager;
import io.resttestgen.core.helper.SampleFiles;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.core.testing.Writer;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RestAssuredWriter extends Writer {

    private static final Set<ParameterLocation> REQUEST_LOCATIONS = EnumSet.of(ParameterLocation.PATH, ParameterLocation.QUERY,
            ParameterLocation.HEADER, ParameterLocation.COOKIE, ParameterLocation.REQUEST_BODY);
    private static final AtomicInteger nextSequenceId = new AtomicInteger(1);
    private final int sequenceId = nextSequenceId.getAndIncrement();
    private final List<Operation> allOperation = new LinkedList<>();
    private int numberOfInteraction;

    // Names of the variables declared in the current method
    private final Map<String, String> variables = new HashMap<>();
    private final Environment environment = Environment.getInstance();

    public RestAssuredWriter(TestSequence testSequence) {
        super(testSequence);
        this.numberOfInteraction=0;
    }


    @Override
    public String getOutputFormatName() {
        return "rest-assured";
    }

    @Override
    public void write() throws IOException {
        String fileName = generateClassName() + ".java";
        writeFile(fileName, generateImport() + generateClass() + generateMainTestMethod() + "}\n");
    }

    private String generateImport(){
        String imports = "package " + testSequence.getGenerator()+ ";\n\n";

        //utils imports
        imports +="import static io.restassured.RestAssured.*;\n"+
                "import com.jayway.jsonpath.JsonPath;\n"+
                "import io.restassured.RestAssured;\n"+
                "import io.restassured.specification.RequestSpecification;\n"+
                "import static io.restassured.matcher.RestAssuredMatchers.*;\n"+
                "import static org.hamcrest.Matchers.*;\n"+
                "import io.restassured.http.ContentType;\n"+
                "import io.restassured.response.Response;\n"+
                "import io.restassured.common.mapper.TypeRef;\n"+
                "import java.util.List;\n"+
                "import java.util.Map;\n"+
                "import java.util.HashMap;\n"+
                "import org.json.*;\n"+
                "import org.junit.jupiter.api.*;\n"+
                "//import org.junit.runners.*;\n\n";
        return imports;
    }

    /**
     * Generates a valid name for the Java class, that is also the name of the file.
     * @return the name of the class.
     */
    private String generateClassName() {
        String name = toIdentifier(getSuggestedFileName(""));
        return Character.isDigit(name.charAt(0)) ? "_" + name : name;
    }

    private static String toIdentifier(String name) {
        return name.replaceAll("[^a-zA-Z0-9_]", "_");
    }

    private String generateClass(){
        String s = "//@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)\n";
        s += "@Order("+sequenceId+")\n";
        s += "public class " + generateClassName() + " {\n\n";
        return s;
    }

    private String generateMainTestMethod(){
        StringBuilder content = new StringBuilder();

        // Same server of the executed requests. Endpoints already start with a slash
        content.append("\tString baseURL = ").append(toLiteral(RequestManager.getServer().toString().replaceFirst("/$", ""))).append(";\n\n");


        // TODO: only on the last testInteraction or on all testInteractions ?

        // Generate methods for all TestInteractions in the sequence
        for (TestInteraction testInteraction : testSequence) {
            content.append(generateTestMethod(testInteraction));
            this.numberOfInteraction++;
        }

        // Write main class Test
        content.append("\n");
        content.append("\t@Test\n");
        content.append("\tpublic void test_").append(toIdentifier(testSequence.getName())).append("() throws JSONException {\n");


        for( int i = 0; i < numberOfInteraction; i++){
            content.append("\t\ttest").append(i).append("();\n");
        }

        content.append("\t}\n");
        return content.toString();
    }

    // One method for each testInteraction
    private String generateTestMethod(TestInteraction testInteraction){

        StringBuilder content = new StringBuilder();

        // Take operation
        Operation operation = testInteraction.getFuzzedOperation();
        // initialization of operations: take the first operation and generate recursively the operation for build the request
        allOperation.clear();
        variables.clear();
        operationsInitialization(operation);

        // Test
        content.append("\tprivate void test").append(this.numberOfInteraction).append("() throws JSONException {\n");
        // Write method for get parameters

        writeOperation(content);
        content.append("\t\t//OPERATION 0\n");
        parametersInitialization(operation,content,0);
        if(Objects.equals(testSequence.getGenerator(), "ErrorFuzzer")){
            content.append("\t\tAssertions.assertFalse(response0.getStatusCode() <= 299, \"Status code 2XX: The API accepted a malformed input as valid.\");\n");
        }
        content.append("\t\tAssertions.assertFalse(response0.getStatusCode() >= 500, \"Status code 5XX: The API encountered an internal server error while processing the request.\");\n");
        //content.append("result0.getStatusCode().assertThat().statusCode(").append(operation.getOutputParameters().get("code")).append(");");
        content.append("\t}\n");
        return content.toString();
    }


    private void structuredParameterInitialization(StringBuilder content, Parameter parameter, int numOperation){
        String parentName = declareVariable(parameter, numOperation);
        if(parameter instanceof ArrayParameter){
            content.append("\t\tJSONArray ");
            content.append(parentName).append(" = new JSONArray();\n");
            List<Parameter> childrenParameters = ((ArrayParameter) parameter).getElements();
            for(Parameter childParameter : childrenParameters) {
                if (childParameter.getParent() == parameter) {
                    if (childParameter instanceof StructuredParameter) {
                        structuredParameterInitialization(content, childParameter, numOperation);
                    }
                    if (childParameter instanceof LeafParameter) {
                        parameterLeafInitialization(content, childParameter, numOperation);
                    }
                    content.append("\t\t").append(parentName).append(".put(").append(getVariable(childParameter, numOperation)).append(");\n");
                }
            }
        }
        if(parameter instanceof ObjectParameter){
            content.append("\t\tJSONObject ");
            content.append(parentName).append(" = new JSONObject();\n");
            List<Parameter> childrenParameters =((ObjectParameter) parameter).getProperties();
            for(Parameter childParameter : childrenParameters){
                    if(childParameter instanceof StructuredParameter){
                        structuredParameterInitialization(content, childParameter, numOperation);
                    }
                    if(childParameter instanceof LeafParameter){
                        parameterLeafInitialization(content,childParameter, numOperation);
                    }
                    content.append("\t\t").append(parentName).append(".put(").append(toLiteral(childParameter.getName().toString())).append(" , ").append(getVariable(childParameter, numOperation)).append(");\n");
            }
        }
    }

    private void parameterLeafInitialization(StringBuilder content, Parameter parameter, int numOperation){

        String value = null;
        if (parameter.getValue() instanceof LeafParameter && !parameter.getTags().contains("mutated")) {
            value = getReference((LeafParameter) parameter.getValue());
        }

        // Without a reference to a previous operation, use the concrete value
        if (value == null) {
            value = toLiteral((LeafParameter) parameter);
        }
        content.append("\t\tObject ").append(declareVariable(parameter, numOperation)).append(" = ").append(value).append(";\n");
    }

    /**
     * Generates the code that reads the value of a parameter of a previous operation.
     * @return the generated code, null if the value is not available.
     */
    private String getReference(LeafParameter parameter) {
        int numOperation = allOperation.indexOf(parameter.getOperation()) + 1;
        if (REQUEST_LOCATIONS.contains(parameter.getLocation())) {
            if (numOperation > 0 && allOperation.get(numOperation - 1) == parameter.getOperation()) {
                return getVariable(parameter, numOperation);
            }

            // The value comes from another execution: look for its origin
            return parameter.getValue() instanceof LeafParameter ? getReference((LeafParameter) parameter.getValue()) : null;
        }
        String responseBody = variables.get(getResponseBodyKey(numOperation));
        return responseBody == null ? null : "JsonPath.read(" + responseBody + " , " + toLiteral(parameter.getJsonPath()) + ")";
    }

    /**
     * Converts the value of a parameter to a Java literal of its type, as numbers, booleans and strings can be stored
     * with another type.
     * @return the Java literal.
     */
    private static String toLiteral(LeafParameter parameter) {
        Object value = parameter.getConcreteValue();
        if (parameter instanceof StringParameter && value != null) {
            value = ObjectHelper.toStringWithoutDecimals(value);
        } else if (parameter instanceof NumberParameter && value instanceof String && ((String) value).matches("-?\\d+(\\.\\d+)?")) {
            value = new BigDecimal((String) value);
        } else if (parameter instanceof BooleanParameter && value instanceof String && ((String) value).matches("true|false")) {
            value = Boolean.valueOf((String) value);
        }
        return toLiteral(value);
    }

    /**
     * Converts a value to a Java literal.
     * @return the Java literal.
     */
    static String toLiteral(Object value) {

        if (value == null || value instanceof Boolean) {
            return String.valueOf(value);
        }

        // Numbers have the smallest type that contains them
        if (value instanceof Number) {
            String number = ObjectHelper.toStringWithoutDecimals(value);
            if (number.matches("-?\\d+")) {
                BigInteger integer = new BigInteger(number);
                if (integer.bitLength() < Integer.SIZE) {
                    return number;
                } else if (integer.bitLength() < Long.SIZE) {
                    return number + "L";
                }
            } else if (!(value instanceof BigDecimal) && Double.isFinite(((Number) value).doubleValue())) {
                return number;
            }
            return "new java.math.BigDecimal(\"" + number + "\")";
        }

        // Escape the characters of strings
        StringBuilder literal = new StringBuilder("\"");
        for (char c : value.toString().toCharArray()) {
            switch (c) {
                case '"': literal.append("\\\""); break;
                case '\\': literal.append("\\\\"); break;
                case '\n': literal.append("\\n"); break;
                case '\r': literal.append("\\r"); break;
                default: literal.append(c >= ' ' && c <= '~' ? c : String.format("\\u%04x", (int) c));
            }
        }
        return literal.append("\"").toString();
    }

    private void parametersInitialization(Operation operation, StringBuilder content, int numOperation){
        operation = new RequestManager(operation).getOperationToSend();
        Set<Parameter> parameters = (Set<Parameter>) operation.getAllRequestParameters();

        if (!parameters.isEmpty()) {
            content.append("\t\t//Parameter initialization\n");
        }
        for(Parameter parameter : parameters){
            if(parameter.getParent()==null){
                if(parameter instanceof StructuredParameter){
                    structuredParameterInitialization(content,parameter,numOperation);
                }
                if(parameter instanceof LeafParameter){
                    parameterLeafInitialization(content,parameter,numOperation);
                }
            }
        }

        // Write the Rest Assured operation for Response
        buildRequest(content,operation,numOperation);

    }


    private void buildRequest(StringBuilder content,Operation operation,int numOperation ){
        content.append("\t\t//Build request\n ");
        content.append("\t\tRequestSpecification ").append(buildVariableName("request",numOperation,null,null)).append(" = RestAssured.given()");

        // REST Assured replaces braces also in values: if present, encode the URL in the test
        List<String> missingPathParameters = getMissingPathParameters(operation);
        boolean encodeUrl = !missingPathParameters.isEmpty() ||
                operation.getPathParameters().stream().anyMatch(p -> p.getValueAsFormattedString().contains("{"));
        if (encodeUrl) {
            content.append(".urlEncodingEnabled(false)");
        }

        // Add authentication
        AuthenticationInfo authInfo = environment.getApiUnderTest().getDefaultAuthenticationInfo();
        if (authInfo != null && authInfo.authenticateIfNot()) {
            if (authInfo.getIn() == ParameterLocation.HEADER || authInfo.getIn() == ParameterLocation.QUERY) {
                boolean isHeader = authInfo.getIn() == ParameterLocation.HEADER;
                String value = toLiteral(authInfo.getValue());
                if (encodeUrl && !isHeader) {
                    value = encodeInTest(value);
                }
                content.append(isHeader ? ".header(" : ".queryParam(")
                        .append(toLiteral(authInfo.getParameterName().toString())).append(", ").append(value).append(")");
            }
        }
        content.append(";\n");

        // Add parameters
        for (Parameter parameter : operation.getAllRequestParametersNotInBody()) {

            // The authentication replaces the parameter with the same name
            if (parameter.getParent() == null && !(authInfo != null && authInfo.isAuthenticated() &&
                    authInfo.getIn() == parameter.getLocation() && authInfo.getParameterName().equals(parameter.getName()))) {
                addParameter(content, parameter, numOperation, encodeUrl);
            }
        }

        // As in the original request, path parameters missing in the specification are not replaced
        for (String name : missingPathParameters) {
            content.append("\t\t").append(buildVariableName("request",numOperation,null,null)).append(".pathParam(")
                    .append(toLiteral(name)).append(" , ").append(encodeInTest(toLiteral("{" + name + "}"))).append(");\n");
        }

        // Add body
        if (operation.getRequestBody() instanceof ObjectParameter && RequestManager.isForm(operation)) {
            addForm(content, (ObjectParameter) operation.getRequestBody(), numOperation);
        } else if (operation.getRequestBody() instanceof ObjectParameter && MultipartRequestBody.isMultipart(operation)) {
            addMultipart(content, operation, numOperation);
        } else if (operation.getRequestBody() instanceof StructuredParameter) {
            // JSON variants (e.g., application/merge-patch+json) are sent with their own media type
            String contentType = operation.getRequestContentType().endsWith("+json") ?
                    toLiteral(operation.getRequestContentType()) : "ContentType.JSON";
            content.append("\t\t").append(buildVariableName("request",numOperation,null,null)).append(".contentType(").append(contentType).append(").body(").append(getVariable(operation.getRequestBody(), numOperation)).append(".toString());\n");
        }

        if (SampleFiles.isFile(operation.getRequestBody())) {
            // The content is in the test, since the sample files are not available outside RestTestGen
            content.append("\t\t").append(buildVariableName("request", numOperation, null, null)).append(".contentType(")
                    .append(toLiteral(SampleFiles.getBodyMediaType(operation))).append(").body(")
                    .append(toBytes(SampleFiles.getBodyContent(operation))).append(");\n");
        } else if (operation.getRequestBody() instanceof LeafParameter) {
            // As bytes, since REST Assured does not encode strings with any content type
            boolean isText = RequestManager.isTextBody(operation);
            String value = getVariable(operation.getRequestBody(), numOperation);
            content.append("\t\t").append(buildVariableName("request", numOperation, null, null)).append(".contentType(")
                    .append(toLiteral(operation.getRequestContentType())).append(").body(")
                    .append(isText ? "String.valueOf(" + value + ")" : "JSONObject.valueToString(" + value + ")")
                    .append(".getBytes(java.nio.charset.StandardCharsets.UTF_8));\n");
        }

        content.append("\t\t//Build Response\n");
        content.append("\t\tResponse ").append(buildVariableName("response",numOperation,null,null)).append(" = ").append(buildVariableName("request",numOperation,null,null));
        content.append(".when().").append(operation.getMethod().toString().toLowerCase()).append("(baseURL + ").append(toLiteral(operation.getEndpoint())).append(");\n");

        //extract body as String
        if(operation.getResponseBody()!=null && !operation.getResponseBody().isEmpty()){
            String responseBody = buildVariableName("response",numOperation,"response_body",null);
            variables.put(getResponseBodyKey(numOperation), responseBody);
            content.append("\t\tString ");
            content.append(responseBody);
            content.append(" = ");
            content.append(buildVariableName("response",numOperation,null,null)).append(".getBody().asString();\n\n");
        }

    }

    /**
     * Adds a path, header, query, or cookie parameter to the request. Those without a value are not sent.
     */
    private void addParameter(StringBuilder content, Parameter parameter, int numOperation, boolean encodeUrl) {

        // Get the method of REST Assured for the location of the parameter
        String method = switch (parameter.getLocation()) {
            case PATH -> "pathParam";
            case HEADER -> "header";
            case QUERY -> "queryParam";
            case COOKIE -> "cookie";
            default -> null;
        };
        if (method == null) {
            return;
        }

        // Names and values to send
        List<String[]> values = new LinkedList<>();
        if (parameter instanceof LeafParameter) {
            if (((LeafParameter) parameter).getConcreteValue() != null) {
                values.add(new String[]{parameter.getName().toString(), getStylePrefix((LeafParameter) parameter) +
                        getVariable(parameter, numOperation)});
            }
        } else if (parameter instanceof StructuredParameter && !((StructuredParameter) parameter).isEmpty()) {
            if (parameter.getLocation() == ParameterLocation.QUERY) {
                // According to the style, arrays and objects can be sent as more query parameters
                for (String pair : RequestManager.getEncodedValue(parameter).split("&")) {
                    String[] nameAndValue = pair.split("=", 2);
                    if (nameAndValue.length == 2) {
                        values.add(new String[]{decode(nameAndValue[0]), toLiteral(decode(nameAndValue[1]))});
                    }
                }
            } else {
                values.add(new String[]{parameter.getName().toString(), toLiteral(parameter.getValueAsFormattedString())});
            }
        }

        // Write the call for each value
        for (String[] value : values) {
            if (encodeUrl && (parameter.getLocation() == ParameterLocation.PATH || parameter.getLocation() == ParameterLocation.QUERY)) {
                value[1] = encodeInTest(value[1]);
            }
            content.append("\t\t").append(buildVariableName("request",numOperation,null,null)).append(".").append(method)
                    .append("(").append(toLiteral(value[0])).append(" , ").append(value[1]).append(");\n");
        }
    }

    /**
     * Generates the code of the prefix added by the label and matrix styles to path parameters (e.g., ".", ";id=").
     * @return the generated code.
     */
    private static String getStylePrefix(LeafParameter parameter) {
        String prefix = parameter.getLocation() != ParameterLocation.PATH ? "" : switch (parameter.getStyle()) {
            case LABEL -> ".";
            case MATRIX -> ";" + parameter.getName() + "=";
            default -> "";
        };
        return prefix.isEmpty() ? "" : toLiteral(prefix) + " + ";
    }

    /**
     * Adds the fields of an x-www-form-urlencoded body.
     */
    private void addForm(StringBuilder content, ObjectParameter body, int numOperation) {

        String request = buildVariableName("request", numOperation, null, null);
        addCall(content, request, "contentType", toLiteral("application/x-www-form-urlencoded; charset=UTF-8"));

        for (Parameter field : body.getProperties()) {
            if (field instanceof LeafParameter) {
                if (((LeafParameter) field).getConcreteValue() != null) {
                    addCall(content, request, "formParam", toLiteral(field.getName().toString()), getVariable(field, numOperation));
                }
                continue;
            }

            // According to the style, arrays and objects can be sent as more fields
            for (String pair : field.getValueAsFormattedString().split("&")) {
                String[] nameAndValue = pair.split("=", 2);
                if (nameAndValue.length == 2) {
                    addCall(content, request, "formParam", toLiteral(decode(nameAndValue[0])), toLiteral(decode(nameAndValue[1])));
                }
            }
        }
    }

    /**
     * Adds the parts of a multipart/form-data body, one for each field, or for each element of arrays.
     */
    private void addMultipart(StringBuilder content, Operation operation, int numOperation) {

        String request = buildVariableName("request", numOperation, null, null);

        // Body without parts
        if (MultipartRequestBody.isEmpty(operation)) {
            addCall(content, request, "contentType", toLiteral(MultipartRequestBody.EMPTY_MEDIA_TYPE));
            addCall(content, request, "body", toBytes(MultipartRequestBody.EMPTY_CONTENT.getBytes(StandardCharsets.UTF_8)));
            return;
        }

        // Add a part for each value of the fields
        addCall(content, request, "contentType", toLiteral("multipart/form-data"));
        for (Parameter field : ((ObjectParameter) operation.getRequestBody()).getProperties()) {
            String name = toLiteral(field.getName().toString());
            for (Parameter value : MultipartRequestBody.getValues(field)) {
                String variable = getVariable(value, numOperation);
                if (!(value instanceof LeafParameter)) {
                    addCall(content, request, "multiPart", getPart(name, variable, "application/json"));
                } else if (SampleFiles.isFile(value)) {
                    // The content is in the test, since the sample files are not available outside RestTestGen
                    String file = ((LeafParameter) value).getConcreteValue().toString();
                    if (SampleFiles.isSample(file)) {
                        addCall(content, request, "multiPart", name, toLiteral(file), toBytes(SampleFiles.getContent(file)),
                                toLiteral(SampleFiles.getMediaType(file)));
                    } else {
                        addCall(content, request, "multiPart", name, toLiteral(MultipartRequestBody.DEFAULT_FILE_NAME),
                                toBytes(file.getBytes(StandardCharsets.UTF_8)), toLiteral("application/octet-stream"));
                    }
                } else {
                    String mediaType = operation.getRequestEncoding().get(field.getName().toString());
                    addCall(content, request, "multiPart", getPart(name, variable,
                            mediaType == null || mediaType.matches(".*[,*].*") ? "text/plain" : mediaType));
                }
            }
        }
    }

    /**
     * By default, REST Assured does not send text in UTF-8.
     */
    private static String getPart(String name, String variable, String mediaType) {
        return "new io.restassured.builder.MultiPartSpecBuilder(String.valueOf(" + variable + ")).controlName(" + name +
                ").mimeType(" + toLiteral(mediaType) + ").charset(\"UTF-8\").build()";
    }

    private static String toBytes(byte[] bytes) {
        return "java.util.Base64.getDecoder().decode(" + toLiteral(Base64.getEncoder().encodeToString(bytes)) + ")";
    }

    private static void addCall(StringBuilder content, String request, String method, String... arguments) {
        content.append("\t\t").append(request).append(".").append(method).append("(")
                .append(String.join(" , ", arguments)).append(");\n");
    }

    private static List<String> getMissingPathParameters(Operation operation) {
        List<String> names = new LinkedList<>();
        Matcher matcher = Pattern.compile("\\{([^{}]*)}").matcher(operation.getEndpoint());
        while (matcher.find()) {
            String name = matcher.group(1);
            if (operation.getPathParameters().stream().noneMatch(p -> p.getName().toString().equals(name))) {
                names.add(name);
            }
        }
        return names;
    }

    /**
     * Generates the code that encodes the value of an expression for the URL.
     * @return the generated code.
     */
    private static String encodeInTest(String expression) {
        return "java.net.URLEncoder.encode(String.valueOf(" + expression + "), java.nio.charset.StandardCharsets.UTF_8)" +
                ".replace(\"+\", \"%20\")";
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /**
     * Collects the operations that provide the values of the given one, each before those that provide its own values.
     * Each operation is visited once: long testing sessions have long chains of operations with several paths.
     */
    private void operationsInitialization(Operation operation) {
        List<Operation> providers = new LinkedList<>();
        visitProviders(operation, Collections.newSetFromMap(new IdentityHashMap<>()), new HashSet<>(), providers);
        Collections.reverse(providers);
        allOperation.addAll(providers);
    }

    private void visitProviders(Operation operation, Set<Operation> visited, Set<Operation> added, List<Operation> providers) {

        List<LeafParameter> leaves = new ArrayList<>(operation.getLeaves());
        Collections.reverse(leaves);

        for (LeafParameter leaf : leaves) {
            if (leaf.getValue() instanceof LeafParameter) {
                Operation provider = ((LeafParameter) leaf.getValue()).getOperation();
                if (visited.add(provider)) {
                    visitProviders(provider, visited, added, providers);

                    // This avoids the replication of operations
                    if (added.add(provider)) {
                        providers.add(provider);
                    }
                }
            }
        }
    }

    private void writeOperation(StringBuilder content) {
        // Write operation from the last one
        for(int count = allOperation.size();count>0;count--){
            content.append("\t\t//OPERATION ").append(count).append("\n");
            parametersInitialization(allOperation.get(count-1),content,count);
            content.append("\t\tAssertions.assertTrue(response").append(count).append(".getStatusCode()<=299,\"StatusCode not 2xx for previous operation.\");\n");
        }
    }

    /**
     * Assigns a valid and unique variable name to the parameter.
     */
    private String declareVariable(Parameter parameter, int numOperation) {

        // Build the name of the variable. Children have the one of their parent as prefix
        String baseName;
        if (parameter.getParent() == null) {
            baseName = buildVariableName("request", numOperation, parameter.getLocation().toString(), parameter.getName());
        } else {
            baseName = getVariable(parameter.getParent(), numOperation) + "_" + parameter.getName() + getElementIndex(parameter);
        }
        baseName = toIdentifier(baseName);

        // Add a number if the name is already used
        String name = baseName;
        for (int i = 2; variables.containsValue(name); i++) {
            name = baseName + "_" + i;
        }

        variables.put(getKey(parameter, numOperation), name);
        return name;
    }

    /**
     * Returns the name of the variable of the parameter.
     * @return the name of the variable, null if not declared.
     */
    private String getVariable(Parameter parameter, int numOperation) {
        return variables.get(getKey(parameter, numOperation));
    }

    private static String getKey(Parameter parameter, int numOperation) {
        return (parameter.getParent() == null ? numOperation + "/" + parameter.getLocation() :
                getKey(parameter.getParent(), numOperation)) + "/" + parameter.getName() + getElementIndex(parameter);
    }

    private static String getResponseBodyKey(int numOperation) {
        return numOperation + "/" + ParameterLocation.RESPONSE_BODY;
    }

    /**
     * Returns the index of the parameter in its array.
     * @return the index, empty if the parameter is not an element.
     */
    private static String getElementIndex(Parameter parameter) {
        if (parameter.getParent() instanceof ArrayParameter) {
            List<Parameter> elements = ((ArrayParameter) parameter.getParent()).getElements();
            for (int i = 0; i < elements.size(); i++) {
                if (elements.get(i) == parameter) {
                    return String.valueOf(i);
                }
            }
        }
        return "";
    }

    private String buildVariableName(String operation, int numOperation, String location, ParameterName parameterName){
        if(location!=null){
            if(parameterName!=null){
                if(!Objects.equals(parameterName.toString(), "")){
                    return operation+numOperation+"_"+location.toLowerCase()+"_"+parameterName;
                }else{
                    return operation+numOperation+"_"+location.toLowerCase();
                }
            }
            return operation+numOperation+"_"+location.toLowerCase();
        }
        return operation+numOperation;
    }

}

