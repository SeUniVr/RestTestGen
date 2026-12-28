package io.resttestgen.implementation.operationssorter;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.openapi.Operation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The random order only depends on the random generator of the environment, and contains each operation once.
 */
public class TestRandomOperationsSorter {

    @BeforeEach
    public void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("bigred"));
    }

    @Test
    public void testOrder() {
        List<Operation> order = order(1);
        assertEquals(order, order(1));
        assertEquals(new HashSet<>(Environment.getInstance().getOpenAPI().getOperations()), new HashSet<>(order));
        assertEquals(Environment.getInstance().getOpenAPI().getOperations().size(), order.size());

        Set<List<Operation>> orders = new HashSet<>();
        for (int seed = 0; seed < 20; seed++) {
            orders.add(order(seed));
        }
        assertTrue(orders.size() > 1);
    }

    private static List<Operation> order(long seed) {
        Environment.getInstance().getRandom().setSeed(seed);
        RandomOperationsSorter sorter = new RandomOperationsSorter();
        List<Operation> order = new ArrayList<>();
        while (!sorter.isEmpty()) {
            order.add(sorter.getFirst());
            sorter.removeFirst();
        }
        return order;
    }
}
