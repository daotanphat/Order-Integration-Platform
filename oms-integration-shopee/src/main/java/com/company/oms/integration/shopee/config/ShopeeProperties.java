package com.company.oms.integration.shopee.config;

import java.util.UUID;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "oms.shopee")
public record ShopeeProperties(
        boolean enabled,
        String partnerId,
        String partnerKey,
        long shopId,
        String accessToken,
        String refreshToken,
        String baseUrl,
        long pollIntervalMs,
        int overlapMinutes,
        int initialLookbackHours,
        UUID apiClientId,
        String defaultCountry
) {
    public ShopeeProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://partner.test-stable.shopeemobile.com";
        }
        if (pollIntervalMs <= 0) {
            pollIntervalMs = 600_000L;
        }
        if (overlapMinutes <= 0) {
            overlapMinutes = 15;
        }
        if (initialLookbackHours <= 0) {
            initialLookbackHours = 24;
        }
        if (apiClientId == null) {
            apiClientId = UUID.fromString("01940000-0000-7000-8000-000000000002");
        }
        if (defaultCountry == null || defaultCountry.isBlank()) {
            defaultCountry = "VN";
        }
        if (partnerId == null) {
            partnerId = "";
        }
        if (partnerKey == null) {
            partnerKey = "";
        }
        if (accessToken == null) {
            accessToken = "";
        }
        if (refreshToken == null) {
            refreshToken = "";
        }
    }

    public boolean credentialsConfigured() {
        return !partnerId.isBlank()
                && !partnerKey.isBlank()
                && shopId > 0
                && (!accessToken.isBlank() || !refreshToken.isBlank());
    }
}
