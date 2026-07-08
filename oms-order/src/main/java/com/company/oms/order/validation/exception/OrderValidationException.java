package com.company.oms.order.validation.exception;

import com.company.oms.order.validation.ValidationViolation;
import com.company.oms.order.validation.ValidationViolationCode;

import java.util.List;

/**
 * Base exception for business-order validation failures.
 */
public class OrderValidationException extends RuntimeException {

    private final List<ValidationViolation> violations;

    public OrderValidationException(List<ValidationViolation> violations) {
        super(buildMessage(violations));
        this.violations = List.copyOf(violations);
    }

    protected OrderValidationException(ValidationViolation violation) {
        super(violation.message());
        this.violations = List.of(violation);
    }

    public List<ValidationViolation> getViolations() {
        return violations;
    }

    public ValidationViolationCode primaryCode() {
        return violations.getFirst().code();
    }

    public static OrderValidationException fromViolations(List<ValidationViolation> violations) {
        if (violations.size() == 1) {
            return switch (violations.getFirst().code()) {
                case DUPLICATE_ORDER -> new DuplicateOrderException(violations.getFirst());
                case INVALID_CUSTOMER -> new InvalidCustomerException(violations.getFirst());
                case MISSING_PRODUCT -> new MissingProductException(violations.getFirst());
                case INVALID_QUANTITY -> new InvalidQuantityException(violations.getFirst());
                case INVALID_WAREHOUSE -> new InvalidWarehouseException(violations.getFirst());
            };
        }
        return new OrderValidationException(violations);
    }

    private static String buildMessage(List<ValidationViolation> violations) {
        if (violations.size() == 1) {
            return violations.getFirst().message();
        }
        return violations.size() + " order validation violations";
    }
}
