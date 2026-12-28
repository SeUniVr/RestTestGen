package io.resttestgen.implementation.mutator;

import io.resttestgen.boot.ApiUnderTest;
import io.resttestgen.boot.Starter;
import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.HttpMethod;
import io.resttestgen.core.datatype.ParameterName;
import io.resttestgen.core.datatype.parameter.leaves.GenericParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProviderCachedFactory;
import io.resttestgen.implementation.mutator.operation.AddParameterOperationMutator;
import io.resttestgen.implementation.mutator.operation.HttpMethodOperationMutator;
import io.resttestgen.implementation.mutator.operation.RefillValueOperationMutator;
import io.resttestgen.implementation.mutator.operation.RemoveParameterOperationMutator;
import io.resttestgen.implementation.parametervalueprovider.ParameterValueProviderType;
import kotlin.Pair;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

public class OperationMutatorsTest {

    private static final Logger logger = LogManager.getLogger(OperationMutatorsTest.class);

    private static Environment environment;
    private static Operation postBookOperation;

    @BeforeAll
    public static void setUp() throws IOException {
        environment = Starter.initEnvironment(ApiUnderTest.loadApiFromFile("bookstore"));
        postBookOperation = environment.getOpenAPI().getOperations().stream()
                .filter(o -> o.getMethod().equals(HttpMethod.POST))
                .findFirst().get().deepClone();
        LeafParameter parameter = postBookOperation.getLeaves().stream().findFirst().get();
        parameter.setValueWithProvider(ParameterValueProviderCachedFactory.getParameterValueProvider(ParameterValueProviderType.RANDOM));
        parameter.setRequired(false);
    }

    @Test
    public void testAddParameterMutator() {
        AddParameterOperationMutator addParameterOperationMutator = new AddParameterOperationMutator();
        Operation mutatedOperation = addParameterOperationMutator.mutate(postBookOperation);

        long originalParametersCount = postBookOperation.getLeaves().stream().filter(LeafParameter::hasValue).count();
        long mutatedParametersCount = mutatedOperation.getLeaves().stream().filter(LeafParameter::hasValue).count();

        Assertions.assertEquals(originalParametersCount + 1, mutatedParametersCount);
    }

    @Test
    public void testRemoveParameterMutator() {
        RemoveParameterOperationMutator removeParameterOperationMutator = new RemoveParameterOperationMutator();
        Operation mutatedOperation = removeParameterOperationMutator.mutate(postBookOperation);

        long originalParametersCount = postBookOperation.getLeaves().stream().filter(LeafParameter::hasValue).count();
        long mutatedParametersCount = mutatedOperation.getLeaves().stream().filter(LeafParameter::hasValue).count();

        Assertions.assertEquals(originalParametersCount - 1, mutatedParametersCount);
    }

    @Test
    public void testHttpMethodMutator() {
        HttpMethodOperationMutator httpMethodOperationMutator = new HttpMethodOperationMutator();
        Operation mutatedOperation = httpMethodOperationMutator.mutate(postBookOperation);

        HttpMethod original = postBookOperation.getMethod();
        HttpMethod mutated = mutatedOperation.getMethod();

        Assertions.assertNotEquals(original, mutated);
    }

    @Test
    public void testRefillValueMutator() {
        RefillValueOperationMutator refillValueOperationMutator = new RefillValueOperationMutator();
        Operation mutatedOperation = refillValueOperationMutator.mutate(postBookOperation);

        String originalStringValue = postBookOperation.getLeaves().stream().filter(LeafParameter::hasValue).findFirst().get().getConcreteValue().toString();
        String mutatedStringValue = mutatedOperation.getLeaves().stream().filter(LeafParameter::hasValue).findFirst().get().getConcreteValue().toString();

        Assertions.assertNotEquals(originalStringValue, mutatedStringValue);
    }

    @Test
    public void testRefillValueMutatorWithNullValues() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        ParameterValueProvider provider = new ParameterValueProvider() {
            @Override
            public Pair<ParameterValueProvider, Object> provideValueFor(LeafParameter leafParameter) {
                return new Pair<>(this, calls.getAndIncrement() == 0 ? "previous" : null);
            }
        };

        // A parameter without type accepts null, that is not a new value to try
        GenericParameter parameter = new GenericParameter(Collections.emptyMap(), "data");
        Operation operation = postBookOperation.deepClone();
        operation.getLeaves().forEach(LeafParameter::removeValue);
        ObjectParameter body = new ObjectParameter();
        body.setName(new ParameterName(""));
        body.addChild(parameter);
        operation.setRequestBody(body);
        LeafParameter added = operation.getLeaves().stream().filter(l -> l.getName().toString().equals("data")).findFirst().get();
        added.setValueWithProvider(provider);

        for (int i = 0; i < 100; i++) {
            LeafParameter refilled = new RefillValueOperationMutator().mutate(operation).getLeaves().stream()
                    .filter(l -> l.getName().toString().equals("data")).findFirst().get();
            Assertions.assertNotNull(refilled.getConcreteValue());
            Assertions.assertNotNull(refilled.getValueSource());

            // The new value can also come from other providers
            if (refilled.getValueSource() == provider) {
                Assertions.assertEquals("previous", refilled.getConcreteValue());
            }
        }
        Assertions.assertTrue(calls.get() > 1);
    }
}
