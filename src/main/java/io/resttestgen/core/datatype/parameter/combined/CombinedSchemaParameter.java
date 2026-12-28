package io.resttestgen.core.datatype.parameter.combined;

import io.resttestgen.core.Environment;
import io.resttestgen.core.datatype.parameter.*;
import io.resttestgen.core.datatype.parameter.attributes.ParameterStyle;
import io.resttestgen.core.datatype.parameter.attributes.ParameterType;
import io.resttestgen.core.datatype.parameter.exceptions.ParameterCreationException;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.leaves.NullParameter;
import io.resttestgen.core.datatype.parameter.leaves.NumberParameter;
import io.resttestgen.core.datatype.parameter.structured.ArrayParameter;
import io.resttestgen.core.datatype.parameter.structured.ObjectParameter;
import io.resttestgen.core.datatype.parameter.visitor.Visitor;
import io.resttestgen.core.openapi.EditReadOnlyOperationException;
import io.resttestgen.core.openapi.OpenApiParser;
import io.resttestgen.core.openapi.Operation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;
import java.util.stream.Collectors;

public abstract class CombinedSchemaParameter extends Parameter {

    protected final List<Parameter> parametersSchemas;
    protected Parameter outputParameterSchema;
    protected final List<Parameter> properties;

    private static final Logger logger = LogManager.getLogger(CombinedSchemaParameter.class);

    public CombinedSchemaParameter(Map<String, Object> parameterMap, String name) {
        super(parameterMap, name);

        this.parametersSchemas = new LinkedList<>();
        this.properties = new LinkedList<>();

        setupFields(parameterMap);
        readExamples(parameterMap).forEach(this::addExample);
    }

    protected CombinedSchemaParameter(Parameter other) {
        super(other);

        this.parametersSchemas = new LinkedList<>();
        this.properties = new LinkedList<>();
    }

    protected CombinedSchemaParameter(CombinedSchemaParameter other) {
        super(other);

        this.parametersSchemas = new LinkedList<>();
        other.parametersSchemas.forEach(ps -> addToParameterSchema(ps.deepClone()));
        if (other.outputParameterSchema != null ) {
            this.outputParameterSchema = other.outputParameterSchema.deepClone();
        }
        this.properties = new LinkedList<>();
        other.properties.forEach(p -> this.properties.add(p.deepClone()));
    }

    /**
     * Passes the example to the schemas it is compatible with or, if none, to those it can be cast to.
     */
    @Override
    protected boolean storeExample(Object example) {

        // The schemas do not exist yet when called by the constructor of the superclass
        if (parametersSchemas == null || example == null) {
            return false;
        }

        List<Parameter> schemas = getSchemasForExample(example);
        schemas.forEach(schema -> schema.addExample(example));
        return !schemas.isEmpty();
    }

    protected List<Parameter> getSchemasForExample(Object example) {
        List<Parameter> schemas = parametersSchemas.stream()
                .filter(schema -> isCompatible(schema, example)).collect(Collectors.toList());
        return !schemas.isEmpty() ? schemas : parametersSchemas.stream()
                .filter(schema -> schema instanceof LeafParameter).collect(Collectors.toList());
    }

    /**
     * Checks the type, without casting it, the constraints of simple values, and the names of the fields of objects.
     */
    private static boolean isCompatible(Parameter schema, Object example) {
        if (schema instanceof AllOfParameter) {
            return isCompatible(((AllOfParameter) schema).getParametersSchemas(), example);
        } else if (schema instanceof CombinedSchemaParameter) {
            return ((CombinedSchemaParameter) schema).getParametersSchemas().stream().anyMatch(s -> isCompatible(s, example));
        } else if (schema instanceof ObjectParameter) {
            return isCompatible(List.of(schema), example);
        } else if (schema instanceof ArrayParameter) {
            Parameter items = ((ArrayParameter) schema).getReferenceElement();
            return example instanceof List && (items == null ||
                    ((List<?>) example).stream().allMatch(item -> isCompatible(items, item)));
        } else if (schema instanceof NumberParameter) {
            return example instanceof Number && ((NumberParameter) schema).isValueCompliant(example) &&
                    (schema.getType() != ParameterType.INTEGER || ((Number) example).doubleValue() % 1 == 0);
        }
        return schema.isObjectTypeCompliant(example) && ((LeafParameter) schema).isValueCompliant(example);
    }

    /**
     * Checks the example against all the given schemas: together, they must have all the fields of the example.
     */
    private static boolean isCompatible(List<Parameter> schemas, Object example) {
        if (!(example instanceof Map)) {
            return schemas.stream().allMatch(schema -> !(schema instanceof ObjectParameter) && isCompatible(schema, example));
        }
        Set<String> fields = new HashSet<>();
        schemas.forEach(schema -> addFields(schema, fields));
        return fields.containsAll(((Map<?, ?>) example).keySet());
    }

    private static void addFields(Parameter schema, Set<String> fields) {
        if (schema instanceof ObjectParameter) {
            ((ObjectParameter) schema).getProperties().forEach(property -> fields.add(property.getName().toString()));
        } else if (schema instanceof CombinedSchemaParameter) {
            ((CombinedSchemaParameter) schema).getParametersSchemas().forEach(s -> addFields(s, fields));
        }
    }

    @Override
    public Collection<Parameter> getChildren() {
        return Set.of();
    }

    @Override
    public boolean addChild(Parameter parameter) {
        if (getOperation() != null && getOperation().isReadOnly()) {
            throw new EditReadOnlyOperationException(getOperation());
        }

        return false;
    }

    @Override
    public boolean removeChild(Parameter parameter) {
        if (getOperation() != null && getOperation().isReadOnly()) {
            throw new EditReadOnlyOperationException(getOperation());
        }

        return false;
    }

    @Override
    public <T> T accept(Visitor<T> visitor) {
        return visitor.visit(this);
    }

    protected abstract String getKeyFiledName();

    private void setupFields(Map<String, Object> parameterMap) {
        @SuppressWarnings("unchecked")
        Map<String, Object> sourceMap = parameterMap.get("schema") instanceof Map ?
                (Map<String, Object>) parameterMap.get("schema") : parameterMap;
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> schemas = OpenApiParser.safeGet(sourceMap, getKeyFiledName(), ArrayList.class);
        schemas.forEach(p -> {
            // The description of path, query and header parameters is outside the schema
            if (sourceMap != parameterMap && parameterMap.containsKey("description")) {
                p.putIfAbsent("description", parameterMap.get("description"));
            }
            // Propagate location value to defined schemas
            p.put("in", getLocation().toString());
            try {
                // Schemas have the name of the parameter they define
                Parameter parameter = ParameterFactory.getParameter(p, getName().toString());
                addToParameterSchema(parameter);
            } catch (ParameterCreationException e) {
                logger.warn("Discarding schema in '{}' field of '{}'.", getKeyFiledName(), getName());
            }
        });

        if (this.parametersSchemas.isEmpty()) {
            throw new ParameterCreationException("Combined schema with no valid schema listed will be discarded (" +
                    getName() + ").");
        }
    }

    public void addToParameterSchema(Parameter element) {
        if (getOperation() != null && getOperation().isReadOnly()) {
            throw new EditReadOnlyOperationException(getOperation());
        }

        element.setParent(this);
        this.parametersSchemas.add(element);
    }

    public List<Parameter> getParametersSchemas() {
        if (getOperation() != null && getOperation().isReadOnly()) {
            return Collections.unmodifiableList(parametersSchemas);
        }
        return parametersSchemas;
    }

    public List<Parameter> getProperties() {
        if (getOperation() != null && getOperation().isReadOnly()) {
            return Collections.unmodifiableList(properties);
        }
        return properties;
    }

    public Parameter getOutputParameterSchema() {
        return outputParameterSchema;
    }

    @Override
    public void setOperation(Operation operation) {
        super.setOperation(operation);
        properties.forEach(p -> p.setOperation(operation));
        parametersSchemas.forEach(p -> p.setOperation(operation));
        if (outputParameterSchema != null) {
            outputParameterSchema.setOperation(operation);
        }
    }

    public void addProperty(Parameter property) {
        if (getOperation() != null && getOperation().isReadOnly()) {
            throw new EditReadOnlyOperationException(getOperation());
        }

        this.properties.add(property);
    }

    // TODO: implement. When a new property is added we should add it to the actually selected parameter
    public Parameter updateSelectedParameter() {
        return null;
    }

    @Override
    public String getJsonString() {
        if (outputParameterSchema != null) {
            return outputParameterSchema.getJsonString();
        }
        logger.error("Requested JSON string for parameter '{}(operation '{}'), but no schema was selected. Returning an empty string.", getName(), getOperation());
        return "";
    }

    public String getJsonPath() {
        // FIXME: implement when supporting combined parameters
        return "";
    }

    @Override
    public String getValueAsFormattedString(ParameterStyle style, boolean explode) {
        if (outputParameterSchema != null) {
            return outputParameterSchema.getValueAsFormattedString(style, explode);
        }
        logger.error("Requested formatted string for parameter '{}(operation '{}'), but no schema was selected. Returning an empty string.", getName(), getOperation());
        return "";
    }

    @Override
    public boolean hasValue() {
        return outputParameterSchema != null && outputParameterSchema.hasValue();
    }

    @Override
    public boolean isSet() {
        return false;
    }

    @Override
    public boolean remove() {
        return false;
    }

    /**
     * The merge with another parameter is an allOf of the two, to be resolved when the request is generated.
     */
    @Override
    public CombinedSchemaParameter merge(Parameter other) {
        return new AllOfParameter(this, other);
    }

    public abstract Parameter merge();

    public Parameter merge(List<Integer> schemaIndexes) {
        // remove all indexes out of bound
        schemaIndexes = schemaIndexes.stream().filter(i -> i < this.parametersSchemas.size())
                .collect(Collectors.toList());

        Parameter merged = this.parametersSchemas.get(schemaIndexes.get(0));

        for (Integer index : schemaIndexes) {
            merged = merged.merge(this.parametersSchemas.get(index));
        }

        return merged;
    }

    public void merge(int numberOfSchemas) {
        if (numberOfSchemas <= 0) {
            logger.warn("Tried to merge a non-positive number of schemas. The number of schemas to be" +
                    " merged MUST be greater than zero. Setting selected parameter to null.");
            this.outputParameterSchema = new NullParameter(this);
        } else if (numberOfSchemas >= this.parametersSchemas.size()) {
            logger.warn("Tried to merge more schemas than the declared ones. All the declared schemas will be " +
                    "merged.");
            numberOfSchemas = this.parametersSchemas.size();
        }

        List<Integer> schemaIndexes = new LinkedList<>();
        for (int i = 0; i < this.parametersSchemas.size(); ++i) {
            schemaIndexes.add(i);
        }

        List<Integer> indexes = new LinkedList<>();
        Random random = Environment.getInstance().getRandom();

        while (numberOfSchemas-- > 0) {
            int index = random.nextInt(schemaIndexes.size());
            indexes.add(schemaIndexes.get(index));
            schemaIndexes.remove(index);
        }

        merge(indexes);
    }

    @Override
    public Collection<Parameter> getAllParameters() {
        Set<Parameter> parameters = new HashSet<>();
        parametersSchemas.forEach(schema -> parameters.addAll(schema.getAllParameters()));
        return parameters;
    }

    @Override
    public Parameter getParameterFromJsonPath(String jsonPath) {
        return null;
    }
}
