package com.company.oms.platform.web;

import java.util.List;
import java.util.stream.Collectors;

import com.company.oms.shared.exception.BusinessException;
import com.company.oms.shared.exception.DuplicateImportException;
import com.company.oms.shared.exception.ErrorCode;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetailDto> handleValidation(MethodArgumentNotValidException ex) {
        List<FieldErrorDto> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorDto(error.getField(), error.getDefaultMessage()))
                .collect(Collectors.toList());
        return ResponseEntity.badRequest().body(new ProblemDetailDto(
                ErrorCode.VALIDATION_ERROR.name(),
                "Request validation failed",
                correlationId(),
                fields));
    }

    @ExceptionHandler(DuplicateImportException.class)
    public ResponseEntity<ProblemDetailDto> handleDuplicate(DuplicateImportException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ProblemDetailDto(
                ex.getErrorCode().name(),
                ex.getMessage(),
                correlationId(),
                List.of(new FieldErrorDto("existingImportId", ex.getExistingImportId().toString()))));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetailDto> handleBusiness(BusinessException ex) {
        return ResponseEntity.status(ex.getHttpStatus()).body(new ProblemDetailDto(
                ex.getErrorCode().name(),
                ex.getMessage(),
                correlationId(),
                List.of()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetailDto> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ProblemDetailDto(
                ErrorCode.FORBIDDEN.name(),
                "Access denied",
                correlationId(),
                List.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetailDto> handleGeneral(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new ProblemDetailDto(
                ErrorCode.INTERNAL_ERROR.name(),
                "An unexpected error occurred",
                correlationId(),
                List.of()));
    }

    private static String correlationId() {
        String value = MDC.get("correlationId");
        return value != null ? value : "";
    }
}
