package com.company.oms.order.validation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Outcome of running all order validators against a request.
 */
public final class OrderValidationResult {

    private final List<ValidationViolation> violations;

    private OrderValidationResult(List<ValidationViolation> violations) {
        this.violations = List.copyOf(violations);
    }

    public static OrderValidationResult success() {
        return new OrderValidationResult(List.of());
    }

    public static OrderValidationResult failure(List<ValidationViolation> violations) {
        if (violations == null || violations.isEmpty()) {
            throw new IllegalArgumentException("failure result requires at least one violation");
        }
        return new OrderValidationResult(violations);
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean isValid() {
        return violations.isEmpty();
    }

    public List<ValidationViolation> violations() {
        return violations;
    }

    public static final class Builder {

        private final List<ValidationViolation> violations = new ArrayList<>();

        public Builder add(ValidationViolation violation) {
            violations.add(violation);
            return this;
        }

        public Builder addAll(List<ValidationViolation> moreViolations) {
            violations.addAll(moreViolations);
            return this;
        }

        public OrderValidationResult build() {
            if (violations.isEmpty()) {
                return success();
            }
            return failure(Collections.unmodifiableList(new ArrayList<>(violations)));
        }
    }
}
