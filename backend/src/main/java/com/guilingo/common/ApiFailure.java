package com.guilingo.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

public record ApiFailure(String requestId, ApiError error) {
    public record ApiError(
            String code,
            String message,
            boolean retryable,
            @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> details
    ) {
    }
}
