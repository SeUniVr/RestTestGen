package io.resttestgen.core.helper;

import com.google.common.io.Resources;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.openapi.Operation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Small valid files of common types (in the resources), to upload in multipart/form-data bodies, or as the whole body. The
 * value of the parameter is the name of the file, that is replaced by its content when the request is built.
 */
public class SampleFiles {

    private static final String PREFIX = "sample.";
    private static final String ANY_CONTENT = "application/octet-stream";

    // Media type of each extension
    private static final Map<String, String> MEDIA_TYPES = new LinkedHashMap<>();
    static {
        MEDIA_TYPES.put("jpg", "image/jpeg");
        MEDIA_TYPES.put("png", "image/png");
        MEDIA_TYPES.put("gif", "image/gif");
        MEDIA_TYPES.put("bmp", "image/bmp");
        MEDIA_TYPES.put("webp", "image/webp");
        MEDIA_TYPES.put("tiff", "image/tiff");
        MEDIA_TYPES.put("svg", "image/svg+xml");
        MEDIA_TYPES.put("pdf", "application/pdf");
        MEDIA_TYPES.put("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        MEDIA_TYPES.put("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        MEDIA_TYPES.put("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");
        MEDIA_TYPES.put("txt", "text/plain");
        MEDIA_TYPES.put("csv", "text/csv");
        MEDIA_TYPES.put("json", "application/json");
        MEDIA_TYPES.put("xml", "application/xml");
        MEDIA_TYPES.put("html", "text/html");
        MEDIA_TYPES.put("wav", "audio/wav");
        MEDIA_TYPES.put("mp3", "audio/mpeg");
        MEDIA_TYPES.put("m4a", "audio/mp4");
        MEDIA_TYPES.put("ogg", "audio/ogg");
        MEDIA_TYPES.put("mp4", "video/mp4");
        MEDIA_TYPES.put("mov", "video/quicktime");
        MEDIA_TYPES.put("webm", "video/webm");
        MEDIA_TYPES.put("avi", "video/x-msvideo");
        MEDIA_TYPES.put("zip", "application/zip");
        MEDIA_TYPES.put("gz", "application/gzip");
    }

    // Other names of the formats in descriptions
    private static final Map<String, String> ALIASES = Map.ofEntries(Map.entry("jpeg", "jpg"), Map.entry("tif", "tiff"),
            Map.entry("doc", "docx"), Map.entry("xls", "xlsx"), Map.entry("excel", "xlsx"), Map.entry("ppt", "pptx"),
            Map.entry("powerpoint", "pptx"), Map.entry("htm", "html"), Map.entry("aac", "m4a"), Map.entry("opus", "ogg"),
            Map.entry("quicktime", "mov"), Map.entry("gzip", "gz"));

    // Formats often mentioned for other reasons, e.g., the format of the response
    private static final Set<String> AMBIGUOUS_FORMATS = Set.of("json", "xml", "html");

    private static final Map<Set<String>, Set<String>> CATEGORIES = Map.of(
            Set.of("image", "picture", "pic", "photo", "avatar", "logo", "icon", "thumbnail"), extensions("image/"),
            Set.of("audio", "sound", "speech", "voice", "music"), extensions("audio/"),
            Set.of("video", "movie"), extensions("video/"),
            Set.of("document"), Set.of("pdf", "docx", "xlsx", "pptx", "txt"),
            Set.of("spreadsheet"), Set.of("xlsx", "csv"),
            Set.of("presentation"), Set.of("pptx"),
            Set.of("archive"), Set.of("zip", "gz"));

    // Names of files declared as simple strings, e.g., file, pic_file, sourceFile, but not profile
    private static final Pattern FILE_NAME = Pattern.compile("(.*[_-])?file|(.*[^A-Z])?File");

    /**
     * Checks if the parameter is sent as a file: the whole body, if its media type is not textual, a binary string, a
     * string without format named as a file in a multipart/form-data body, or an element of an array of files.
     * @return true if the parameter is sent as a file, false otherwise.
     */
    public static boolean isFile(Parameter parameter) {

        // Only strings in the body can be files
        if (!(parameter instanceof StringParameter) || parameter.getLocation() != ParameterLocation.REQUEST_BODY ||
                parameter.getOperation() == null) {
            return false;
        }

        // Check if the file is the whole body
        Operation operation = parameter.getOperation();
        if (isWholeBody(parameter)) {
            return parameter.getFormat() == ParameterTypeFormat.BINARY || !Operation.isTextual(operation.getRequestContentType());
        }

        // Otherwise, only the fields of multipart bodies can be files
        if (!MultipartRequestBody.isMultipart(operation)) {
            return false;
        }

        // Check the format or, if missing, the name of the field
        Parameter field = getField(parameter);
        return field.getParent() != null && field.getParent().getParent() == null &&
                (parameter.getFormat() == ParameterTypeFormat.BINARY ||
                        (parameter.getFormat() == ParameterTypeFormat.MISSING && parameter.getEnumValues().isEmpty() &&
                                FILE_NAME.matcher(field.getName().toString()).matches()));
    }

    /**
     * Chooses a file of a type accepted by the parameter, according to the specification: the media types declared for
     * the field, or the formats named in the descriptions, or the kind of file (e.g., image). Any file otherwise.
     * @return the name of the file, empty if there are no files of the type of the body.
     */
    public static Optional<String> choose(Parameter parameter, ExtendedRandom random) {
        return random.nextElement(getCandidates(parameter)).map(extension -> PREFIX + extension);
    }

    /**
     * Returns the content of the file sent as the whole body, encoded if declared as base64.
     * @return the content of the file.
     */
    public static byte[] getBodyContent(Operation operation) {
        LeafParameter body = (LeafParameter) operation.getRequestBody();
        String value = body.getConcreteValue().toString();
        if (!isSample(value)) {
            return value.getBytes(StandardCharsets.UTF_8);
        }
        return body.getFormat() == ParameterTypeFormat.BYTE ? Base64.getEncoder().encode(getContent(value)) : getContent(value);
    }

    /**
     * Returns the media type of the file sent as the whole body: that of the file itself if the declared one is a
     * range.
     * @return the media type.
     */
    public static String getBodyMediaType(Operation operation) {

        String value = ((LeafParameter) operation.getRequestBody()).getConcreteValue().toString();
        if (!operation.getRequestContentType().contains("*")) {
            return operation.getRequestContentType();
        }

        return isSample(value) ? getMediaType(value) : ANY_CONTENT;
    }

    /**
     * Finds the files that can be chosen for the parameter.
     * @return the extensions of the files, sorted.
     */
    static SortedSet<String> getCandidates(Parameter parameter) {
        Operation operation = parameter.getOperation();
        Parameter field = getField(parameter);

        // Media types can be more than one, also with wildcards, e.g., image/png, image/*
        Set<String> declared = new HashSet<>();
        String mediaTypes = isWholeBody(parameter) ? operation.getRequestContentType() :
                operation.getRequestEncoding().getOrDefault(field.getName().toString(), "");
        for (String mediaType : mediaTypes.split(",")) {
            String prefix = mediaType.split(";")[0].strip().toLowerCase();
            if (!prefix.isEmpty() && !prefix.equals("*/*")) {
                declared.addAll(prefix.endsWith("/*") ? extensions(prefix.substring(0, prefix.length() - 1)) :
                        MEDIA_TYPES.keySet().stream().filter(e -> MEDIA_TYPES.get(e).equals(prefix)).collect(Collectors.toSet()));
            }
        }

        if (isWholeBody(parameter) && declared.isEmpty() && !Set.of("*/*", ANY_CONTENT).contains(mediaTypes)) {
            return new TreeSet<>();
        }

        List<String> fieldWords = getWords(field.getName().toString(), field.getDescription(), parameter.getDescription(),
                isWholeBody(parameter) ? operation.getRequestBodyDescription() : null);
        List<String> operationWords = getWords(operation.getSummary(), operation.getDescription(), operation.getRequestBodyDescription());
        Set<String> formatsInOperation = getFormats(operationWords);
        formatsInOperation.removeAll(AMBIGUOUS_FORMATS);

        return Stream.of(declared, getFormats(fieldWords), formatsInOperation, getFormatsOfCategories(fieldWords),
                getFormatsOfCategories(operationWords), MEDIA_TYPES.keySet())
                .filter(c -> !c.isEmpty()).findFirst().map(TreeSet::new).orElseThrow();
    }

    public static boolean isSample(String fileName) {
        return fileName.startsWith(PREFIX) && MEDIA_TYPES.containsKey(fileName.substring(PREFIX.length()));
    }

    public static String getMediaType(String fileName) {
        return MEDIA_TYPES.get(fileName.substring(PREFIX.length()));
    }

    public static byte[] getContent(String fileName) {
        try {
            return Resources.toByteArray(Resources.getResource("files/" + fileName));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the names of all the files.
     * @return the names of the files.
     */
    static List<String> getAll() {
        return MEDIA_TYPES.keySet().stream().map(e -> PREFIX + e).collect(Collectors.toList());
    }

    private static boolean isWholeBody(Parameter parameter) {
        return parameter.getParent() == null && parameter == parameter.getOperation().getRequestBody();
    }

    /**
     * Returns the parameter that is declared as a field: the array, if the given one is an element.
     * @return the array, or the parameter itself.
     */
    private static Parameter getField(Parameter parameter) {
        return parameter.getParent() instanceof ArrayParameter ? parameter.getParent() : parameter;
    }

    private static Set<String> extensions(String mediaTypePrefix) {
        return MEDIA_TYPES.keySet().stream().filter(e -> MEDIA_TYPES.get(e).startsWith(mediaTypePrefix)).collect(Collectors.toSet());
    }

    /**
     * Lowercase words of the texts, also those in names (e.g., pic_file, sourceImage), without tags and links.
     */
    private static List<String> getWords(String... texts) {
        return Arrays.stream(texts).filter(Objects::nonNull)
                .map(t -> t.replaceAll("<[^>]*>|https?://\\S+", " ").replaceAll("([a-z])([A-Z])", "$1 $2"))
                .flatMap(t -> Arrays.stream(t.toLowerCase().split("[^a-z0-9]+")))
                .collect(Collectors.toList());
    }

    private static Set<String> getFormats(List<String> words) {

        Set<String> formats = new HashSet<>();
        for (int i = 0; i < words.size(); i++) {
            String format = ALIASES.getOrDefault(words.get(i), words.get(i));

            // Exclude zip codes
            boolean isZipCode = format.equals("zip") && i + 1 < words.size() && words.get(i + 1).startsWith("code");
            if (MEDIA_TYPES.containsKey(format) && !isZipCode) {
                formats.add(format);
            }
        }

        return formats;
    }

    private static Set<String> getFormatsOfCategories(List<String> words) {
        return CATEGORIES.entrySet().stream()
                .filter(c -> words.stream().anyMatch(w -> c.getKey().contains(w) || c.getKey().contains(w.replaceAll("s$", ""))))
                .flatMap(c -> c.getValue().stream()).collect(Collectors.toSet());
    }
}
