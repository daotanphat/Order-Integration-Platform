package com.company.oms.order.validation;

import com.company.oms.order.validation.port.ProductCatalogPort;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class MissingProductValidator implements OrderValidator {

    private final ProductCatalogPort productCatalogPort;

    public MissingProductValidator(ProductCatalogPort productCatalogPort) {
        this.productCatalogPort = productCatalogPort;
    }

    @Override
    public List<ValidationViolation> validate(OrderValidationRequest request) {
        List<ValidationViolation> violations = new ArrayList<>();
        if (request.lines() == null || request.lines().isEmpty()) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.MISSING_PRODUCT,
                    "lines",
                    "At least one order line is required"));
            return violations;
        }

        Set<String> requestedSkus = request.lines().stream()
                .map(OrderLineValidationRequest::skuCode)
                .filter(sku -> sku != null && !sku.isBlank())
                .collect(Collectors.toCollection(HashSet::new));

        if (requestedSkus.isEmpty()) {
            violations.add(new ValidationViolation(
                    ValidationViolationCode.MISSING_PRODUCT,
                    "lines.skuCode",
                    "Each order line must include a SKU code"));
            return violations;
        }

        Set<String> existingSkus = productCatalogPort.findExistingSkuCodes(requestedSkus);
        for (String skuCode : requestedSkus) {
            if (!existingSkus.contains(skuCode)) {
                violations.add(new ValidationViolation(
                        ValidationViolationCode.MISSING_PRODUCT,
                        "lines.skuCode",
                        "Product not found for SKU: " + skuCode));
            }
        }
        return violations;
    }
}
