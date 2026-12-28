package io.resttestgen.core.datatype.parameter;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Numbers are written without useless decimals, and without losing their value.
 */
public class TestNumbersAsStrings {

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-properties"));
    }

    @Test
    public void testNumbersInStrings() {
        StringParameter parameter = new StringParameter(new HashMap<>(Map.of("type", "string", "default", 7.0,
                "example", 12345.0, "enum", new ArrayList<>(List.of(1.0, 2.5, "a")))), "code");
        assertEquals("7", parameter.getDefaultValue());
        assertEquals(Set.of("12345"), parameter.getExamples());
        assertEquals(Set.of("1", "2.5", "a"), parameter.getEnumValues());
    }

    @Test
    public void testPrintedNumbers() {
        assertPrinted(5.0, "5");
        assertPrinted(-2.5, "-2.5");
        assertPrinted(9007199254740992.0, "9007199254740992");

        // Too big for a long
        assertPrinted(1.2E300, "1.2E300");
        assertPrinted(-1.2E300, "-1.2E300");
    }

    private static void assertPrinted(double value, String expected) {
        NumberParameter parameter = new NumberParameter(new HashMap<>(Map.of("type", "number")), "number");
        parameter.setValueManually(value);
        assertEquals("\"number\": " + expected, parameter.getJsonString());
        assertEquals("number=" + expected, parameter.getValueAsFormattedString());
    }
}
