package com.company.oms.order.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CreateOrderCommand(
        String orderKey,
        String channel,
        String marketplaceAccountId,
        String externalOrderId,
        String currency,
        BigDecimal totalAmount,
        String buyerSnapshotJson,
        String shippingAddressJson,
        UUID importJobId,
        UUID correlationId,
        List<CreateOrderLineCommand> lines
) {
}
