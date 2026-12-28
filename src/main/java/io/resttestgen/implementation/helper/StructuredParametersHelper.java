package io.resttestgen.implementation.helper;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.ParameterUtils;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.datatype.parameter.structured.StructuredParameter;
import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.parametervalueprovider.ParameterValueProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Makes the arrays and objects of a request valid: required ones are not left empty, because empty arrays and objects
 * are removed when building the request, and arrays comply with minItems, maxItems and uniqueItems.
 */
public class StructuredParametersHelper {

    private static final int MAX_ATTEMPTS_FOR_UNIQUE_ITEMS = 100;

    /**
     * Adjusts the size chosen for an array to its constraints. Only optional and read-only arrays can be left empty.
     * @param array the array to populate.
     * @param size the chosen size.
     * @return the closest valid size.
     */
    public static int getValidSize(ArrayParameter array, int size) {

        if (array.isExcludedFromRequests()) {
            return 0;
        }

        // Optional arrays can be empty
        boolean isElement = array.getParent() instanceof ArrayParameter;
        if (size == 0 && !array.isRequired() && !isElement) {
            return 0;
        }

        // Apply minItems and maxItems
        int validSize = Math.max(size, array.getMinItems() == null ? 1 : Math.max(1, array.getMinItems()));
        return array.getMaxItems() == null ? validSize : Math.min(validSize, Math.max(0, array.getMaxItems()));
    }

    /**
     * To be called when arrays are populated and leaves have a value. Gives a value to an optional property of the
     * required objects that would be empty, and replaces the duplicates in arrays with unique items.
     * @param operation the operation to complete, that must be editable.
     * @param provider the provider of the additional values.
     */
    public static void complete(Operation operation, ParameterValueProvider provider) {

        // Get all the parameters of the request
        List<Parameter> parameters = new LinkedList<>(operation.getHeaderParameters());
        parameters.addAll(operation.getPathParameters());
        parameters.addAll(operation.getQueryParameters());
        parameters.addAll(operation.getCookieParameters());
        if (operation.getRequestBody() != null) {
            parameters.add(operation.getRequestBody());

            // Optional bodies are sent also if empty, so their required properties are always needed
            if (operation.getRequestBody() instanceof ObjectParameter) {
                parameters.addAll(((ObjectParameter) operation.getRequestBody()).getProperties());
            }
        }

        // Fill the empty objects
        for (Parameter parameter : parameters) {
            fillObjects(parameter, parameter.isRequired(), provider);
        }

        // Replace the duplicates in arrays with unique items
        operation.getArrays().stream().filter(ArrayParameter::isUniqueItems)
                .forEach(array -> removeDuplicates(array, provider));
    }

    /**
     * Fills the empty objects in the given parameter.
     * @param mustBeSent true if the parameter itself cannot be left empty.
     */
    private static void fillObjects(Parameter parameter, boolean mustBeSent, ParameterValueProvider provider) {

        if (!(parameter instanceof StructuredParameter) || parameter.isExcludedFromRequests() || (!mustBeSent && !isSent(parameter))) {
            return;
        }

        // The number of elements is already decided, so none of them can be lost
        if (parameter instanceof ArrayParameter) {
            ((ArrayParameter) parameter).getElements().forEach(element -> fillObjects(element, true, provider));
            return;
        }

        // Fill the objects in the properties
        List<Parameter> properties = ((ObjectParameter) parameter).getProperties();
        properties.forEach(property -> fillObjects(property, property.isRequired(), provider));

        // Optional properties in random order, the simple ones first
        List<Parameter> candidates = new ArrayList<>(properties);
        candidates.removeIf(Parameter::isExcludedFromRequests);
        Collections.shuffle(candidates, Environment.getInstance().getRandom());
        candidates.sort((a, b) -> Boolean.compare(a instanceof StructuredParameter, b instanceof StructuredParameter));

        // Set a value to the properties until the object is not empty
        for (Parameter candidate : candidates) {
            if (isSent(parameter)) {
                return;
            }
            if (candidate instanceof LeafParameter) {
                ((LeafParameter) candidate).setValueWithProvider(provider);
            } else if (candidate instanceof ObjectParameter) {
                fillObjects(candidate, true, provider);
            }
        }

        // If no property can have a value, send the empty object
        if (!isSent(parameter)) {
            ((ObjectParameter) parameter).setKeepIfEmpty(true);
        }
    }

    /**
     * Replaces the duplicates in the given array. Those without an alternative are removed, unless needed for minItems.
     */
    private static void removeDuplicates(ArrayParameter array, ParameterValueProvider provider) {

        Set<String> values = new HashSet<>();
        List<Parameter> uniqueElements = new LinkedList<>();
        List<Parameter> duplicates = new LinkedList<>();

        // Try to replace duplicates with new values
        for (Parameter element : array.getElements()) {
            boolean isUnique = values.add(getContent(element));
            for (int i = 0; !isUnique && i < MAX_ATTEMPTS_FOR_UNIQUE_ITEMS; i++) {
                ParameterUtils.getLeaves(element).stream().filter(leaf -> leaf.getValue() != null)
                        .forEach(leaf -> replaceValue(leaf, provider));
                isUnique = values.add(getContent(element));
            }
            if (isUnique) {
                uniqueElements.add(element);
            } else {
                duplicates.add(element);
            }
        }

        // Keep the duplicates needed to reach the minimum number of items
        int minItems = array.getMinItems() == null ? 0 : array.getMinItems();
        while (uniqueElements.size() < minItems && !duplicates.isEmpty()) {
            uniqueElements.add(duplicates.remove(0));
        }

        // Elements of the same array are equal to each other, so they cannot be removed one by one
        if (!duplicates.isEmpty()) {
            array.clearElements();
            uniqueElements.forEach(array::addElement);
        }
    }

    private static void replaceValue(LeafParameter leaf, ParameterValueProvider provider) {
        leaf.setValueWithProvider(provider);

        // Providers can give values out of the enum, that would always be unique
        if (!leaf.getEnumValues().isEmpty() && !leaf.getEnumValues().contains(leaf.getConcreteValue())) {
            Environment.getInstance().getRandom().nextElement(leaf.getEnumValues()).ifPresent(leaf::setValueManually);
        }
    }

    /**
     * Checks if the parameter is kept when building the request.
     * @return true if the parameter is sent, false if it is removed.
     */
    private static boolean isSent(Parameter parameter) {

        if (parameter instanceof StructuredParameter && ((StructuredParameter) parameter).isKeepIfEmpty()) {
            return true;
        }

        // Arrays and objects are sent if any of their children is
        if (parameter instanceof ArrayParameter) {
            return ((ArrayParameter) parameter).getElements().stream().anyMatch(StructuredParametersHelper::isSent);
        }
        if (parameter instanceof ObjectParameter) {
            return ((ObjectParameter) parameter).getProperties().stream().anyMatch(StructuredParametersHelper::isSent);
        }
        return parameter instanceof LeafParameter ? parameter.getValue() != null : parameter.hasValue();
    }

    /**
     * Returns the content of the parameter as it is sent.
     * @return the content of the parameter.
     */
    private static String getContent(Parameter parameter) {

        if (parameter instanceof StructuredParameter) {
            StructuredParameter copy = ((StructuredParameter) parameter).deepClone();
            copy.removeUninitializedParameters();
            return copy.getJsonString();
        }
        return parameter instanceof LeafParameter ?
                String.valueOf(((LeafParameter) parameter).getConcreteValue()) : parameter.toString();
    }
}
