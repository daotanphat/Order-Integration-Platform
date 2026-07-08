package com.company.oms.order.validation;

import java.util.List;

/**
 * Single-responsibility validator invoked by {@link OrderValidationService}.
 */
public interface OrderValidator {

    List<ValidationViolation> validate(OrderValidationRequest request);
}
