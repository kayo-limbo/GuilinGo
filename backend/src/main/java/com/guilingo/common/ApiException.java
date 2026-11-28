package com.guilingo.common;

import java.util.Map;

public class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final boolean retryable;
    private final Map<String, Object> details;

    public ApiException(int status, String code, String message, boolean retryable, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryable = retryable;
        this.details = details;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public boolean retryable() {
        return retryable;
    }

    public Map<String, Object> details() {
        return details;
    }
}
