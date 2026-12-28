package io.resttestgen.core.helper;

import org.iban4j.CountryCode;
import org.iban4j.IbanFormat;
import org.iban4j.IbanUtil;
import org.iban4j.bban.BbanStructure;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.UUID;

public class TestExtendedRandom {

    ExtendedRandom random = new ExtendedRandom();

    @Test
    public void testStringGeneration() {
        for (int i = 0; i < 100; i++) {
            Assertions.assertEquals(i, random.nextRandomString(i).length());
        }
    }

    @Test
    public void testBlankStrings() {
        for (int i = 0; i < 100; i++) {
            String blank = random.nextBlankString(i);
            Assertions.assertTrue(blank.isBlank());
            Assertions.assertEquals(Math.max(1, i), blank.length());
        }

        // About 2% of the strings
        int blanks = 0;
        for (int i = 0; i < 10000; i++) {
            String string = random.nextString(1, 10);
            blanks += string.isBlank() ? 1 : 0;
        }
        Assertions.assertTrue(blanks > 100 && blanks < 400, blanks + " blank strings");
    }

    @Test
    public void testLengthGeneration() {
        for (int i = 0; i < 10000; i++) {
            int length = random.nextLength(1, 40);
            Assertions.assertTrue(length >= 1 && length <= 40, "Length: " + length);
            Assertions.assertTrue(random.nextLength(null, null) >= 0);
            Assertions.assertTrue(random.nextLength(5, 3) >= 5);
        }
    }

    @Test
    public void testShortLengthGeneration() {
        for (int i = 0; i < 10000; i++) {
            int length = random.nextShortLength(1, 5);
            Assertions.assertTrue(length >= 1 && length <= 5, "Length: " + length);
            Assertions.assertTrue(random.nextShortLength(null, null) >= 0);
            Assertions.assertTrue(random.nextShortLength(5, 3) >= 5);
        }
    }

    @Test
    public void testWord() {
        for (int i = 1; i < 10; i++) {
            String string = random.nextWord(i);
            Assertions.assertEquals(string.length(), i);
        }
    }

    @Test
    public void testDate() {
        for (int i = 0; i < 1000; i++) {
            String value = random.nextDate();
            Assertions.assertTrue(value.matches("20[0-2]\\d/[01]\\d/[0-3]\\d"), value);
        }
    }

    @Test
    public void testDateTime() {
        for (int i = 0; i < 1000; i++) {
            String value = random.nextDateTime();
            Assertions.assertTrue(value.matches("20[0-2]\\d/[01]\\d/[0-3]\\d [0-2]\\d:[0-5]\\d:[0-5]\\d|\\d{13}"), value);
        }
    }

    @Test
    public void testBinaryString() {
        for (int i = 1; i < 10; i++) {
            String string = random.nextBinaryString(i);
            Assertions.assertEquals(string.length(), i);
        }
    }

    @Test
    public void testBase64() {
        for (int i = 0; i < 1000; i++) {
            Assertions.assertTrue(Base64.getUrlDecoder().decode(random.nextBase64()).length > 0);
        }
    }

    @Test
    public void testUUID() {
        for (int i = 0; i < 1000; i++) {
            String value = random.nextUUID();
            Assertions.assertTrue(value.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"), value);
        }
    }

    @Test
    public void testHash() {
        for (int i = 0; i < 10; i++) {
            String string = random.nextHex(i);
            Assertions.assertEquals(string.length(), i);
        }
    }

    @Test
    public void testIBAN() {
        for (int i = 0; i < 1000; i++) {
            String iban = random.nextIBAN();
            Assertions.assertDoesNotThrow(() -> IbanUtil.validate(iban, IbanFormat.Default), iban);
        }
    }

    @Test
    public void testSSN() {
        for (int i = 0; i < 1000; i++) {
            String value = random.nextSSN();
            Assertions.assertTrue(value.matches("\\d{3}-\\d{2}-\\d{4}|\\d{9}|\\d{3}-\\d{6}|\\d{5}-\\d{4}"), value);
        }
    }

    @Test
    public void testNextLetterString() {
        for (int i = 1; i < 10; i++) {
            String s = random.nextLetterString(i);
            Assertions.assertEquals(s.length(), i);
        }
    }

    @Test
    public void testPhrase() {
        for (int i = 100; i < 150; i++) {
            String s = random.nextPhrase(i);
            Assertions.assertEquals(s.length(), i);
        }
    }

    @Test
    public void testNumericString() {
        for (int i = 1; i < 10; i++) {
            String string = random.nextNumeric(i);
            Assertions.assertEquals(string.length(), i);
        }
    }

    @Test
    public void testIntBetween() {
        for (int i = 1; i < 10000; i++) {
            int number = random.nextInt(0, i);
            Assertions.assertTrue(number >= 0 && number < i);
        }
    }

    @Test
    public void testIntBetweenInclusive() {
        for (int i = 1; i < 10000; i++) {
            int number = random.nextIntBetweenInclusive(0, i);
            Assertions.assertTrue(number >= 0 && number <= i);
        }
    }

    @Test
    public void testLong() {
        for (long i = 1; i < 10000; i++) {
            long number = random.nextLong(0L, i);
            Assertions.assertTrue(number >= 0 && number < i);
        }
    }

    @Test
    public void testLongInclusive() {
        for (int i = 1; i < 10000; i++) {
            long number = random.nextLongInclusive(0, i);
            Assertions.assertTrue(number >= 0 && number <= i);
        }
    }

    @Test
    public void testLocation() {
        int farLocations = 0;
        for (int i = 0; i < 1000; i++) {
            String[] location = random.nextLocation().split(",");
            double latitude = Double.parseDouble(location[0]);
            double longitude = Double.parseDouble(location[1]);
            Assertions.assertTrue(Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180);
            if (Math.abs(latitude) > 45 && Math.abs(longitude) > 90) {
                farLocations++;
            }
        }

        // Values close to 0 are more likely: about 1/16 of the locations is in the outer half of both ranges
        Assertions.assertTrue(farLocations > 20, "Locations: " + farLocations);
    }

    @Test
    public void testSameSeed() {
        ExtendedRandom first = new ExtendedRandom();
        ExtendedRandom second = new ExtendedRandom();
        first.setSeed(42);
        second.setSeed(42);
        for (int i = 0; i < 100; i++) {
            String uuid = first.nextUUID();
            Assertions.assertEquals(uuid, second.nextUUID());
            Assertions.assertEquals(4, UUID.fromString(uuid).version());
            Assertions.assertEquals(2, UUID.fromString(uuid).variant());
            Assertions.assertEquals(first.nextIBAN(), second.nextIBAN());
        }
    }

    @Test
    public void testIBANOfEachCountry() {
        for (CountryCode country : BbanStructure.supportedCountries()) {
            String iban = random.nextIBAN(country);
            Assertions.assertTrue(iban.startsWith(country.name()), iban);
            Assertions.assertDoesNotThrow(() -> IbanUtil.validate(iban, IbanFormat.Default), iban);
        }
    }
}
