package io.resttestgen.implementation.operationssorter;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.operationdependencygraph.DependencyEdge;
import io.resttestgen.core.operationdependencygraph.OperationNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class TestGraphBasedOperationsSorter {

    // Static, because the sorter is refreshed by the constructor of the superclass
    private static final List<OperationNode> computedNodes = new ArrayList<>();

    private static class CountingSorter extends GraphBasedOperationsSorter {

        @Override
        int computeNumberOfUnsatisfiedParameters(OperationNode node) {
            computedNodes.add(node);
            return super.computeNumberOfUnsatisfiedParameters(node);
        }

        private List<Operation> getQueue() {
            return List.copyOf(queue);
        }
    }

    @Test
    public void testParametersComputedOncePerOperation() throws IOException {
        Environment environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("petstore"));
        CountingSorter sorter = new CountingSorter();
        computedNodes.clear();
        sorter.refresh();
        assertEquals(environment.getOpenAPI().getOperations().size(), computedNodes.size());
        assertEquals(computedNodes.size(), Set.copyOf(computedNodes).size());
    }

    @Test
    public void testOrder() throws IOException {
        for (String api : List.of("petstore", "bookstore")) {
            Environment environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile(api));
            CountingSorter sorter = new CountingSorter();
            Iterator<DependencyEdge> edges = environment.getOperationDependencyGraph().getGraph().edgeSet().iterator();
            Set<List<Operation>> orders = new HashSet<>();

            // The order changes while operations are attempted and tested, and dependencies are satisfied
            for (int i = 0; !sorter.isEmpty(); i++) {
                assertEquals(getExpectedOrder(environment, sorter), sorter.getQueue(), api);
                orders.add(sorter.getQueue());
                Operation operation = sorter.removeFirst();
                if (i % 3 == 0) {
                    environment.getOperationDependencyGraph().setOperationAsTested(operation);
                }
                for (int j = 0; j < 5 && edges.hasNext(); j++) {
                    edges.next().setAsSatisfied();
                }
            }
            assertTrue(orders.size() > 1, api);
        }
    }

    /**
     * @return operations sorted by testing attempts, then by method, and then by number of unsatisfied parameters,
     * that is computed at each comparison.
     */
    private static List<Operation> getExpectedOrder(Environment environment, GraphBasedOperationsSorter sorter) {
        return environment.getOperationDependencyGraph().getGraph().vertexSet().stream()
                .filter(n -> !n.isTested() && n.getTestingAttempts() < sorter.getMaximumAttempts())
                .sorted(Comparator.comparing(OperationNode::getTestingAttempts)
                        .thenComparing(n -> n.getOperation().getMethod())
                        .thenComparing(sorter::computeNumberOfUnsatisfiedParameters))
                .map(OperationNode::getOperation).toList();
    }
}
