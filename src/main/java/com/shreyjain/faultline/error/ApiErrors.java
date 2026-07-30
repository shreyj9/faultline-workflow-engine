package com.shreyjain.faultline.error;

import com.shreyjain.faultline.api.WorkflowDtos.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ApiErrors {
    private ApiErrors() {}

    public static class BadRequest extends RuntimeException {
        public BadRequest(String message) { super(message); }
    }

    public static class NotFound extends RuntimeException {
        public NotFound(String message) { super(message); }
    }

    @RestControllerAdvice
    public static class Handler {
        @ExceptionHandler(NotFound.class)
        ResponseEntity<ErrorResponse> notFound(NotFound ex) {
            return build(HttpStatus.NOT_FOUND, ex.getMessage(), Map.of());
        }

        @ExceptionHandler(BadRequest.class)
        ResponseEntity<ErrorResponse> badRequest(BadRequest ex) {
            return build(HttpStatus.BAD_REQUEST, ex.getMessage(), Map.of());
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException ex) {
            Map<String, String> fields = new LinkedHashMap<>();
            ex.getBindingResult().getFieldErrors().forEach(error ->
                    fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
            return build(HttpStatus.BAD_REQUEST, "Request validation failed", fields);
        }

        private ResponseEntity<ErrorResponse> build(
                HttpStatus status, String message, Map<String, String> fields) {
            return ResponseEntity.status(status).body(new ErrorResponse(
                    Instant.now(), status.value(), status.getReasonPhrase(), message, fields));
        }
    }
}
