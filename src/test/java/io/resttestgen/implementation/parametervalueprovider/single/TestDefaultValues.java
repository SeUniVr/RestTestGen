package io.resttestgen.implementation.parametervalueprovider.single;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.testing.parametervalueprovider.ValueNotAvailableException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The default values can also be those of the parameters with the same name.
 */
public class TestDefaultValues {

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("defaults"));
    }

    @Test
    public void testSelf() throws ValueNotAvailableException {
        DefaultParameterValueProvider provider = new DefaultParameterValueProvider();
        assertEquals(10, ((Number) provider.provideValueFor(get("/a", "limit")).getSecond()).intValue());
        assertEquals(0, provider.countAvailableValuesFor(get("/e", "limit")));
    }

    @Test
    public void testSameName() throws ValueNotAvailableException {
        DefaultParameterValueProvider sameName = new DefaultParameterValueProvider();
        sameName.setSameNameValueSourceClass();
        DefaultParameterValueProvider sameNormalizedName = new DefaultParameterValueProvider();
        sameNormalizedName.setSameNormalizedNameValueSourceClass();
        for (DefaultParameterValueProvider provider : List.of(sameName, sameNormalizedName)) {
            for (boolean strict : new boolean[]{false, true}) {
                provider.setStrict(strict);
                assertEquals(3, provider.countAvailableValuesFor(get("/e", "limit")));
                Set<Integer> values = new HashSet<>();
                for (int i = 0; i < 200; i++) {
                    values.add(((Number) provider.provideValueFor(get("/e", "limit")).getSecond()).intValue());
                }
                assertEquals(Set.of(10, 20, 50), values);
                assertEquals(0, provider.countAvailableValuesFor(get("/a", "other")));
                assertThrows(ValueNotAvailableException.class, () -> provider.provideValueFor(get("/a", "other")));
            }
        }
    }

    private static LeafParameter get(String path, String name) {
        return Environment.getInstance().getOpenAPI().getOperations().stream().filter(o -> o.getEndpoint().equals(path))
                .flatMap(o -> o.getLeaves().stream()).filter(l -> l.getName().toString().equals(name)).findFirst().orElseThrow();
    }
}
