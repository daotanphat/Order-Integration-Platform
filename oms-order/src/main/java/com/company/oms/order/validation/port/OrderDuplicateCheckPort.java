package com.company.oms.order.validation.port;

/**
 * Port for checking whether an order already exists for the given business key.
 * Persistence adapters implement this in a later phase.
 */
public interface OrderDuplicateCheckPort {

    boolean existsByOrderKey(String orderKey);
}
