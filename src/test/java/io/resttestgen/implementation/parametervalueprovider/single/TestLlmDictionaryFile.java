package io.resttestgen.implementation.parametervalueprovider.single;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The dictionary of the LLM is read if present, and not created if there are no values to store.
 */
public class TestLlmDictionaryFile {

    private Environment environment;
    private Path dictionary;

    @BeforeEach
    public void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("values-in-description"));
        dictionary = environment.getApiUnderTest().getDir().toPath().resolve("dictionaries/llm.json");
        tearDown();
    }

    @AfterEach
    public void tearDown() throws IOException {
        Files.deleteIfExists(dictionary);
        Files.deleteIfExists(dictionary.getParent());
    }

    @Test
    public void testMissingDictionary() {
        assertTrue(new LlmParameterValueProvider().collectValuesFor(leaf()).isEmpty());
        assertFalse(Files.exists(dictionary.getParent()));
    }

    @Test
    public void testExistingDictionary() throws IOException {
        Files.createDirectories(dictionary.getParent());
        Files.writeString(dictionary, "{\"" + leaf().getOperation() + "\": {\"" + leaf().getName() + "\": [\"a\", \"b\"]}}");
        assertEquals(List.of("a", "b"), List.copyOf(new LlmParameterValueProvider().collectValuesFor(leaf())));
    }

    private LeafParameter leaf() {
        return environment.getOpenAPI().getOperations().iterator().next().getLeaves().stream()
                .filter(leaf -> leaf.getName().toString().equals("noValues")).findFirst().orElseThrow();
    }
}
