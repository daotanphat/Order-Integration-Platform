package com.company.oms.order.validation.exception;

import com.company.oms.order.validation.ValidationViolation;
import com.company.oms.order.validation.ValidationViolationCode;

public class InvalidCustomerException extends OrderValidationException {

    public InvalidCustomerException(String customerId) {
        super(new ValidationViolation(
                ValidationViolationCode.INVALID_CUSTOMER,
                "customerId",
                "Invalid or inactive customer: " + customerId));
    }

    InvalidCustomerException(ValidationViolation violation) {
        super(violation);
    }
}
