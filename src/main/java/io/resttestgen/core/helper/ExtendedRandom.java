package io.resttestgen.core.helper;

import com.google.common.io.Resources;
import io.resttestgen.core.Environment;
import io.resttestgen.core.dictionary.Dictionary;
import io.resttestgen.core.dictionary.DictionaryEntry;
import org.iban4j.CountryCode;
import org.iban4j.Iban;
import org.iban4j.IbanUtil;
import org.iban4j.bban.BbanStructure;
import org.iban4j.bban.BbanStructureEntry;

import java.nio.ByteBuffer;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static java.time.temporal.ChronoUnit.SECONDS;

/**
 * Extension of the java.util.Random class providing primitives for random strings, lengths, and other.
 */
public class ExtendedRandom extends Random {

    public static final int MAX_ATTEMPTS_FOR_LENGTH = 10;

    // The last one is the em space
    private static final List<String> BLANK_CHARACTERS = List.of(" ", "\t", "\u2003");

    private static final String DIGITS = "0123456789";
    private static final String UPPERCASE_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private static final List<String> OTHER_DATE_FORMATS = List.of("yyyy/MM/dd", "dd/MM/yyyy", "MM/dd/yyyy",
            "dd-MM-yyyy", "dd.MM.yyyy", "yyyyMMdd");
    private static final List<String> OTHER_DATE_TIME_FORMATS = List.of("yyyy/MM/dd HH:mm:ss", "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'+02:00'", "yyyy-MM-dd",
            "dd/MM/yyyy HH:mm:ss", "EEE, dd MMM yyyy HH:mm:ss 'GMT'");

    /**
     * Returns a positive integer.
     * @return the positive integer.
     */
    public int nextNonNegativeInt() {
        return Math.abs(nextInt());
    }
    /**
     * Generates a random length (integer) value according to the minimum and maximum values provided. Useful for
     * string or array lengths.
     * @param minLength minimum length, null = 0
     * @param maxLength maximum length, if null (or lower than the minimum) no maximum value is used
     * @return an integer value among minLength (or 0 if null) and maxLength, or without bound if maxLength == null
     */
    public int nextLength(Integer minLength, Integer maxLength) {
        if (maxLength != null && maxLength == 0) {
            return 0;
        }
        if (minLength == null || minLength < 0) {
            minLength = 0;
        }
        if (maxLength != null && maxLength < minLength) {
            maxLength = null;
        }

        // If minLength and maxLength are the same, there is no reason to generate a random length.
        if (minLength.equals(maxLength)) {
            return minLength;
        }

        int length = (int) Math.abs(this.nextGaussian() * 10) + minLength;
        if (maxLength != null) {
            if (length > maxLength) {
                length -= length - maxLength + nextInt(maxLength - minLength);
            }
        }
        return length;
    }

    /**
     * Same as nextLength(), but returns lower values.
     * @param minLength minimum length, null = 0
     * @param maxLength maximum length, if null (or lower than the minimum) no maximum value is used
     * @return an integer value among minLength (or 0 if null) and maxLength, or without bound if maxLength == null
     */
    public int nextShortLength(Integer minLength, Integer maxLength) {
        if (maxLength != null && maxLength == 0) {
            return 0;
        }
        if (minLength == null || minLength < 0) {
            minLength = 0;
        }
        if (maxLength != null && maxLength < minLength) {
            maxLength = null;
        }

        // If minLength and maxLength are the same, there is no reason to generate a random length.
        if (minLength.equals(maxLength)) {
            return minLength;
        }

        if (minLength == 0 && nextInt(0, 100) < 70) {
            return 1;
        }

        int length = (int) Math.abs(this.nextGaussian() * 2) + minLength;
        if (maxLength != null) {
            if (length > maxLength) {
                length -= length - maxLength + nextInt(maxLength - minLength);
            }
        }
        return length;
    }

    /**
     * Generates a random string in different formats, of a random length.
     * @return the generated string.
     */
    public String nextString() {
        return nextString(nextLength(0, 127));
    }

    /**
     * Generates a random string in different formats, whose length is always within the given bounds.
     * @param minLength minimum length, null = 0
     * @param maxLength maximum length, if null no maximum value is used
     * @return the generated string.
     */
    public String nextString(Integer minLength, Integer maxLength) {
        int length = nextLength(minLength, maxLength);
        for (int i = 0; i < MAX_ATTEMPTS_FOR_LENGTH; i++) {
            String string = nextString(length);
            if (isLengthWithin(string, minLength, maxLength)) {
                return string;
            }
        }
        return nextRandomString(length);
    }

    public static boolean isLengthWithin(String string, Integer minLength, Integer maxLength) {
        return (minLength == null || string.length() >= minLength) && (maxLength == null || string.length() <= maxLength);
    }

    /**
     * Generates a random string in different formats. The length is only indicative, as some formats ignore it.
     * @param length the wanted length for the string.
     * @return the generated string.
     */
    public String nextString(int length) {
        int p = nextInt(100);

        if (p < 50) {
            return nextWord(length);
        } else if (p < 60) {
            String dictionaryValue = nextGlobalDictionaryEntry(length);
            if (dictionaryValue == null) {
                return nextWord(length);
            } else {
                return dictionaryValue;
            }
        } else if (p < 70) {
            return nextPhrase(length);
        } else if (p < 72) {
            return nextPhoneNumber();
        } else if (p < 74) {
            return nextEmail();
        } else if (p < 76) {
            return nextDate();
        } else if (p < 78) {
            return nextTime();
        } else if (p < 80) {
            return nextUUID();
        } else if (p < 82) {
            return nextHex(length);
        } else if (p < 84) {
            return nextURI();
        } else if (p < 86) {
            return nextSSN();
        } else if (p < 88) {
            return nextNumeric();
        } else if (p < 90) {
            return nextBase64();
        } else if (p < 92) {
            return nextIBAN();
        } else if (p < 93) {
            return nextIPV4();
        } else if (p < 94) {
            return nextIPV6();
        } else if (p < 96) {
            return nextBlankString(length);
        }
        return nextRandomString(length);
    }

    /**
     * Generates a string of whitespace only: many frameworks read it as a missing value, if they do not reject it.
     * @param length the length of the string (0 = 1).
     * @return the generated string.
     */
    public String nextBlankString(int length) {
        return nextElement(BLANK_CHARACTERS).orElseThrow().repeat(Math.max(1, length));
    }

    /**
     * Generates a string of random characters with a random length.
     * @return the generated string.
     */
    public String nextRandomString() {
        return nextRandomString(nextLength(0, 127));
    }

    /**
     * Generates a random string within the given lengths
     * @param length length of the string
     * @return the generated string
     */
    public String nextRandomString(int length) {
        // Characters that are common in strings
        String commonChars = "1234567890qwertyuiopasdfghjklzxcvbnmQWERTYUIOPASDFGHJKLZXCVBNM";

        // Characters that are special, but not rare
        String specialChars = ".:,;-_#+*'\"?=/\\!$@&%€£<>";

        // Characters that are rare
        String rareChars = "àèìòùéç§°^|";

        // StringBuilder to which random characters are appended
        StringBuilder generatedString = new StringBuilder();

        String sourceString;
        for (int i = 0; i < length; i++) {
            int p = this.nextInt(1000);
            if (p < 955) {
                sourceString = commonChars;
            } else if (p < 992) {
                sourceString = specialChars;
            } else {
                sourceString = rareChars;
            }
            int index = this.nextInt(sourceString.length());

            generatedString.append(sourceString.charAt(index));
        }

        return generatedString.toString();
    }

    /**
     * Returns a random word.
     * @return the word.
     */
    public String nextWord() {
        return nextWord(nextLength(1, 19));
    }

    /**
     * Returns an English word of the given length
     * @param length length of the word (From 1 to 19 both inclusive)
     * @return the word
     */
    public String nextWord(int length) {
        if (length > 19 || length < 1) {
            return nextWord();
        }

        URL url = Resources.getResource("random_word/word" + length + ".txt");
        try {
            String text = Resources.toString(url, StandardCharsets.UTF_8);
            String[] list = text.split("\n");
            return list[nextInt(list.length)].replace("\r", "").replace("\n", "");
        } catch (IOException e) {
            e.printStackTrace();
            throw new RuntimeException();
        }
    }

    public String nextGlobalDictionaryEntry(int length) {
        Dictionary globalDictionary = Environment.getInstance().getGlobalResponseDictionary();
        Optional<DictionaryEntry> chosenEntry = nextElement(globalDictionary.getEntriesByValueLength(length));
        return chosenEntry.map(dictionaryEntry -> dictionaryEntry.getValue().toString()).orElse(null);
    }

    /**
     * Returns a random date (from 2000/01/01 inclusive to 2020/01/01 inclusive)
     * @return the date
     */
    public String nextDate() { return nextDate(LocalDate.of(2000, 1, 1),
            LocalDate.of(2020, 1, 1)); }

    /**
     * Returns a random date between min and max
     * @param min inclusive min date
     * @param max inclusive max date
     * @return the date
     */
    public String nextDate(LocalDate min, LocalDate max) {
        return nextDateTime(LocalDateTime.of(min, LocalTime.MIN), LocalDateTime.of(max, LocalTime.MIN),
                "yyyy/MM/dd");
    }

    /**
     * Returns a random date and time (from 2000/01/01 inclusive to 2022/01/02 inclusive)
     * @return the date
     */
    public String nextDateTime() {
        if (nextBoolean()) {
            return nextDateTime(LocalDateTime.of(2000, 1, 1, 0, 0, 0),
                    LocalDateTime.of(2022, 1, 1, 0, 0, 0));
        } else {
            // UNIX timestamp
            return String.valueOf(System.currentTimeMillis() + nextLong(-100000L, 100000L));
        }
    }

    /**
     * Returns a random date as required by the date format of OpenAPI (RFC 3339), e.g., 2018-10-14
     * @return the date
     */
    public String nextStandardDate() {
        return nextDateTime(LocalDateTime.of(2000, 1, 1, 0, 0, 0),
                LocalDateTime.of(2020, 1, 1, 0, 0, 0), "yyyy-MM-dd");
    }

    /**
     * Returns a random date and time as required by the date-time format of OpenAPI (RFC 3339), e.g.,
     * 2018-10-14T17:18:03Z
     * @return the date and time
     */
    public String nextStandardDateTime() {
        return nextDateTime(LocalDateTime.of(2000, 1, 1, 0, 0, 0),
                LocalDateTime.of(2022, 1, 1, 0, 0, 0), "yyyy-MM-dd'T'HH:mm:ss'Z'");
    }

    /**
     * Returns a random date in a format commonly used by APIs, other than the standard one
     * @return the date
     */
    public String nextDateInOtherFormat() {
        return nextDateTime(LocalDateTime.of(2000, 1, 1, 0, 0, 0), LocalDateTime.of(2020, 1, 1, 0, 0, 0),
                nextElement(OTHER_DATE_FORMATS).orElseThrow());
    }

    /**
     * Returns a random date and time in a format commonly used by APIs, other than the standard one
     * @return the date and time
     */
    public String nextDateTimeInOtherFormat() {

        // UNIX timestamp, in milliseconds or seconds
        if (nextInt(4) == 0) {
            long timestamp = System.currentTimeMillis() + nextLong(-100000L, 100000L);
            return String.valueOf(nextBoolean() ? timestamp : timestamp / 1000);
        }
        return nextDateTime(LocalDateTime.of(2000, 1, 1, 0, 0, 0), LocalDateTime.of(2022, 1, 1, 0, 0, 0),
                nextElement(OTHER_DATE_TIME_FORMATS).orElseThrow());
    }

    /**
     * Returns a random date and time between min and max
     * @param min inclusive min date and time
     * @param max inclusive min date and time
     * @return the date
     */
    public String nextDateTime(LocalDateTime min, LocalDateTime max) {
        return nextDateTime(min, max, "yyyy/MM/dd HH:mm:ss");
    }

    public String nextTime()
    {
        return nextTime(LocalTime.of(0, 0, 0), LocalTime.of(23, 59, 59));
    }
    public String nextTime(LocalTime min, LocalTime max)
    {
        return nextDateTime(LocalDateTime.of(2000, 1, 1, min.getHour(), min.getMinute(), min.getSecond()),
                LocalDateTime.of(2000, 1, 1, max.getHour(), max.getMinute(), max.getSecond()), "HH:mm:ss");
    }

    /**
     * Returns a random time as required by the time format of OpenAPI 3.1 (RFC 3339), e.g., 17:18:03Z
     * @return the time
     */
    public String nextStandardTime() {
        return nextTime() + "Z";
    }

    /**
     * Returns a random time without seconds, e.g., 17:18
     * @return the time
     */
    public String nextShortTime() {
        return nextTime().substring(0, 5);
    }

    /**
     * Returns a random duration in hours, minutes, and seconds, e.g., 00:01:30
     * @return the duration
     */
    public String nextTimeDuration() {
        return LocalTime.ofSecondOfDay(nextDurationSeconds()).format(DateTimeFormatter.ISO_LOCAL_TIME);
    }

    /**
     * Returns a random duration as required by the duration format of OpenAPI 3.1 (ISO 8601), e.g., PT1M30S
     * @return the duration
     */
    public String nextStandardDuration() {
        return Duration.ofSeconds(nextDurationSeconds()).toString();
    }

    /**
     * Generates a random duration, up to one minute, one hour, or 12 hours, with the same probability.
     * @return the number of seconds.
     */
    private int nextDurationSeconds() {
        int max = nextElement(List.of(60, 3600, 43200)).orElseThrow();
        return 1 + nextInt(max);
    }

    /**
     * Returns a random date between min and max with a specific format
     * @param min inclusive min date and time
     * @param max inclusive min date and time
     * @param format requested string format
     * @return string with the requested format
     */
    private String nextDateTime(LocalDateTime min, LocalDateTime max, String format) {
        DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern(format, Locale.ENGLISH);
        long seconds = nextLongInclusive(0, SECONDS.between(min, max));
        LocalDateTime randomDate = min.plusSeconds(seconds);
        return randomDate.format(dateTimeFormatter);
    }

    /**
     * Returns a random binary string
     * @return the random binary string
     */
    public String nextBinaryString() {
        return nextBinaryString(nextInt(1, 256));
    }

    /**
     * Returns a random binary string with a specific length.
     * @param length the length of the string.
     * @return the random binary string.
     */
    public String nextBinaryString(int length) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < length; i++) {
            if (nextInt(2) == 0) {
                s.append("1");
            }
            else {
                s.append("0");
            }
        }

        return s.toString();
    }

    /**
     * Returns a random base64 string.
     * @return the random string in base64.
     */
    public String nextBase64() {
        byte[] randomBytes = new byte[nextInt(1, 100)];
        nextBytes(randomBytes);
        return Base64.getUrlEncoder().encodeToString(randomBytes);
    }

    /**
     * Returns a UUID string.
     * @return the UUID string.
     */
    public String nextUUID() {
        byte[] bytes = new byte[16];
        nextBytes(bytes);
        bytes[6] = (byte) (bytes[6] & 0x0f | 0x40); // Version 4 (random)
        bytes[8] = (byte) (bytes[8] & 0x3f | 0x80); // Variant of RFC 9562
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong()).toString();
    }

    /**
     * Returns a random hex string
     * @return the hex string
     */
    public String nextHex() {
        return nextHex(32);
    }

    /**
     * Returns a random hex string with a specific length
     * @param length the length of the hex string
     * @return the hex string
     */
    public String nextHex(int length) {
        StringBuilder sb = new StringBuilder();
        while (sb.length() < length) {
            sb.append(Integer.toHexString(nextInt()));
        }
        sb.setLength(length);
        return sb.toString();
    }

    /**
     * Return a new random IBAN string
     * @return the IBAN string
     */
    public String nextIBAN() {
        return nextIBAN(nextElement(BbanStructure.supportedCountries()).orElseThrow());
    }

    /**
     * Returns a new random IBAN with the specified string
     * @param country the first two char of the country (example: IT)
     * @return the IBAN string
     */
    public String nextIBAN(CountryCode country) {

        // Same as Iban.random(), that does not accept a random generator
        StringBuilder bban = new StringBuilder();
        for (BbanStructureEntry entry : BbanStructure.forCountry(country).getEntries()) {
            String characters = switch (entry.getCharacterType()) {
                case n -> DIGITS;
                case a -> UPPERCASE_LETTERS;
                case c -> DIGITS + UPPERCASE_LETTERS;
            };
            for (int i = 0; i < entry.getLength(); i++) {
                bban.append(characters.charAt(nextInt(characters.length())));
            }
        }

        // Compute the check digits, and format the IBAN
        String checkDigit = IbanUtil.calculateCheckDigit(country.name() + "00" + bban);
        return Iban.valueOf(country.name() + checkDigit + bban).toFormattedString();
    }

    enum TypeSSN {        /**
         * xxx-xx-xxxx
         */
        First,        /**
         * xxxxxxxxx
         */
        Second,
        /**
         * xxx-xxxxxx
         */
        Third,
        /**
         * xxxxx-xxxx
         */
        Fourth
    }

    /**
     * Returns a new random Social Security Number
     * @return the SSN string
     */
    public String nextSSN()
    {
        return nextSSN(TypeSSN.values()[nextInt(4)]);
    }

    /**
     * Returns a new random Social Security Number with a specific format
     * @param typeSSN the format of the SSN
     * @return the SSN string
     */
    public String nextSSN(TypeSSN typeSSN)
    {
        switch (typeSSN.ordinal())
        {
            case 1:
                return nextSSNSecondFormat();
            case 2:
                return nextSSNThirdFormat();
            case 3:
                return nextSSNFourthFormat();
            default:
                return nextSSNFirstFormat();
        }
    }

    /**
     * First format of the SSN
     * @return the SSN String
     */
    private String nextSSNFirstFormat() {
        return nextNumeric(3) + "-" + nextNumeric(2) + "-" +
                nextNumeric(4);
    }

    public <E> Optional<E> nextElement(Collection<E> e) {
        if (e.isEmpty()) {
            return Optional.empty();
        }
        return e.stream().skip(nextInt(e.size())).findFirst();
    }

    // INFO: name changed to nextDoubl to avoid conflicts with Java 17+ method nextDouble
    public Double nextDoubl(Double min, Double max) {
        min = min != null ? min : -Double.MAX_VALUE;
        max = max != null ? max : Double.MAX_VALUE;
        if (min <= max) {
            if (min >= 0 || max <= 0) {
                return min + nextDouble() * (max - min);
            } else {
                return min + nextDouble() * Math.abs(min) + nextDouble() * Math.abs(max);
            }
        }
        return null;
    }

    // Has this name to avoid collisions
    public Float nextFloa(Float min, Float max) {
        min = min != null ? min : -Float.MAX_VALUE;
        max = max != null ? max : Float.MAX_VALUE;
        if (min <= max) {
            if (min >= 0 || max <= 0) {
                return min + nextFloat() * (max - min);
            } else {
                return min + nextFloat() * Math.abs(min) + nextFloat() * Math.abs(max);
            }
        }
        return null;
    }

    /**
     * Second format of the SSN
     * @return the SSN String
     */
    private String nextSSNSecondFormat() {
        return nextNumeric(9);
    }
    /**
     * Third format of the SSN
     * @return the SSN String
     */
    private String nextSSNThirdFormat() {
        return nextNumeric(3) + "-" + nextNumeric(6);
    }

    /**
     * Fourth format of the SSN
     * @return the SSN String
     */
    private String nextSSNFourthFormat() {
        return nextNumeric(5) + "-" + nextNumeric(4);
    }

    public String nextPhrase() {
        return nextPhrase(100);
    }

    public String nextPhrase(int length) {
        StringBuilder s = new StringBuilder();
        while (s.length() < length) {
            s.append(nextWord(nextIntBetweenInclusive(1, Math.min(length - s.length() + 1, 19)))).append(" ");
        }
        s.setLength(length);
        return s.toString();
    }

    public String nextLetterString() {
        return nextLetterString(10);
    }
    public String nextLetterString(int length) {
        String base = "qwertyuiopasdfghjklzxcvbnm";
        StringBuilder s = new StringBuilder();
        while (s.length() < length)
        {
            s.append(base.charAt(nextInt(0, base.length())));
        }
        return s.toString();
    }

    /**
     * Returns a string with base 10 numerical characters
     * @return the numeric string
     */
    public String nextNumeric()
    {
        return nextNumeric(10);
    }

    /**
     * Returns a string with base 10 numerical characters with the specified length
     * @param length the length of the string
     * @return the numeric string
     */
    public String nextNumeric(int length) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < length; i++)
        {
            s.append(nextInt(10));
        }
        return s.toString();
    }

    /**
     * Return a random phone number
     * @return the random phone number
     */
    public String nextPhoneNumber()
    {
        switch (nextIntBetweenInclusive(0, 5)) {
            default:
            case 0:
                return String.format("%04d", nextLength(0, 9999)) + nextNumeric(7);
            case 1:
                return String.format("%04d", nextLength(0, 9999)) + " " + nextNumeric(7);
            case 2:
                return "+" + nextIntBetweenInclusive(0, 9999) + " " + nextNumeric(11);
            case 3:
                return "+" + nextIntBetweenInclusive(0, 9999) + nextNumeric(11);
            case 4:
                return "(+" + nextIntBetweenInclusive(0, 9999) + ") " + nextNumeric(11);
            case 5:
                return "+" + nextIntBetweenInclusive(0, 9999) + "-" + nextNumeric(11);
        }
    }
    /**
     * Return a random email (example@site.com)
     * @return the random email
     */
    public String nextEmail()
    {
        String[] domain = new String[] {"gmail.com", "live.com", "outlook.com"};

        String email;
        if (nextIntBetweenInclusive(0, 100) < 80) {
            email = domain[nextInt(domain.length)];
        }
        else {
            email = nextDomain(true);
        }

        return nextLetterString(nextInt(1, 10)) + "@" + email;
    }

    public String nextURI() {
        StringBuilder str = new StringBuilder(nextProtocol() + "://" + nextDomain(true) + "/");

        for (int i = 0; i < nextInt(2); i++) {
            str.append(nextString(10)).append("/");
        }

        return str.toString();
    }

    public String nextIPV4() {
        return nextIntBetweenInclusive(0, 254) + "." +
                nextIntBetweenInclusive(0, 254) + "." +
                nextIntBetweenInclusive(0, 254) + "." +
                nextIntBetweenInclusive(0, 254);
    }
    /**
     * This method generates IPv6 addresses
     */
    public  String nextIPV6() {
        StringJoiner joiner = new StringJoiner(":");

        for (int i = 0; i < generateIPv6Address().length; i++) {
            joiner.add(generateIPv6Address()[i]);
        }

        return joiner.toString();
    }

    private final char[] scope = {'0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'};

    private String[] generateIPv6Address(){
        String[] randAddress = {"", "", "", "", "", "", "", ""};

        for (int i = 0; i < randAddress.length; i++) {
            for(int j = 0; j < 4; j++){
                randAddress[i] = randAddress[i] + scope[nextInt(0, 15 + 1)];
            }
        }

        return randAddress;
    }

    public String nextDomain(boolean topDomain) {
        String[] topDomainString = {"com", "it", "info", "ch", "de", "gov", "co.uk", "io", "me"};

        StringBuilder s = new StringBuilder(nextLetterString(nextInt(1, 10)));
        for (int i = 0; i < nextInt(2); i++) {
            s.append(".").append(nextLetterString(nextIntBetweenInclusive(1, 10)));
        }

        if (topDomain) {
            s.append(".").append(topDomainString[nextInt(topDomainString.length)]);
        }

        return s.toString();
    }

    public String nextProtocol() {
        return "http";
    }

    /**
     * Returns a random integer between min and max.
     * @param min minimum.
     * @param max maximum.
     * @return the random integer.
     */
    public Integer nextInt(Integer min, Integer max) {
        if (min <= max) {
            if (min >= 0 || max <= 0) {
                return min + (int) (nextDouble() * (max - min));
            } else {
                return min + (int) (nextDouble() * Math.abs(min)) + (int) (nextDouble() * Math.abs(max));
            }
        }
        return null;
    }

    /**
     * Returns a random integer between start (inclusive) and end (exclusive)
     * @param start from (inclusive)
     * @param end to (inclusive)
     * @return the random integer
     */
    public int nextIntBetweenInclusive(int start, int end) {
        return nextInt(start, end + 1);
    }

    /**
     * Returns a random long between min and max (inclusive).
     * @param min minimum value.
     * @param max maximum value.
     * @return the random long
     */
    public Long nextLong(Long min, Long max) {
        if (min <= max) {
            if (min >= 0 || max <= 0) {
                return min + (long) (nextDouble() * (max - min));
            } else {
                return min + (long) (nextDouble() * Math.abs(min)) + (long) (nextDouble() * Math.abs(max));
            }
        }
        return null;
    }

    /**
     * Returns a random long between start and end (both inclusive)
     * @param start from (inclusive)
     * @param end to (inclusive)
     * @return the random long
     */
    public long nextLongInclusive(long start, long end) {
        // Avoid the overflow of end + 1
        if (end == Long.MAX_VALUE) {
            return start == Long.MIN_VALUE ? nextLong() : nextLong(start - 1, end) + 1;
        }
        return nextLong(start, end + 1);
    }

    public double nextLatitude() {
        double nextDouble = nextDoubl(-90., 90.);

        // keeping 8 decimal digits
        return (long) (nextDouble * 100_000_000) / 100_000_000.0;
    }

    public double nextLongitude() {
        double nextDouble = nextDoubl(-180., 180.);

        // keeping 8 decimal digits
        return (long) (nextDouble * 100_000_000) / 100_000_000.0;
    }

    public String nextLocation() {
        return nextLatitude() + "," + nextLongitude();
    }
}
