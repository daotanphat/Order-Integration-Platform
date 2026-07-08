package com.company.oms.order.validation;

import com.company.oms.order.validation.exception.OrderValidationException;

import java.util.ArrayList;
import java.util.List;

public class OrderValidationServiceImpl implements OrderValidationService {

    private final List<OrderValidator> validators;

    public OrderValidationServiceImpl(List<OrderValidator> validators) {
        this.validators = List.copyOf(validators);
    }

    @Override
    public OrderValidationResult validate(OrderValidationRequest request) {
        OrderValidationResult.Builder result = OrderValidationResult.builder();
        for (OrderValidator validator : validators) {
            result.addAll(validator.validate(request));
        }
        return result.build();
    }

    @Override
    public void validateOrThrow(OrderValidationRequest request) {
        OrderValidationResult result = validate(request);
        if (!result.isValid()) {
            throw OrderValidationException.fromViolations(new ArrayList<>(result.violations()));
        }
    }
}
