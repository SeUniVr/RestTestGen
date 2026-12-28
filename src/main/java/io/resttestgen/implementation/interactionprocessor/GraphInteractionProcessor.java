package io.resttestgen.implementation.interactionprocessor;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.NormalizedParameterName;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.operationdependencygraph.DependencyEdge;
import io.resttestgen.core.operationdependencygraph.OperationDependencyGraph;
import io.resttestgen.core.testing.InteractionProcessor;
import io.resttestgen.core.testing.TestInteraction;
import io.resttestgen.core.testing.TestStatus;

import java.util.Set;
import java.util.stream.Collectors;

import static io.resttestgen.core.datatype.parameter.ParameterUtils.getLeaves;

public class GraphInteractionProcessor extends InteractionProcessor {

    final OperationDependencyGraph operationDependencyGraph = Environment.getInstance().getOperationDependencyGraph();

    @Override
    public boolean canProcess(TestInteraction testInteraction) {
        return testInteraction.getTestStatus() == TestStatus.EXECUTED && testInteraction.getResponseStatusCode().isSuccessful();
    }

    @Override
    public void process(TestInteraction testInteraction) {

        operationDependencyGraph.setOperationAsTested(testInteraction.getFuzzedOperation());

        StructuredParameter responseBody = testInteraction.getFuzzedOperation().getResponseBody();

        // If the response body is still null, terminate the processing of the response
        if (responseBody == null) {
            return;
        }

        // Satisfy the edges with the name of a leaf, visiting them only once as they can be many
        Set<NormalizedParameterName> leafNames = getLeaves(responseBody).stream().map(LeafParameter::getNormalizedName)
                .collect(Collectors.toSet());
        operationDependencyGraph.getGraph().edgeSet().stream()
                .filter(edge -> leafNames.contains(edge.getNormalizedName()))
                .forEach(DependencyEdge::setAsSatisfied);
    }
}
