package io.resttestgen.core.datatype;

import io.resttestgen.core.datatype.parameter.Parameter;
import io.resttestgen.core.datatype.parameter.combined.CombinedSchemaParameter;
import io.resttestgen.core.datatype.parameter.leaves.LeafParameter;
import io.resttestgen.core.datatype.parameter.attributes.ParameterLocation;
import opennlp.tools.stemmer.PorterStemmer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

public class NormalizedParameterName {

    private static Set<String> qualifiableNames;
    private static Set<String> resourceNames = Set.of();
    private final static PorterStemmer stemmer = new PorterStemmer();

    private String normalizedParameterName;

    private static final Logger logger = LogManager.getLogger(NormalizedParameterName.class);

    public NormalizedParameterName(ParameterName parameterName) {
        setNormalizedParameterName(parameterName);
    }

    public NormalizedParameterName(String name) {
        this.normalizedParameterName = computeNormalizedName(name);
    }

    public void setNormalizedParameterName(ParameterName parameterName) {
        this.normalizedParameterName = computeNormalizedName(parameterName.toString());
    }

    public static void setQualifiableNames(Collection<String> names) {
        qualifiableNames = new HashSet<>();

        logger.debug("Names to qualify: {}", names);

        for (String name : names) {
            qualifiableNames.add(stemmer.stem(name));
        }

    }

    /**
     * Collects the names of the resources of an API: the path segments followed by a path parameter (e.g., pets in
     * /pets/{petId}). To be called before computing the names of the parameters of the API.
     * @param endpoints all the endpoints of the API.
     */
    public static void setResourceNames(Collection<String> endpoints) {
        resourceNames = new HashSet<>();
        for (String endpoint : endpoints) {
            String[] segments = endpoint.split("/");
            for (int i = 1; i < segments.length; i++) {
                if (segments[i].startsWith("{") && !segments[i - 1].isEmpty() && !segments[i - 1].contains("{")) {
                    resourceNames.add(segments[i - 1]);
                }
            }
        }
    }

    public static String computeNormalizedName(String name) {

        if (name.length() <= 2) {
            return name;
        }

        // First, split using camelCase, '_' , '-'
        String[] tokens = name.split("(?=[A-Z])|_|-");

        // Force splitting of last token if ends with a qualifiable string
        String lastToken = tokens[tokens.length - 1];
        for (String qualifiableName : qualifiableNames) {
            if (lastToken.toLowerCase().endsWith(qualifiableName) && lastToken.length() > qualifiableName.length()) {
                tokens[tokens.length - 1] = lastToken.substring(0, lastToken.length() - qualifiableName.length());
                tokens = Arrays.copyOf(tokens, tokens.length + 1);
                tokens[tokens.length - 1] = qualifiableName;
                break;
            }
        }

        ArrayList<String> stemmed = new ArrayList<>();

        // Stem names of resources (e.g., revisionId) until they do not change, to match those that are qualified, that
        // are stemmed more than once (revision, revis, revi)
        boolean isQualified = qualifiableNames.contains(stemmer.stem(tokens[tokens.length - 1].toLowerCase()));

        // Stem each token
        for (int i = 0; i < tokens.length; i++) {
            if (!tokens[i].isEmpty()) {
                stemmed.add(isQualified && i < tokens.length - 1 ? stemCompletely(tokens[i]) : stemmer.stem(tokens[i]));
            }
        }

        // Create the normalized name using camelCase
        StringBuilder normalizedName = new StringBuilder();
        for (String s : stemmed) {
            try {
                normalizedName.append(s.substring(0, 1).toUpperCase()).append(s.substring(1));
            } catch (StringIndexOutOfBoundsException e) {
                normalizedName.append(s.substring(0, 1).toUpperCase());
            }
        }

        return normalizedName.toString();
    }

    /**
     * In lower case, because the stemmer does not recognize upper case vowels.
     */
    private static String stemCompletely(String word) {
        word = word.toLowerCase();
        String stemmed = stemmer.stem(word);
        while (!stemmed.equals(word)) {
            word = stemmed;
            stemmed = stemmer.stem(word);
        }
        return stemmed;
    }

    public static NormalizedParameterName computeParameterNormalizedName(Parameter parameter) {
        return new NormalizedParameterName(qualifyName(parameter));
    }

    public static String qualifyName(Parameter parameter) {

        String name = parameter.getName().toString();

        // Bodies with a single value have no name: use the operation
        if (parameter instanceof LeafParameter && parameter.getOperation() != null &&
                parameter == parameter.getOperation().getRequestBody()) {
            return parameter.getOperation() + " body";
        }

        // Check whether the name is qualifiable. Skip header parameters.
        if (qualifiableNames != null && qualifiableNames.contains(stemmer.stem(name)) &&
                !parameter.getLocation().equals(ParameterLocation.HEADER)) {

            // First, check out if it has a parent
            Parameter parent = parameter.getParent();

            // Skip combined schemas, that have the same name of their schemas
            while (parent instanceof CombinedSchemaParameter) {
                parent = parent.getParent();
            }

            // Check for the parent node name
            if (parent != null && !parent.getNormalizedName().toString().isEmpty()) {
                String qualified;

                // Concat the two names in camel case
                try {
                    qualified = parent.getNormalizedName() + name.substring(0,1).toUpperCase() + name.substring(1);
                } catch (IndexOutOfBoundsException e) {
                    qualified = parent.getNormalizedName() + name.substring(0,1).toUpperCase();
                }

                return qualified;
            }

            // Otherwise, use the resource in the endpoint
            return qualifyNameWithEndpoint(parameter);
        }

        // No match is found, name cannot be qualified
        return name;
    }

    /**
     * Qualifies the name with the last resource in the endpoint (e.g., pets in /pets/{petId}/approve), or with the last
     * segment if there are no resources. Path parameters only use the segments before them. The result only depends on
     * the endpoints, and not on the parameters already qualified.
     */
    private static String qualifyNameWithEndpoint(Parameter parameter) {
        String name = parameter.getName().toString();
        String qualifier = null;

        for (String segment : parameter.getOperation().getEndpoint().split("/")) {
            if (parameter.getLocation() == ParameterLocation.PATH && segment.contains("{" + name + "}")) {
                break;
            }
            if (segment.isEmpty() || segment.contains("{")) {
                continue;
            }
            if (qualifier == null || resourceNames.contains(segment) || !resourceNames.contains(qualifier)) {
                qualifier = segment;
            }
        }

        return qualifier == null ? name : computeNormalizedName(qualifier + "_" + name);
    }

    /**
     * ATTENTION: WORSE PERFORMANCE THAN qualifyName(): it misses dependencies when, for example, a schema exists
     * for entire properties, but only some are used in other places. The idea could still be usable within the odg
     * creation.
     * Alternative approach to name qualification. If a parameter has an associated schema name return it as qualified
     * name.
     * @param parameter the parameter for which a qualified name should be computed.
     * @return the qualified name.
     */
    public static String alternativeQualifyName(Parameter parameter) {

        String name = parameter.getName().toString();

        // Check that name is qualifiable. Skip header parameters.
        if (qualifiableNames.contains(stemmer.stem(name)) && !parameter.getLocation().equals(ParameterLocation.HEADER)) {

            // First, check for schema names
            if (parameter.getSchemaName() != null) {
                return parameter.getSchemaName();
            }

            // Alternatively, check out if it has a parent
            Parameter parent = parameter.getParent();

            // Check for parent node name
            if (parent != null && !parent.getNormalizedName().toString().isEmpty()) {
                String qualified;

                // Concat the two names in camel case
                try {
                    qualified = parent.getNormalizedName() + name.substring(0,1).toUpperCase() + name.substring(1);
                } catch (IndexOutOfBoundsException e) {
                    qualified = parent.getNormalizedName() + name.substring(0,1).toUpperCase();
                }

                return qualified;
            }

            // Otherwise, use the resource in the endpoint
            return qualifyNameWithEndpoint(parameter);
        }

        // No match is found, name cannot be qualified
        return name;
    }

    @Override
    public String toString() {
        return normalizedParameterName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        NormalizedParameterName that = (NormalizedParameterName) o;
        return Objects.equals(normalizedParameterName, that.normalizedParameterName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(normalizedParameterName);
    }
}
