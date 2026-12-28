package io.resttestgen.implementation.mutator;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.BooleanParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.leaves.StringParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.mutator.ParameterMutator;
import io.resttestgen.implementation.mutator.parameter.MissingRequiredParameterMutator;
import io.resttestgen.implementation.mutator.parameter.WrongTypeParameterMutator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Parameters are not mutated if the request would still be valid, except for path parameters.
 */
public class TestValidMutants {

    @BeforeAll
    public static void setUp() throws IOException {
        Starter.initEnvironment(ApiUnderTest.loadTestApiFromFile("mutators"));
    }

    @Test
    public void testWrongTypeInParameters() {
        assertMutable(Set.of("id", "number", "kind", "date", "code", "count", "flag"), new WrongTypeParameterMutator(),
                getOperation("parameters"));
    }

    /**
     * Strings in JSON have a type, those in forms do not.
     */
    @Test
    public void testWrongTypeInBodies() {
        assertMutable(Set.of("text", "date", "count"), new WrongTypeParameterMutator(), getOperation("json"));
        assertMutable(Set.of("date", "count"), new WrongTypeParameterMutator(), getOperation("form"));
        assertMutable(Set.of("date", "count", "inner"), new WrongTypeParameterMutator(), getOperation("multipart"));
    }

    @Test
    public void testTextIsNotNumberOrBoolean() {
        for (int i = 0; i < 3000; i++) {
            for (String name : Set.of("count", "flag")) {
                Parameter mutated = new WrongTypeParameterMutator().mutate(getLeaf(getOperation("parameters"), name));
                if (mutated instanceof StringParameter) {
                    String value = ((LeafParameter) mutated).getConcreteValue().toString();
                    assertFalse(value.isEmpty());
                    assertThrows(NumberFormatException.class, () -> Double.parseDouble(value), value);
                    assertFalse(value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false"), value);
                }
            }
        }
    }

    @Test
    public void testMissingInOptionalObjects() {

        // The city is the only value of the optional address, the code of the optional payment
        Operation operation = getOperation("orders");
        getLeaf(operation, "street").removeValue();
        assertMutable(Set.of("total", "name"), new MissingRequiredParameterMutator(), operation);

        // With another value, the address is sent without the city
        assertMutable(Set.of("total", "name", "city"), new MissingRequiredParameterMutator(), getOperation("orders"));
    }

    @Test
    public void testMissingInArrays() {
        Operation operation = getOperation("orders");
        ArrayParameter lines = (ArrayParameter) operation.getArrays().stream()
                .filter(a -> a.getName().toString().equals("lines")).findFirst().orElseThrow();
        lines.addReferenceElements(1);
        setValues(operation);

        // The element would be removed from the array
        assertMutable(Set.of("total", "name", "city"), new MissingRequiredParameterMutator(), operation);
    }

    private static void assertMutable(Set<String> expected, ParameterMutator mutator, Operation operation) {
        assertEquals(new TreeSet<>(expected), operation.getLeaves().stream().filter(mutator::isParameterMutable)
                .map(l -> l.getName().toString()).collect(Collectors.toCollection(TreeSet::new)));
    }

    /**
     * Sets a value to each parameter of the operation, and adds an element to the array of the query.
     * @return the operation with the values.
     */
    private static Operation getOperation(String id) {
        Operation operation = Environment.getInstance().getOpenAPI().getOperations().stream()
                .filter(o -> o.getOperationId().equals(id)).findFirst().orElseThrow().deepClone();
        operation.getArrays().stream().filter(a -> a.getName().toString().equals("list")).forEach(a -> a.addReferenceElements(1));
        setValues(operation);
        return operation;
    }

    private static void setValues(Operation operation) {
        for (LeafParameter leaf : operation.getLeaves()) {
            leaf.setValueManually(leaf instanceof NumberParameter ? (Object) 7 : leaf instanceof BooleanParameter ? (Object) true : "abc");
        }
    }

    private static LeafParameter getLeaf(Operation operation, String name) {
        return operation.getLeaves().stream().filter(l -> l.getName().toString().equals(name)).findFirst().orElseThrow();
    }
}
