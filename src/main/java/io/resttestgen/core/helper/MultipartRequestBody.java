package io.resttestgen.core.helper;

import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterStyle;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.openapi.Operation;
import okhttp3.Headers;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okio.Buffer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Encodes request bodies as multipart/form-data: each field is a part, arrays have a part for each element.
 */
public class MultipartRequestBody {

    private static final String MULTIPART = "multipart/form-data";
    public static final String DEFAULT_FILE_NAME = "file";

    // OkHttp does not support bodies without parts
    public static final String EMPTY_MEDIA_TYPE = MULTIPART + "; boundary=empty";
    public static final String EMPTY_CONTENT = "--empty--\r\n";

    private static final MediaType BINARY = MediaType.parse("application/octet-stream");
    private static final MediaType JSON = MediaType.parse("application/json");

    public static boolean isMultipart(Operation operation) {
        return operation.getRequestContentType() != null && operation.getRequestContentType().startsWith(MULTIPART);
    }

    public static RequestBody create(Operation operation) {

        // OkHttp does not support bodies without parts
        if (isEmpty(operation)) {
            return RequestBody.create(EMPTY_CONTENT.getBytes(StandardCharsets.UTF_8), MediaType.parse(EMPTY_MEDIA_TYPE));
        }

        // Add a part for each value of the fields
        MultipartBody.Builder builder = new MultipartBody.Builder().setType(MultipartBody.FORM);
        for (Parameter field : ((ObjectParameter) operation.getRequestBody()).getProperties()) {
            for (Parameter value : getValues(field)) {
                builder.addPart(createPart(field.getName().toString(), value, operation));
            }
        }

        return builder.build();
    }

    /**
     * Returns the values sent for a field, each in its own part. Those not set are skipped.
     * @return the values of the field.
     */
    public static List<Parameter> getValues(Parameter field) {
        List<Parameter> values = field instanceof ArrayParameter ? ((ArrayParameter) field).getElements() : List.of(field);
        return values.stream().filter(v -> !(v instanceof LeafParameter) || ((LeafParameter) v).getConcreteValue() != null).toList();
    }

    public static boolean isEmpty(Operation operation) {
        return ((ObjectParameter) operation.getRequestBody()).getProperties().stream().allMatch(p -> getValues(p).isEmpty());
    }

    private static MultipartBody.Part createPart(String name, Parameter parameter, Operation operation) {

        // Arrays and objects are sent as JSON
        if (!(parameter instanceof LeafParameter)) {
            return MultipartBody.Part.createFormData(name, null, createText(getJson(parameter), JSON));
        }

        // Files are sent with their name and media type
        if (SampleFiles.isFile(parameter)) {
            String value = ((LeafParameter) parameter).getConcreteValue().toString();
            return SampleFiles.isSample(value) ?
                    MultipartBody.Part.createFormData(name, value, RequestBody.create(SampleFiles.getContent(value),
                            MediaType.parse(SampleFiles.getMediaType(value)))) :
                    MultipartBody.Part.createFormData(name, DEFAULT_FILE_NAME, createText(value, BINARY));
        }

        // The media type of the part can be declared, but only a single one can be used
        String mediaType = operation.getRequestEncoding().get(name);
        String value = parameter.getValueAsFormattedString(ParameterStyle.SIMPLE, false);
        return MultipartBody.Part.createFormData(name, null, createText(value,
                mediaType == null || mediaType.matches(".*[,*].*") ? null : MediaType.parse(mediaType)));
    }

    /**
     * From bytes, because OkHttp adds the charset to the media type of strings.
     */
    private static RequestBody createText(String text, MediaType mediaType) {
        return RequestBody.create(text.getBytes(StandardCharsets.UTF_8), mediaType);
    }

    /**
     * Returns the JSON value of the parameter, without its name.
     * @return the JSON value.
     */
    private static String getJson(Parameter parameter) {
        String json = parameter.getJsonString();
        String heading = "\"" + parameter.getName() + "\": ";
        return json.startsWith(heading) ? json.substring(heading.length()) : json;
    }

    /**
     * Converts the body to text for reports, with the size of binary files in place of their content.
     * @return the body as text.
     */
    public static String toText(MultipartBody body) throws IOException {

        StringBuilder text = new StringBuilder();
        for (MultipartBody.Part part : body.parts()) {

            // Add boundary and headers
            Headers headers = part.headers();
            text.append("--").append(body.boundary()).append("\r\n").append(headers == null ? "" : headers.toString().replace("\n", "\r\n"));
            if (part.body().contentType() != null) {
                text.append("Content-Type: ").append(part.body().contentType()).append("\r\n");
            }

            // Add content
            Buffer buffer = new Buffer();
            part.body().writeTo(buffer);
            byte[] content = buffer.readByteArray();
            text.append("\r\n").append(decode(content)).append("\r\n");
        }

        // Add final boundary
        return text.append("--").append(body.boundary()).append("--\r\n").toString();
    }

    /**
     * Converts the content to text.
     * @return the text, or the size of the content if it is binary.
     */
    public static String decode(byte[] content) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
            if (text.indexOf('\0') < 0) {
                return text;
            }
        } catch (CharacterCodingException ignored) {}
        return "(" + content.length + " bytes)";
    }
}
