package com.company.oms.order.validation;

/**
 * Orchestrates all {@link OrderValidator} implementations for import-order business rules.
 */
public interface OrderValidationService {

    OrderValidationResult validate(OrderValidationRequest request);

    void validateOrThrow(OrderValidationRequest request);
}
