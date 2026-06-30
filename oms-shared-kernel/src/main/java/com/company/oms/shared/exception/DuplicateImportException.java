package com.company.oms.shared.exception;

import java.util.UUID;

import org.springframework.http.HttpStatus;

public class DuplicateImportException extends BusinessException {

    private final UUID existingImportId;

    public DuplicateImportException(UUID existingImportId, String message) {
        super(ErrorCode.ORDER_ALREADY_EXISTS, HttpStatus.CONFLICT, message);
        this.existingImportId = existingImportId;
    }

    public UUID getExistingImportId() {
        return existingImportId;
    }
}
