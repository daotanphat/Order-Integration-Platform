package com.company.oms.order.validation.port;

/**
 * Port for verifying that a warehouse code is known and can fulfill orders.
 */
public interface WarehouseValidationPort {

    boolean isValidWarehouse(String warehouseCode);
}
