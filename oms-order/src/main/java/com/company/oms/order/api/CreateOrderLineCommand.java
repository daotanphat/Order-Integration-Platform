package com.company.oms.order.api;

import java.math.BigDecimal;

public record CreateOrderLineCommand(
        int lineNumber,
        String skuCode,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal,
        String channelLineId
) {
}
