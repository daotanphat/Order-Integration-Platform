package com.company.oms.integration.shopee.application;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.company.oms.integration.imports.api.dto.ImportAcceptedResponseDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.application.ImportAcceptanceService;
import com.company.oms.integration.shopee.adapter.outbound.http.ShopeeApiClient;
import com.company.oms.integration.shopee.adapter.outbound.http.ShopeeApiException;
import com.company.oms.integration.shopee.application.mapping.ShopeeOrderMapper;
import com.company.oms.integration.shopee.config.ShopeeProperties;
import com.company.oms.platform.security.ApiClientContext;
import com.company.oms.shared.exception.DuplicateImportException;

@Service
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeeIngestOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(ShopeeIngestOrchestrator.class);

    private final ShopeeApiClient apiClient;
    private final ShopeeOrderMapper mapper;
    private final ImportAcceptanceService importAcceptanceService;
    private final ApiClientContext ingestClient;
    private final ShopeeProperties properties;

    public ShopeeIngestOrchestrator(
            ShopeeApiClient apiClient,
            ShopeeOrderMapper mapper,
            ImportAcceptanceService importAcceptanceService,
            @Qualifier("shopeeIngestApiClient") ApiClientContext ingestClient,
            ShopeeProperties properties) {
        this.apiClient = apiClient;
        this.mapper = mapper;
        this.importAcceptanceService = importAcceptanceService;
        this.ingestClient = ingestClient;
        this.properties = properties;
    }

    public IngestResult ingestOrderSn(String orderSn, String source, UUID correlationId) {
        String idempotencyKey = idempotencyKey(orderSn);
        UUID correlation = correlationId != null ? correlationId : UUID.randomUUID();
        try {
            JsonNode detail = apiClient.getOrderDetail(orderSn);
            ImportOrderRequestDto request = mapper.toImportRequest(detail);
            ImportAcceptedResponseDto accepted = importAcceptanceService.acceptOrder(
                    request, idempotencyKey, ingestClient, correlation);
            log.info(
                    "Shopee ingest accepted source={} orderSn={} importId={} correlationId={}",
                    source,
                    orderSn,
                    accepted.importId(),
                    accepted.correlationId());
            return IngestResult.accepted(orderSn, accepted.importId(), accepted.correlationId());
        } catch (DuplicateImportException ex) {
            log.info(
                    "Shopee ingest duplicate source={} orderSn={} existingImportId={}",
                    source,
                    orderSn,
                    ex.getExistingImportId());
            return IngestResult.duplicate(orderSn, ex.getExistingImportId());
        } catch (IllegalArgumentException | ShopeeApiException ex) {
            log.warn("Shopee ingest skipped source={} orderSn={}: {}", source, orderSn, ex.getMessage());
            return IngestResult.skipped(orderSn, ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Shopee ingest failed source={} orderSn={}", source, orderSn, ex);
            return IngestResult.failed(orderSn, ex.getMessage());
        }
    }

    public String idempotencyKey(String orderSn) {
        return "shopee:" + properties.shopId() + ":" + orderSn;
    }

    public record IngestResult(String orderSn, Status status, UUID importId, UUID correlationId, String message) {
        public enum Status {
            ACCEPTED,
            DUPLICATE,
            SKIPPED,
            FAILED
        }

        static IngestResult accepted(String orderSn, UUID importId, UUID correlationId) {
            return new IngestResult(orderSn, Status.ACCEPTED, importId, correlationId, null);
        }

        static IngestResult duplicate(String orderSn, UUID importId) {
            return new IngestResult(orderSn, Status.DUPLICATE, importId, null, "already accepted");
        }

        static IngestResult skipped(String orderSn, String message) {
            return new IngestResult(orderSn, Status.SKIPPED, null, null, message);
        }

        static IngestResult failed(String orderSn, String message) {
            return new IngestResult(orderSn, Status.FAILED, null, null, message);
        }
    }
}
