package com.company.oms.integration.shopee.config;

import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.company.oms.platform.security.ApiClientContext;
import com.company.oms.platform.security.ApiScopes;

@Configuration
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(ShopeeProperties.class)
public class ShopeeIntegrationConfig {

    @Bean
    RestClient shopeeRestClient(ShopeeProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.baseUrl())
                .build();
    }

    @Bean
    ApiClientContext shopeeIngestApiClient(ShopeeProperties properties) {
        return ApiClientContext.from(
                properties.apiClientId(),
                "shopee-ingest",
                List.of(ApiScopes.ORDERS_IMPORT, ApiScopes.ORDERS_IMPORT_BATCH));
    }
}
