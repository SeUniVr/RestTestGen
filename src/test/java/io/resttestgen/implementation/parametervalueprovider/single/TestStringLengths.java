package io.resttestgen.implementation.parametervalueprovider.single;

import com.google.gson.JsonParser;
import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.helper.ExtendedRandom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Random strings comply with minLength and maxLength.
 */
public class TestStringLengths {

    private static final int DRAWS = 2000;
    private static ExtendedRandom random;

    @BeforeAll
    public static void setUp() throws IOException {
        random = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("access-modes")).getRandom();
    }

    @Test
    public void testLengths() {
        Integer[][] bounds = {{1, 10}, {3, 3}, {0, 0}, {8, null}, {null, 5}, {20, 40}, {100, 200}};
        for (Integer[] bound : bounds) {
            // The last two have a format, inferred from the name
            for (String name : new String[]{"value", "email", "password"}) {
                for (int i = 0; i < DRAWS; i++) {
                    assertLength(draw(name, null, bound[0], bound[1]), bound[0], bound[1]);
                }
            }
        }
    }

    @Test
    public void testDeclaredFormatPrevails() {
        int uuids = 0;
        for (int i = 0; i < DRAWS; i++) {
            uuids += draw("value", "uuid", null, 10).length() == 36 ? 1 : 0;
        }
        assertTrue(uuids > DRAWS * 0.8, uuids + " UUIDs");
    }

    @Test
    public void testInconsistentLengths() {
        for (int i = 0; i < DRAWS; i++) {

            // The parser ignores the minimum, the generator (e.g., for merged schemas) the maximum
            assertLength(draw("value", null, 20, 5), null, 5);
            assertLength(random.nextString(20, 5), 20, null);
        }
    }

    @Test
    public void testStringsAreStillVaried() {
        int phrases = 0;
        int symbols = 0;
        for (int i = 0; i < DRAWS; i++) {
            String value = draw("value", null, 5, 60);
            phrases += value.contains(" ") ? 1 : 0;
            symbols += value.contains("@") ? 1 : 0;
        }
        assertTrue(phrases > 0 && symbols > 0);
    }

    @Test
    public void testQuotesAndBackslashes() {
        boolean hasQuotes = false;
        for (int i = 0; i < DRAWS; i++) {
            String value = random.nextRandomString(100);
            assertEquals(100, value.length());
            hasQuotes |= value.contains("\"");

            // Escaped only when writing the JSON
            StringParameter parameter = new StringParameter(new HashMap<>(Map.of("type", "string")), "value");
            parameter.setValueManually(value);
            assertEquals(value, JsonParser.parseString("{" + parameter.getJsonString() + "}").getAsJsonObject()
                    .get("value").getAsString());
        }
        assertTrue(hasQuotes);
    }

    private static void assertLength(String value, Integer min, Integer max) {
        assertTrue((min == null || value.length() >= min) && (max == null || value.length() <= max),
                "'" + value + "' is not within " + min + " and " + max);
    }

    private static String draw(String name, String format, Integer min, Integer max) {
        Map<String, Object> schema = new HashMap<>(Map.of("type", "string"));
        if (format != null) {
            schema.put("format", format);
        }
        if (min != null) {
            schema.put("minLength", min.doubleValue());
        }
        if (max != null) {
            schema.put("maxLength", max.doubleValue());
        }
        return (String) new RandomParameterValueProvider().provideValueFor(new StringParameter(schema, name)).getSecond();
    }
}
