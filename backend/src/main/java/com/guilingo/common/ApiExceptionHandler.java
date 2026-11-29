package com.guilingo.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiFailure> handleApi(ApiException exception) {
        String requestId = Ids.requestId();
        if (exception.status() >= 500) {
            Map<String, Object> details = exception.details();
            log.warn("requestId={} status={} code={} tool={} reason={}", requestId, exception.status(), exception.code(),
                    details == null ? null : details.get("tool"), details == null ? null : details.get("reason"));
        }
        return ResponseEntity.status(exception.status()).body(new ApiFailure(
                requestId,
                new ApiFailure.ApiError(exception.code(), exception.getMessage(), exception.retryable(), exception.details())
        ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiFailure> handleInvalid(MethodArgumentNotValidException exception) {
        List<Map<String, String>> fields = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("path", error.getField(), "message", error.getDefaultMessage() == null ? "字段不合法" : error.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(new ApiFailure(
                Ids.requestId(),
                new ApiFailure.ApiError("INVALID_REQUEST", "请求字段不完整", false, Map.of("fields", fields))
        ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiFailure> handleUnreadable(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().body(new ApiFailure(
                Ids.requestId(),
                new ApiFailure.ApiError("INVALID_REQUEST", "请求体不是合法的 JSON", false, Map.of(
                        "fields", List.of(Map.of("path", "body", "message", "请求体不是合法的 JSON"))
                ))
        ));
    }
}
