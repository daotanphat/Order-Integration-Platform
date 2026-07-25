package com.company.oms.inventory.api;

public record ReserveInventoryLine(
        String skuCode,
        int quantity
) {
}
