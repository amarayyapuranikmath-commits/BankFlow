package com.bankflow.exception;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {
    public record ErrorResponse(String code, String message, Map<String, String> fields, Instant timestamp) {}

    @ExceptionHandler(BankingException.class)
    ResponseEntity<ErrorResponse> banking(BankingException exception) {
        return error(exception.status(), exception.code(), exception.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> fields(MethodArgumentNotValidException exception) {
        Map<String, String> fields = new TreeMap<>();
        for (FieldError issue : exception.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(issue.getField(), issue.getDefaultMessage());
        }
        return error(400, "VALIDATION_ERROR", "Check the highlighted fields.", fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, ServletRequestBindingException.class,
        MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> malformed(Exception exception) {
        return error(400, "INVALID_REQUEST", "Check the request format, dates, and field values.", Map.of());
    }

    private ResponseEntity<ErrorResponse> error(int status, String code, String message, Map<String, String> fields) {
        return ResponseEntity.status(status).body(new ErrorResponse(code, message, fields, Instant.now()));
    }
}
