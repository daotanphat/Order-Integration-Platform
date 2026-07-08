package com.company.oms.order.validation;

/**
 * Single order line submitted for business validation.
 */
public record OrderLineValidationRequest(
        String skuCode,
        int quantity
) {
}
