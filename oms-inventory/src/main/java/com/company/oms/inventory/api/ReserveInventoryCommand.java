package com.company.oms.inventory.api;

import java.util.List;
import java.util.UUID;

public record ReserveInventoryCommand(
        UUID orderId,
        List<ReserveInventoryLine> lines
) {
}
