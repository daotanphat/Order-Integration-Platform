package com.company.oms.order.validation;

import java.util.ArrayList;
import java.util.List;

public class QuantityValidator implements OrderValidator {

    static final int MIN_QUANTITY_PER_LINE = 1;
    static final int MAX_QUANTITY_PER_LINE = 10_000;

    @Override
    public List<ValidationViolation> validate(OrderValidationRequest request) {
        List<ValidationViolation> violations = new ArrayList<>();
        if (request.lines() == null || request.lines().isEmpty()) {
            return violations;
        }

        for (int index = 0; index < request.lines().size(); index++) {
            OrderLineValidationRequest line = request.lines().get(index);
            String field = "lines[" + index + "].quantity";

            if (line.quantity() < MIN_QUANTITY_PER_LINE) {
                violations.add(new ValidationViolation(
                        ValidationViolationCode.INVALID_QUANTITY,
                        field,
                        "Quantity must be at least " + MIN_QUANTITY_PER_LINE));
                continue;
            }
            if (line.quantity() > MAX_QUANTITY_PER_LINE) {
                violations.add(new ValidationViolation(
                        ValidationViolationCode.INVALID_QUANTITY,
                        field,
                        "Quantity must not exceed " + MAX_QUANTITY_PER_LINE));
            }
        }
        return violations;
    }
}
