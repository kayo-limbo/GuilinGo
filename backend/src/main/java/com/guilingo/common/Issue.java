package com.guilingo.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record Issue(
        String code,
        String message,
        String severity,
        List<String> itemIds,
        @JsonInclude(JsonInclude.Include.NON_NULL) String field
) {
    public static Issue of(String code, String message, String severity, List<String> itemIds) {
        return new Issue(code, message, severity, itemIds, null);
    }

    public static Issue of(String code, String message, String severity, List<String> itemIds, String field) {
        return new Issue(code, message, severity, itemIds, field);
    }
}
