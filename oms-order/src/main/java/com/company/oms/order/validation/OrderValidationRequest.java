package com.company.oms.order.validation;

import java.util.List;

/**
 * Canonical input for business-order validation (Zone B).
 * Populated by the import pipeline mapper, not the REST DTO directly.
 */
public record OrderValidationRequest(
        String orderKey,
        String customerId,
        String warehouseCode,
        List<OrderLineValidationRequest> lines
) {
}
