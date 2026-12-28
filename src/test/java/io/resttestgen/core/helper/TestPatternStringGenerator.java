package io.resttestgen.core.helper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Strings generated from a pattern match it, and comply with the length if possible.
 */
@Timeout(30)
public class TestPatternStringGenerator {

    private static final int DRAWS = 300;
    private static final ExtendedRandom random = new ExtendedRandom();

    // Patterns of the test APIs, and others
    private static final String[] PATTERNS = {
            "([a-z0-9\\.\\-]+|.*PID.*)",
            ".*",
            "/?[a-zA-Z0-9_-]+",
            "[0-9]{4}",
            "[0-9]{4}-[0-9]{2}",
            "[0-9a-f]{7,}?",
            "[a-z0-9A-Z_\\.\\-]+",
            "[a-z0-9_]+",
            "^(-)?P(?:([0-9,.]*)Y)?(?:([0-9,.]*)M)?(?:([0-9,.]*)W)?(?:([0-9,.]*)D)?(?:T(?:([0-9,.]*)H)?(?:([0-9,.]*)M)?(?:([0-9,.]*)S)?)?$",
            "^(-?(?:[1-9][0-9]*)?[0-9]{4})-(1[0-2]|0[1-9])-(3[01]|0[1-9]|[12][0-9])T(2[0-3]|[01][0-9]):([0-5][0-9]):([0-5][0-9])(\\.[0-9]+)?$",
            "^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$",
            "^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=|[A-Za-z0-9+/]{4})$",
            "^(?:first|last|after:\\d+)$",
            "^(?:top|bottom|after:\\d+)$",
            "^([0-9,a-d,f-h,j-n,p-t,v-z]){8,}$",
            "^([0-9A-Fa-f]{2}[:-]?){5}([0-9A-Fa-f]{2})$",
            "^[0-9]{4}-[0-9]{2}-[0-9]{2}.*$",
            "^[0-9a-fA-F]+$",
            "^[a-zA-Z0-9_\\-]+$",
            "^[a-zA-Z]+[a-zA-Z0-9_]*",
            "^ssh-(rsa|dss|ed25519) |^ecdsa-sha2-nistp(256|384|521) ",
            "^\\S+@\\S+\\.\\S+$",
            "^#[0-9a-f]{6}$",
            "^\\+?[1-9]\\d{1,14}$",
            "^(a+)+b$",
            "^\"x\"<y>$",
            "^[A-Z]{2}\\d{2}[A-Z0-9]{11,30}$",
            "^[a-z]{100,200}$",
            "^[\\p{L}]+([ '-][\\p{L}]+){0,2}\\.?$",
            "^[\\pL '-]+$",
            "^\\p{Lu}\\p{Ll}+\\p{Nd}{2}$",
            "^\\P{L}+$",
            "^[^\\p{L}]{3}$",
            "^\\p{P}\\p{S}\\p{Zs}[\\p{P}\\p{S}]*$",
            "^\\p{Alpha}\\p{Alnum}*$",
            "^\\p{IsAlphabetic}+\\p{IsLatin}$"
    };

    @Test
    public void testMatch() {
        for (String pattern : PATTERNS) {
            Set<String> values = new HashSet<>();
            for (int i = 0; i < DRAWS; i++) {
                String value = generate(pattern, null, null);
                assertTrue(Pattern.compile(pattern).matcher(value).find(), "'" + value + "' does not match " + pattern);
                values.add(value);
            }
            assertTrue(values.size() > 1 || pattern.startsWith("^\"x"), pattern + " always gives " + values);
        }
    }

    @Test
    public void testLength() {
        for (String pattern : new String[]{"^[a-z]+$", ".*", "^([0-9A-Fa-f]{2}[:-]?){5}([0-9A-Fa-f]{2})$",
                "^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$"}) {
            for (int i = 0; i < DRAWS; i++) {
                String value = generate(pattern, 12, 16);
                assertTrue(value.length() >= 12 && value.length() <= 16, "'" + value + "' for " + pattern);
            }
        }
        for (int i = 0; i < DRAWS; i++) {
            assertTrue(generate("^[a-z]*$", 5, 100000).length() < 100);
        }
    }

    @Test
    public void testPatternPrevailsOnLength() {
        for (int i = 0; i < DRAWS; i++) {
            assertTrue(generate("^[0-9]{4}$", 5, 12).matches("[0-9]{4}"));
            assertTrue(generate("^[0-9]{4}$", null, 2).matches("[0-9]{4}"));
        }
    }

    @Test
    public void testUnicodeClasses() {
        for (int i = 0; i < DRAWS; i++) {

            // Names of JavaScript, that Java does not support
            assertTrue(generate("^\\p{Letter}+$", null, null).matches("[a-zA-Z]+"));
            assertTrue(generate("^[\\p{Script=Latin}\\p{General_Category=Decimal_Number}_]+$", null, null).matches("[a-zA-Z0-9_]+"));

            // An escaped backslash followed by a p is not a class
            assertEquals("\\p{2}", generate("^\\\\p\\{2\\}$", null, null));
        }
    }

    @Test
    public void testUnsupportedPatterns() {
        for (String pattern : new String[]{"^(?!x)[a-z]+$", "^(\\w)\\1$", "[a-z", "^a$b$", "\\bfoo\\b",
                "^\\p{Han}+$", "^\\p{L$"}) {
            assertEquals(Optional.empty(), PatternStringGenerator.generate(pattern, null, null, random), pattern);
        }
    }

    private static String generate(String pattern, Integer min, Integer max) {
        return PatternStringGenerator.generate(pattern, min, max, random).orElseThrow(() ->
                new AssertionError("No string for " + pattern));
    }
}
