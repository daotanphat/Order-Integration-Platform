package com.company.oms.integration.imports.application.support;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.shared.domain.Channel;

public final class OrderKeyBuilder {

    private OrderKeyBuilder() {
    }

    public static String build(Channel channel, String marketplaceAccountId, String externalOrderId) {
        String account = channel == Channel.WEBSITE ? "WEB" : nullToEmpty(marketplaceAccountId);
        return channel.name() + ":" + account + ":" + externalOrderId;
    }

    public static String build(ImportOrderRequestDto request) {
        return build(request.channel(), request.marketplaceAccountId(), request.externalOrderId());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
