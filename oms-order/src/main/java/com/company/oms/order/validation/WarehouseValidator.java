package com.company.oms.order.validation;

import com.company.oms.order.validation.port.WarehouseValidationPort;

import java.util.ArrayList;
import java.util.List;

public class WarehouseValidator implements OrderValidator {

    private final WarehouseValidationPort warehouseValidationPort;

    public WarehouseValidator(WarehouseValidationPort warehouseValidationPort) {
        this.warehouseValidationPort = warehouseValidationPort;
    }

    @Override
    public List<ValidationViolation> validate(OrderValidationRequest request) {
        List<ValidationViolation> violations = new ArrayList<>();
        if (isBlank(request.warehouseCode())) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.INVALID_WAREHOUSE,
                    "warehouseCode",
                    "Warehouse code is required"));
            return violations;
        }
        if (!warehouseValidationPort.isValidWarehouse(request.warehouseCode())) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.INVALID_WAREHOUSE,
                    "warehouseCode",
                    "Invalid or inactive warehouse: " + request.warehouseCode()));
        }
        return violations;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
