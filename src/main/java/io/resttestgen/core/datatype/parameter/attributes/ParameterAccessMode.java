package io.resttestgen.core.datatype.parameter.attributes;

import java.util.Map;

/**
 * Who can write and read a property, according to the readOnly and writeOnly keywords of the specification. Not to be
 * confused with the read-only operations of RestTestGen, that cannot be edited.
 */
public enum ParameterAccessMode {
    READ_WRITE,
    READ_ONLY, // Only in responses
    WRITE_ONLY; // Only in requests

    public static ParameterAccessMode getAccessModeFromSchema(Map<String, Object> schema) {
        if (Boolean.TRUE.equals(schema.get("readOnly"))) {
            return READ_ONLY;
        }
        return Boolean.TRUE.equals(schema.get("writeOnly")) ? WRITE_ONLY : READ_WRITE;
    }
}
