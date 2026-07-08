package com.company.oms.integration.imports.adapter.outbound.messaging;

import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.application.support.OrderKeyBuilder;
import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.shared.messaging.EventTypes;
import com.company.oms.shared.messaging.ImportOrderCommandPayload;
import com.company.oms.shared.messaging.ImportOrderMessage;

public final class ImportOrderMessageFactory {

    private static final String SOURCE_REST_API = "REST_API";

    private ImportOrderMessageFactory() {
    }

    public static ImportOrderMessage create(
            ImportJob job,
            ImportOrderRequestDto request,
            UUID messageId,
            ObjectMapper objectMapper) {
        try {
            String orderDataJson = objectMapper.writeValueAsString(request);
            ImportOrderCommandPayload payload = new ImportOrderCommandPayload(
                    job.id(),
                    request.channel().name(),
                    request.marketplaceAccountId(),
                    request.externalOrderId(),
                    SOURCE_REST_API,
                    orderDataJson);

            return new ImportOrderMessage(
                    messageId,
                    EventTypes.IMPORT_ORDER_COMMAND_V1,
                    job.createdAt(),
                    job.correlationId(),
                    OrderKeyBuilder.build(request),
                    job.id(),
                    0,
                    payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize import order request", ex);
        }
    }
}
