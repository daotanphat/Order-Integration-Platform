package com.company.oms.order.validation.exception;

import com.company.oms.order.validation.ValidationViolation;
import com.company.oms.order.validation.ValidationViolationCode;

public class InvalidQuantityException extends OrderValidationException {

    public InvalidQuantityException(String field, String message) {
        super(new ValidationViolation(
                ValidationViolationCode.INVALID_QUANTITY,
                field,
                message));
    }

    InvalidQuantityException(ValidationViolation violation) {
        super(violation);
    }
}
