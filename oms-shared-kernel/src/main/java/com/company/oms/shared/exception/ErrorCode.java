package com.company.oms.shared.exception;

public enum ErrorCode {
    VALIDATION_ERROR,
    UNAUTHORIZED,
    FORBIDDEN,
    ORDER_ALREADY_EXISTS,
    IMPORT_NOT_FOUND,
    BATCH_NOT_FOUND,
    DUPLICATE_IDEMPOTENCY_KEY,
    INTERNAL_ERROR
}
