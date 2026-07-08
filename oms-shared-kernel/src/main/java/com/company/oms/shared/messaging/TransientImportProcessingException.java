package com.company.oms.shared.messaging;

/**
 * Thrown when message processing should be retried via the delay-queue path.
 */
public class TransientImportProcessingException extends RuntimeException {

    public TransientImportProcessingException(String message) {
        super(message);
    }

    public TransientImportProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
