package com.company.oms.shared.messaging;

/**
 * Thrown when message processing failed permanently and the message should be dead-lettered.
 */
public class PermanentImportProcessingException extends RuntimeException {

    public PermanentImportProcessingException(String message) {
        super(message);
    }

    public PermanentImportProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
