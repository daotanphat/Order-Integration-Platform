package com.company.oms.order.validation;

/**
 * A single validation failure with a stable code and field reference.
 */
public record ValidationViolation(
        ValidationViolationCode code,
        String field,
        String message
) {
}
