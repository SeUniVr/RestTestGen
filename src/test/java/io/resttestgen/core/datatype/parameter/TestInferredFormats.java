package io.resttestgen.core.datatype.parameter;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterTypeFormat;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Formats inferred for parameters that do not define one.
 */
public class TestInferredFormats {

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("combined-properties"));
    }

    @Test
    public void testNamesWithTime() {
        for (String name : List.of("startTime", "timestamp")) {
            assertEquals(Set.of(ParameterTypeFormat.TIME, ParameterTypeFormat.DATE_TIME), inferFormats(
                    () -> new StringParameter(new HashMap<>(Map.of("type", "string")), name).inferFormat()));
        }
    }

    @Test
    public void testNumbersWithoutFormat() {
        assertEquals(Set.of(ParameterTypeFormat.INT32, ParameterTypeFormat.INT64, ParameterTypeFormat.FLOAT,
                ParameterTypeFormat.DOUBLE), inferFormats(
                        () -> new NumberParameter(new HashMap<>(Map.of("type", "number")), "price").getOrInferFormat()));
    }

    private static Set<ParameterTypeFormat> inferFormats(Supplier<ParameterTypeFormat> inference) {
        Set<ParameterTypeFormat> formats = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            formats.add(inference.get());
        }
        return formats;
    }
}
