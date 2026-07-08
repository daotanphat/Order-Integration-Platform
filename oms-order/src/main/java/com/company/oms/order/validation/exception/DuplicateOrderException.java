package com.company.oms.order.validation.exception;

import com.company.oms.order.validation.ValidationViolation;
import com.company.oms.order.validation.ValidationViolationCode;

public class DuplicateOrderException extends OrderValidationException {

    public DuplicateOrderException(String orderKey) {
        super(new ValidationViolation(
                ValidationViolationCode.DUPLICATE_ORDER,
                "orderKey",
                "Order already exists for key: " + orderKey));
    }

    DuplicateOrderException(ValidationViolation violation) {
        super(violation);
    }
}
