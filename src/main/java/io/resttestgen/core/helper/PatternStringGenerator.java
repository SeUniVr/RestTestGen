package io.resttestgen.core.helper;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.cornutum.regexpgen.Bounds;
import org.cornutum.regexpgen.MatchOptions;
import org.cornutum.regexpgen.RandomGen;
import org.cornutum.regexpgen.RegExpGen;
import org.cornutum.regexpgen.RegExpGenBuilder;
import org.cornutum.regexpgen.js.Provider;
import org.cornutum.regexpgen.random.RandomBoundsGen;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Generates random strings that match a pattern (a JavaScript regular expression, as in OpenAPI).
 */
public class PatternStringGenerator {

    private static final Logger logger = LogManager.getLogger(PatternStringGenerator.class);

    private static final int MAX_ATTEMPTS = 100;
    private static final int MAX_ADDITIONAL_CHARACTERS = 20;

    // Unicode classes, e.g., \p{L}, or \pL. Not supported by the generator
    private static final Pattern UNICODE_CLASS = Pattern.compile("\\\\([pP])(?:\\{([^{}]+)}|([A-Z]))");
    private static final Pattern UNICODE_CLASS_PREFIX = Pattern.compile("^(General_Category=|gc=|Script=|sc=|Is)");

    // ASCII characters of the Unicode classes, as written inside square brackets
    private static final Map<String, String> ASCII_CHARACTERS = new HashMap<>();
    static {
        addClass("a-zA-Z", "L", "Letter", "Alphabetic", "Alpha", "Latin", "Latn");
        addClass("A-Z", "Lu", "Uppercase_Letter", "Uppercase", "Upper");
        addClass("a-z", "Ll", "Lowercase_Letter", "Lowercase", "Lower");
        addClass("0-9", "N", "Number", "Nd", "Decimal_Number", "Digit");
        addClass("a-zA-Z0-9", "Alnum");
        addClass("!\"#%&'()*,\\-./:;?@\\[\\\\\\]_{}", "P", "Punctuation");
        addClass("$+<=>\\^`|~", "S", "Symbol");
        addClass(" ", "Z", "Separator", "Zs", "Space_Separator");
    }

    private static void addClass(String characters, String... names) {
        for (String name : names) {
            ASCII_CHARACTERS.put(name, characters);
        }
    }

    /**
     * Generates a string that matches the pattern and complies with the given length, if possible. If not, the pattern
     * prevails.
     * @param pattern the pattern to match.
     * @param minLength minimum length, null = 0.
     * @param maxLength maximum length, null if none.
     * @return the string, empty if the pattern is not supported (e.g., lookaheads) or no string can match it.
     */
    public static Optional<String> generate(String pattern, Integer minLength, Integer maxLength, Random random) {

        try {

            // Create the generator, and the pattern to check the generated strings
            RegExpGen generator = RegExpGenBuilder.generateRegExp(Provider.forEcmaScript())
                    .withAny(MatchOptions.ANY_ASCII).exactly().matching(replaceUnicodeClasses(pattern));
            RandomGen randomGen = new RandomBoundsGen(random);
            Pattern compiledPattern = compile(pattern);

            // Avoid very long strings if the maximum is high or not defined
            int min = Math.max(minLength == null ? 0 : minLength, generator.getMinLength());
            int max = min + MAX_ADDITIONAL_CHARACTERS;
            max = maxLength == null || maxLength < min ? max : Math.min(max, maxLength);
            boolean isLengthFeasible = generator.isFeasibleLength(new Bounds(min, max));

            // The generator can return strings that do not match the pattern, or with a different length
            String matching = null;
            for (int i = 0; i < MAX_ATTEMPTS; i++) {
                String generated = isLengthFeasible ? generator.generate(randomGen, min, max) : generator.generate(randomGen);
                if (compiledPattern == null || compiledPattern.matcher(generated).find()) {
                    matching = generated;
                    if (ExtendedRandom.isLengthWithin(generated, minLength, maxLength)) {
                        break;
                    }
                }
            }

            if (matching == null) {
                logger.warn("Could not generate a string that matches the pattern {}.", pattern);
            }
            return Optional.ofNullable(matching);
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException e) {
            logger.warn("The pattern {} is invalid or not supported: {}", pattern, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Replaces the Unicode classes with their ASCII characters, e.g., [\p{L} ]+ with [a-zA-Z ]+
     * @return the new pattern. The classes that can not be replaced are left as they are.
     */
    private static String replaceUnicodeClasses(String pattern) {
        StringBuilder replaced = new StringBuilder();
        Matcher matcher = UNICODE_CLASS.matcher(pattern);
        boolean inBrackets = false;

        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c != '\\' || i + 1 == pattern.length()) {
                inBrackets = c == '[' || (inBrackets && c != ']');
                replaced.append(c);
                continue;
            }

            if (matcher.region(i, pattern.length()).lookingAt()) {
                String name = matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
                String characters = ASCII_CHARACTERS.get(UNICODE_CLASS_PREFIX.matcher(name).replaceFirst(""));
                boolean negated = matcher.group(1).equals("P");

                // A negated class can not be written inside other brackets
                if (characters != null && !(negated && inBrackets)) {
                    if (inBrackets) {
                        replaced.append(characters);
                    } else {
                        replaced.append(negated ? "[^" : "[").append(characters).append("]");
                    }
                    i = matcher.end() - 1;
                    continue;
                }
            }

            // Another escaped character
            replaced.append(c).append(pattern.charAt(++i));
        }
        return replaced.toString();
    }

    /**
     * Compiles a pattern to check the generated strings. They are not checked if Java does not support the pattern.
     * @return the pattern, or null if not supported.
     */
    private static Pattern compile(String pattern) {
        try {
            return Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }
}
