package io.resttestgen.boot;

import org.junit.jupiter.api.Test;

import java.io.FileNotFoundException;

import static org.junit.jupiter.api.Assertions.*;

public class TestApiNotFound {

    @Test
    public void testApiNotFound() {
        String message = assertThrows(FileNotFoundException.class, () -> ApiUnderTest.loadApiFromFile("missing")).getMessage();
        assertTrue(message.startsWith("API 'missing' not found."), message);
        assertTrue(message.endsWith("missing"), message);
        assertThrows(InvalidConfigurationException.class, () -> ApiUnderTest.loadApiFromFile("../missing"));
    }
}
