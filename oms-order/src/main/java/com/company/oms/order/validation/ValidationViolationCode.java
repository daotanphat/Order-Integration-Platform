package com.company.oms.order.validation;

/**
 * Machine-readable codes for order validation failures.
 */
public enum ValidationViolationCode {
    DUPLICATE_ORDER,
    INVALID_CUSTOMER,
    MISSING_PRODUCT,
    INVALID_QUANTITY,
    INVALID_WAREHOUSE
}
