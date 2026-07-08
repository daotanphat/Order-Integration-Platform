package com.company.oms.order.validation.exception;

import com.company.oms.order.validation.ValidationViolation;
import com.company.oms.order.validation.ValidationViolationCode;

public class InvalidWarehouseException extends OrderValidationException {

    public InvalidWarehouseException(String warehouseCode) {
        super(new ValidationViolation(
                ValidationViolationCode.INVALID_WAREHOUSE,
                "warehouseCode",
                "Invalid or inactive warehouse: " + warehouseCode));
    }

    InvalidWarehouseException(ValidationViolation violation) {
        super(violation);
    }
}
