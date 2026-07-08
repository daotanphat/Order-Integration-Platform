package com.company.oms.order.validation;

import com.company.oms.order.validation.port.OrderDuplicateCheckPort;

import java.util.ArrayList;
import java.util.List;

public class DuplicateOrderValidator implements OrderValidator {

    private final OrderDuplicateCheckPort duplicateCheckPort;

    public DuplicateOrderValidator(OrderDuplicateCheckPort duplicateCheckPort) {
        this.duplicateCheckPort = duplicateCheckPort;
    }

    @Override
    public List<ValidationViolation> validate(OrderValidationRequest request) {
        List<ValidationViolation> violations = new ArrayList<>();
        if (isBlank(request.orderKey())) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.DUPLICATE_ORDER,
                    "orderKey",
                    "Order key is required for duplicate detection"));
            return violations;
        }
        if (duplicateCheckPort.existsByOrderKey(request.orderKey())) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.DUPLICATE_ORDER,
                    "orderKey",
                    "Order already exists for key: " + request.orderKey()));
        }
        return violations;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
