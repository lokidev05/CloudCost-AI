package com.cloudcost.controller;

import com.cloudcost.service.CsvImportException;
import com.cloudcost.service.DuplicateImportException;
import com.cloudcost.service.ResourceNotFoundException;
import com.cloudcost.cloud.BillingProviderException;
import com.cloudcost.cloud.UnsupportedBillingCurrencyException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;

import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class RestExceptionHandler {
    @ExceptionHandler(UnsupportedBillingCurrencyException.class)
    ResponseEntity<Map<String, Object>> unsupportedCloudCurrency(UnsupportedBillingCurrencyException ex) {
        return ResponseEntity.status(ex.status()).body(Map.of("code", ex.code(), "error", ex.getMessage(),
            "requestedCurrency", ex.requestedCurrency(), "actualCurrency", ex.actualCurrency()));
    }

    @ExceptionHandler(BillingProviderException.class)
    ResponseEntity<Map<String, String>> billingProviderError(BillingProviderException ex) {
        return ResponseEntity.status(ex.status()).body(Map.of("code", ex.code(), "error", ex.getMessage()));
    }

    @ExceptionHandler(CsvImportException.class)
    ResponseEntity<Map<String, Object>> invalidCsv(CsvImportException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage(), "imported", 0,
            "rejected", ex.getRejected(), "errors", List.of(ex.getMessage())));
    }

    @ExceptionHandler(DuplicateImportException.class)
    ResponseEntity<Map<String, Object>> duplicateImport(DuplicateImportException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage(), "imported", 0,
            "rejected", ex.getRejected(), "errors", List.of(ex.getMessage())));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<Map<String, String>> notFound(ResourceNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> validation(MethodArgumentNotValidException ex) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + ": " + error.getDefaultMessage()).distinct().toList();
        return ResponseEntity.badRequest().body(Map.of("error", "Request validation failed.", "details", details));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Map<String, Object>> constraintValidation(ConstraintViolationException ex) {
        List<String> details = ex.getConstraintViolations().stream()
            .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage()).toList();
        return ResponseEntity.badRequest().body(Map.of("error", "Request validation failed.", "details", details));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
        MissingServletRequestPartException.class, MethodArgumentTypeMismatchException.class,
        IllegalArgumentException.class})
    ResponseEntity<Map<String, String>> badRequest(Exception ex) {
        String message = ex instanceof IllegalArgumentException ? ex.getMessage() : "Request is missing or invalid.";
        return ResponseEntity.badRequest().body(Map.of("error", message == null ? "Invalid request." : message));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<Map<String, String>> unsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
            .body(Map.of("error", "The request content type is not supported."));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, String>> methodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
            .body(Map.of("error", "The HTTP method is not supported for this endpoint."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tooLarge(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(Map.of("error", "CSV files must be 10 MB or smaller."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(Map.of("error", "The request conflicts with existing data."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> internal(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Map.of("error", "An unexpected server error occurred."));
    }
}
