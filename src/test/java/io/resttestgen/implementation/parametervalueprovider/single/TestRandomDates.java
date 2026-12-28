package io.resttestgen.implementation.parametervalueprovider.single;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Random dates mostly comply with the date and date-time formats of OpenAPI, and sometimes have other common formats.
 * Times and durations also have the formats of OpenAPI 3.1.
 */
public class TestRandomDates {

    private static final int DRAWS = 5000;

    // Not parsable as standard dates
    private static final List<String> OTHER_DATES = List.of("\\d{4}/\\d{2}/\\d{2}", "\\d{2}/\\d{2}/\\d{4}",
            "\\d{2}-\\d{2}-\\d{4}", "\\d{2}\\.\\d{2}\\.\\d{4}", "\\d{8}");
    private static final List<String> OTHER_DATE_TIMES = List.of("\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}:\\d{2}",
            "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}", "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}",
            "\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}", "\\w{3}, \\d{2} \\w{3} \\d{4} \\d{2}:\\d{2}:\\d{2} GMT",
            "\\d{13}", "\\d{10}");

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("access-modes"));
    }

    @Test
    public void testDeclaredFormats() {
        Map<String, Object> date = Map.of("type", "string", "format", "date");
        Map<String, Object> dateTime = Map.of("type", "string", "format", "date-time");
        assertFrequency(0.65, 0.8, date, "value", LocalDate::parse);
        assertFrequency(0.65, 0.85, dateTime, "value", OffsetDateTime::parse);
        assertOtherFormats(OTHER_DATES, date, "value");
        assertOtherFormats(OTHER_DATE_TIMES, dateTime, "value");
    }

    @Test
    public void testInferredFormats() {
        Map<String, Object> string = Map.of("type", "string");

        // The inferred format is a date half of the times, a date and time (or a time) in the others
        assertFrequency(0.15, 0.35, string, "birthDate", LocalDate::parse);
        assertFrequency(0.15, 0.4, string, "startTime", OffsetDateTime::parse);
        assertOtherFormats(OTHER_DATES, string, "birthDate");
        assertOtherFormats(OTHER_DATE_TIMES, string, "startTime");
    }

    @Test
    public void testTimes() {
        Map<String, Object> time = Map.of("type", "string", "format", "time");
        assertFrequency(0.17, 0.28, time, "value", OffsetTime::parse);
        assertFrequency(0.6, 0.75, time, "value", LocalTime::parse);
        assertOtherFormats(List.of("\\d{2}:\\d{2}:\\d{2}", "\\d{2}:\\d{2}", "\\d{2}:\\d{2}:\\d{2}Z"), time, "value");
    }

    @Test
    public void testDurations() {
        Map<String, Object> duration = Map.of("type", "string", "format", "duration");
        assertFrequency(0.65, 0.8, duration, "value", Duration::parse);
        assertFrequency(0.12, 0.24, duration, "value", LocalTime::parse);
        assertOtherFormats(List.of("PT\\d+S", "PT\\d+M\\d+S", "PT\\d+H\\d+M\\d+S", "00:\\d{2}:\\d{2}"), duration, "value");

        // Inferred from the name
        Map<String, Object> string = Map.of("type", "string");
        assertFrequency(0.15, 0.3, string, "callDuration", Duration::parse);
        assertFrequency(0.6, 0.75, string, "callDuration", LocalTime::parse);
        assertOtherFormats(List.of("\\d{2}:\\d{2}:\\d{2}", "\\d{2}:\\d{2}"), string, "callDuration");
    }

    /**
     * Strings without the format of the parameter are generated on purpose in 10% of the cases.
     */
    private static void assertFrequency(double min, double max, Map<String, Object> schema, String name,
                                        Consumer<String> parser) {
        double frequency = IntStream.range(0, DRAWS).filter(i -> isParsable(draw(schema, name), parser)).count() / (double) DRAWS;
        assertTrue(frequency > min && frequency < max, name + " " + schema + ": " + frequency);
    }

    private static void assertOtherFormats(List<String> formats, Map<String, Object> schema, String name) {
        List<String> values = IntStream.range(0, DRAWS).mapToObj(i -> draw(schema, name)).collect(Collectors.toList());
        for (String format : formats) {
            assertTrue(values.stream().anyMatch(value -> value.matches(format)), name + " " + schema + ": no " + format);
        }
    }

    private static String draw(Map<String, Object> schema, String name) {
        return (String) new RandomParameterValueProvider()
                .provideValueFor(new StringParameter(new HashMap<>(schema), name)).getSecond();
    }

    private static boolean isParsable(String value, Consumer<String> parser) {
        try {
            parser.accept(value);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
