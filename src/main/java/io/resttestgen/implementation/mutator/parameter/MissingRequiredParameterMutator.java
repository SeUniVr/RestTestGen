package io.resttestgen.implementation.mutator.parameter;

import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.testing.mutator.ParameterMutator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class MissingRequiredParameterMutator extends ParameterMutator {

    private static final Logger logger = LogManager.getLogger(MissingRequiredParameterMutator.class);

    /**
     * In order to be mutable, a parameter must be required, and its absence must not be allowed by an optional parent
     * @param parameter the parameter to check
     * @return true if the parameter is mutable, false otherwise
     */
    @Override
    public boolean isParameterMutable(Parameter parameter) {
        if (!parameter.isRequired()) {
            return false;
        }

        if (parameter instanceof LeafParameter && ((LeafParameter) parameter).getConcreteValue() == null) {
            return false;
        }
        return !isRemovedWithOptionalParent(parameter);
    }

    /**
     * Objects without values are not sent, so the request is still valid if an optional object is left without them.
     */
    private static boolean isRemovedWithOptionalParent(Parameter parameter) {

        // Go up from the parameter to the root, until an object is sent anyway
        Parameter child = parameter;
        while (child.getParent() instanceof ObjectParameter) {
            Parameter removed = child;
            ObjectParameter parent = (ObjectParameter) child.getParent();
            boolean isBody = parent.getParent() == null && parent.getLocation() == ParameterLocation.REQUEST_BODY;
            if (isBody || parent.getProperties().stream().anyMatch(p -> p != removed && hasValue(p))) {
                return false;
            }

            if (!parent.isRequired()) {
                return true;
            }

            child = parent;
        }

        return false;
    }

    private static boolean hasValue(Parameter parameter) {
        if (parameter instanceof ObjectParameter) {
            return ((ObjectParameter) parameter).getProperties().stream().anyMatch(MissingRequiredParameterMutator::hasValue);
        } else if (parameter instanceof ArrayParameter) {
            return ((ArrayParameter) parameter).getElements().stream().anyMatch(MissingRequiredParameterMutator::hasValue);
        }
        return parameter.getValue() != null;
    }

    /**
     * Removes the value from the mandatory parameter. The request manager will
     * @param parameter the parameter to mutate.
     * @return the leaf with mutated value.
     */
    @Override
    public Parameter mutate(Parameter parameter) {
        if (isParameterMutable(parameter)) {
            if (parameter instanceof LeafParameter) {
                ((LeafParameter) parameter).removeValue();
            }

            // FIXME: the following are non-reversible, because parameter are removed from operation. Find reversible way.
            else if (parameter instanceof ArrayParameter) {
                ((ArrayParameter) parameter).clearElements();
            } else {
                parameter.remove();
            }
        } else {
            logger.warn("Cannot apply mutation. This parameter is not mandatory.");
        }
        return parameter;
    }

    @Override
    public boolean isErrorMutator() {
        return true;
    }
}
