package com.company.oms.order.api;

import java.time.Instant;
import java.util.UUID;

public record OrderSummary(
        UUID id,
        String orderKey,
        String status,
        Instant createdAt
) {
}
