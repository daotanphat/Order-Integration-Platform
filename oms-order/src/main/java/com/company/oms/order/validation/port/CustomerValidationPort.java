package com.company.oms.order.validation.port;

/**
 * Port for verifying that a customer reference is known and active.
 */
public interface CustomerValidationPort {

    boolean isValidCustomer(String customerId);
}
