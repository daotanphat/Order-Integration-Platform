package com.company.oms.shared.messaging;

import java.util.UUID;

/**
 * Business payload carried inside {@link ImportOrderMessage}.
 */
public record ImportOrderCommandPayload(
        UUID importId,
        String channel,
        String marketplaceAccountId,
        String externalOrderId,
        String source,
        String orderDataJson
) {
}
