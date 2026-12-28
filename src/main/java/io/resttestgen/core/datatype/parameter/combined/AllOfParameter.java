package io.resttestgen.core.datatype.parameter.combined;

import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.leaves.GenericParameter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class AllOfParameter extends CombinedSchemaParameter {

    private static final Logger logger = LogManager.getLogger(AllOfParameter.class);

    public AllOfParameter(Map<String, Object> parameterMap, String name) {
        super(parameterMap, name);
        parametersSchemas.forEach(this::mergeAccessMode);
    }

    protected AllOfParameter(AllOfParameter other) {
        super(other);
    }

    /**
     * Creates the allOf of two parameters with the same name.
     */
    AllOfParameter(Parameter first, Parameter second) {
        super(first);
        setRequired(first.isRequired() || second.isRequired());
        addToParameterSchema(first.deepClone());
        addToParameterSchema(second.deepClone());
    }

    /**
     * Merges the schemas of the allOf, including those of nested allOfs. Schemas without a type (e.g., with a
     * description only) are ignored, unless there are no others.
     * @return the merged parameter.
     * @throws IllegalArgumentException if the schemas cannot be merged (e.g., a oneOf with an object).
     */
    @Override
    public Parameter merge() {
        List<Parameter> schemas = this.parametersSchemas.stream()
                .filter(schema -> !(schema instanceof GenericParameter)).collect(Collectors.toList());
        if (schemas.isEmpty()) {
            schemas = this.parametersSchemas;
        }

        Parameter merged = flatten(schemas.get(0));
        for (Parameter schema : schemas.subList(1, schemas.size())) {
            // Merging a oneOf or anyOf with another schema is not supported
            if (merged instanceof CombinedSchemaParameter) {
                throw new IllegalArgumentException("Cannot merge a " + merged.getClass() + " instance.");
            }
            schema = flatten(schema);
            merged = merged.merge(schema);
            schema.getExamples().forEach(merged::addExample);
        }

        return merged;
    }

    private static Parameter flatten(Parameter schema) {
        return schema instanceof AllOfParameter ? ((AllOfParameter) schema).merge() : schema;
    }

    @Override
    protected List<Parameter> getSchemasForExample(Object example) {
        return parametersSchemas;
    }

    @Override
    protected String getKeyFiledName() {
        return "allOf";
    }

    @Override
    // TODO: implement
    public boolean isObjectTypeCompliant(Object o) {
        return false;
    }

    @Override
    public AllOfParameter deepClone() {
        return new AllOfParameter(this);
    }
}
