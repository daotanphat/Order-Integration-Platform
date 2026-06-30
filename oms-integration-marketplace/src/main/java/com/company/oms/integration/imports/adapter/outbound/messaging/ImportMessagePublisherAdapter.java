package com.company.oms.integration.imports.adapter.outbound.messaging;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.application.ImportMessagePublisher;
import com.company.oms.integration.imports.application.support.OrderKeyBuilder;
import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.platform.outbox.OutboxEntry;
import com.company.oms.platform.outbox.OutboxService;
import com.company.oms.shared.messaging.EventTypes;

@Component
public class ImportMessagePublisherAdapter implements ImportMessagePublisher {

    private static final String AGGREGATE_TYPE = "IMPORT_JOB";

    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    public ImportMessagePublisherAdapter(OutboxService outboxService, ObjectMapper objectMapper) {
        this.outboxService = outboxService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publishImportOrder(ImportJob job, ImportOrderRequestDto request) {
        UUID messageId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("messageId", messageId.toString());
        envelope.put("messageType", EventTypes.IMPORT_ORDER_COMMAND_V1);
        envelope.put("occurredAt", job.createdAt().toString());
        envelope.put("correlationId", job.correlationId() != null ? job.correlationId().toString() : null);
        envelope.put("orderKey", OrderKeyBuilder.build(request));
        envelope.put("importId", job.id().toString());
        envelope.put("retryCount", 0);
        envelope.put("payload", buildPayload(job, request));

        try {
            String payloadJson = objectMapper.writeValueAsString(envelope);
            OutboxEntry outboxEntry = OutboxEntry.newEntry(
                    messageId,
                    AGGREGATE_TYPE,
                    job.id(),
                    EventTypes.IMPORT_ORDER_COMMAND_V1,
                    payloadJson,
                    job.correlationId());
            outboxService.enqueue(outboxEntry);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize import command envelope", ex);
        }
    }

    private Map<String, Object> buildPayload(ImportJob job, ImportOrderRequestDto request) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("importId", job.id().toString());
        payload.put("channel", request.channel().name());
        payload.put("marketplaceAccountId", request.marketplaceAccountId());
        payload.put("externalOrderId", request.externalOrderId());
        payload.put("source", "REST_API");
        payload.put("orderData", request);
        return payload;
    }
}
