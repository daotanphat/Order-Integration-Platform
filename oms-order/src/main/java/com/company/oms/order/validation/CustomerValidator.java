package com.company.oms.order.validation;

import com.company.oms.order.validation.port.CustomerValidationPort;

import java.util.ArrayList;
import java.util.List;

public class CustomerValidator implements OrderValidator {

    private final CustomerValidationPort customerValidationPort;

    public CustomerValidator(CustomerValidationPort customerValidationPort) {
        this.customerValidationPort = customerValidationPort;
    }

    @Override
    public List<ValidationViolation> validate(OrderValidationRequest request) {
        List<ValidationViolation> violations = new ArrayList<>();
        if (isBlank(request.customerId())) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.INVALID_CUSTOMER,
                    "customerId",
                    "Customer reference is required"));
            return violations;
        }
        if (!customerValidationPort.isValidCustomer(request.customerId())) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.INVALID_CUSTOMER,
                    "customerId",
                    "Invalid or inactive customer: " + request.customerId()));
        }
        return violations;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
