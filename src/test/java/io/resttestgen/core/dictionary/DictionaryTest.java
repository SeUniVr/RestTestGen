package io.resttestgen.core.dictionary;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.openapi.Operation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DictionaryTest {

    private Dictionary dictionary;

    @BeforeAll
    public static void setUpEnvironment() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadApiFromFile("bookstore"));
    }

    @BeforeEach
    public void setUp() {
        dictionary = new Dictionary();
    }

    @Test
    public void addAndGetEntryTest() {
        DictionaryEntry entry = new DictionaryEntry(getBookId(999));
        dictionary.addEntry(entry);
        assertEquals(999, entry.getValue());
        assertEquals(List.of(entry), dictionary.getEntriesByParameterName(new ParameterName("bookId"), ParameterType.INTEGER));
        assertEquals(List.of(entry), dictionary.getEntriesByNormalizedParameterName(entry.getNormalizedParameterName(), ParameterType.INTEGER));
        assertEquals(List.of(entry), dictionary.getEntriesByValueLength(3));

        assertTrue(dictionary.getEntriesByParameterName(new ParameterName("title"), ParameterType.INTEGER).isEmpty());
        assertTrue(dictionary.getEntriesByParameterName(new ParameterName("bookId"), ParameterType.STRING).isEmpty());
        assertTrue(dictionary.getEntriesByValueLength(4).isEmpty());
    }

    /**
     * The same value is stored once, with the last source.
     */
    @Test
    public void addSameValueTest() {
        LeafParameter lastSource = getBookId(1);
        dictionary.addEntry(new DictionaryEntry(getBookId(1)));
        dictionary.addEntry(new DictionaryEntry(getBookId(2)));
        dictionary.addEntry(new DictionaryEntry(lastSource));
        List<DictionaryEntry> entries = dictionary.getEntriesByParameterName(new ParameterName("bookId"), ParameterType.INTEGER);
        assertEquals(2, entries.size());
        assertSame(lastSource, entries.get(0).getSource());

        dictionary.clear();
        assertTrue(dictionary.getEntriesByParameterName(new ParameterName("bookId"), ParameterType.INTEGER).isEmpty());
    }

    @Test
    public void parameterWithoutValueTest() {
        assertThrows(RuntimeException.class, () -> new DictionaryEntry(getBookId(null)));
    }

    private static LeafParameter getBookId(Integer value) {
        Operation operation = Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals("getBookById")).findFirst().orElseThrow().deepClone();
        LeafParameter bookId = (LeafParameter) operation.getPathParameters().iterator().next();
        if (value != null) {
            bookId.setValueManually(value);
        }
        return bookId;
    }
}
