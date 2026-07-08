package com.company.oms.order.validation.exception;

import com.company.oms.order.validation.ValidationViolation;
import com.company.oms.order.validation.ValidationViolationCode;

public class MissingProductException extends OrderValidationException {

    public MissingProductException(String skuCode) {
        super(new ValidationViolation(
                ValidationViolationCode.MISSING_PRODUCT,
                "lines.skuCode",
                "Product not found for SKU: " + skuCode));
    }

    MissingProductException(ValidationViolation violation) {
        super(violation);
    }
}
