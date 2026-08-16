package com.company.oms.integration.imports.batch.failure;

import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;

@Component
public class ChunkErrorClassifier {

    public ChunkFailureCategory classify(Throwable error) {
        Throwable root = rootCause(error);
        String message = combinedMessage(error).toLowerCase();

        if (isConflict(error, root, message)) {
            return ChunkFailureCategory.CONFLICT;
        }
        if (isRetryable(error, root, message)) {
            return ChunkFailureCategory.RETRYABLE;
        }
        if (isFatal(error, root, message)) {
            return ChunkFailureCategory.FATAL;
        }
        if (isData(error, root, message)) {
            return ChunkFailureCategory.DATA;
        }
        return ChunkFailureCategory.RETRYABLE;
    }

    private static boolean isConflict(Throwable error, Throwable root, String message) {
        if (error instanceof DataIntegrityViolationException || root instanceof DataIntegrityViolationException) {
            return true;
        }
        return message.contains("duplicate")
                || message.contains("unique")
                || message.contains("already exists");
    }

    private static boolean isRetryable(Throwable error, Throwable root, String message) {
        if (error instanceof TransientDataAccessException
                || root instanceof TransientDataAccessException
                || error instanceof DataAccessResourceFailureException
                || root instanceof DataAccessResourceFailureException
                || error instanceof CannotAcquireLockException
                || root instanceof CannotAcquireLockException
                || error instanceof QueryTimeoutException
                || root instanceof QueryTimeoutException) {
            return true;
        }
        return message.contains("timeout")
                || message.contains("deadlock")
                || message.contains("connection")
                || message.contains("temporarily");
    }

    private static boolean isFatal(Throwable error, Throwable root, String message) {
        return message.contains("permission")
                || message.contains("access denied")
                || message.contains("authentication")
                || message.contains("must be owner")
                || message.contains("undefined table")
                || message.contains("does not exist");
    }

    private static boolean isData(Throwable error, Throwable root, String message) {
        if (error instanceof IllegalArgumentException || root instanceof IllegalArgumentException) {
            return true;
        }
        return message.contains("invalid")
                || message.contains("malformed")
                || message.contains("json")
                || message.contains("required")
                || message.contains("validation");
    }

    private static Throwable rootCause(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private static String combinedMessage(Throwable error) {
        StringBuilder sb = new StringBuilder();
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 8) {
            if (current.getMessage() != null) {
                sb.append(' ').append(current.getMessage());
            }
            current = current.getCause();
            depth++;
        }
        return sb.toString();
    }
}
