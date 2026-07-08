package com.company.oms.integration.imports.adapter.outbound.messaging;

import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.application.ImportMessagePublisher;
import com.company.oms.integration.imports.domain.model.ImportJob;
import com.company.oms.platform.outbox.OutboxEntry;
import com.company.oms.platform.outbox.OutboxService;
import com.company.oms.shared.messaging.EventTypes;
import com.company.oms.shared.messaging.ImportOrderMessage;
import com.company.oms.shared.messaging.MessageHeaders;

@Component
public class ImportMessagePublisherAdapter implements ImportMessagePublisher {

    private final OutboxService outboxService;
    private final ObjectMapper objectMapper;

    public ImportMessagePublisherAdapter(OutboxService outboxService, ObjectMapper objectMapper) {
        this.outboxService = outboxService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publishImportOrder(ImportJob job, ImportOrderRequestDto request) {
        UUID messageId = UUID.randomUUID();
        ImportOrderMessage message = ImportOrderMessageFactory.create(job, request, messageId, objectMapper);

        try {
            String payloadJson = objectMapper.writeValueAsString(message);
            OutboxEntry outboxEntry = OutboxEntry.newEntry(
                    messageId,
                    MessageHeaders.AGGREGATE_TYPE_IMPORT_JOB,
                    job.id(),
                    EventTypes.IMPORT_ORDER_COMMAND_V1,
                    payloadJson,
                    job.correlationId());
            outboxService.enqueue(outboxEntry);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize import command envelope", ex);
        }
    }
}
