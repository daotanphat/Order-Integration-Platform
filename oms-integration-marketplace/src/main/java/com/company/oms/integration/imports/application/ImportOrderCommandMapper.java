package com.company.oms.integration.imports.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.api.dto.ImportOrderLineRequestDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.order.api.CreateOrderCommand;
import com.company.oms.order.api.CreateOrderLineCommand;
import com.company.oms.order.validation.OrderLineValidationRequest;
import com.company.oms.order.validation.OrderValidationRequest;
import com.company.oms.shared.messaging.ImportOrderMessage;

@Component
public class ImportOrderCommandMapper {

    public static final String DEFAULT_WAREHOUSE = "MAIN";

    private final ObjectMapper objectMapper;

    public ImportOrderCommandMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ImportOrderRequestDto parseRequest(ImportOrderMessage message) {
        try {
            return objectMapper.readValue(message.payload().orderDataJson(), ImportOrderRequestDto.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid orderDataJson for importId=" + message.importId(), ex);
        }
    }

    public OrderValidationRequest toValidationRequest(ImportOrderMessage message, ImportOrderRequestDto request) {
        return toValidationRequest(message.orderKey(), request);
    }

    public OrderValidationRequest toValidationRequest(String orderKey, ImportOrderRequestDto request) {
        List<OrderLineValidationRequest> lines = request.lines().stream()
                .map(line -> new OrderLineValidationRequest(line.skuCode(), line.quantity()))
                .toList();
        return new OrderValidationRequest(
                orderKey,
                resolveCustomerId(request),
                DEFAULT_WAREHOUSE,
                lines);
    }

    public CreateOrderCommand toCreateCommand(ImportOrderMessage message, ImportOrderRequestDto request) {
        return toCreateCommand(
                message.orderKey(),
                message.importId(),
                message.correlationId(),
                request);
    }

    public CreateOrderCommand toCreateCommand(
            String orderKey,
            UUID importId,
            UUID correlationId,
            ImportOrderRequestDto request) {
        List<CreateOrderLineCommand> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int lineNumber = 1;
        for (ImportOrderLineRequestDto line : request.lines()) {
            BigDecimal unitPrice = new BigDecimal(line.unitPrice());
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(line.quantity()))
                    .setScale(4, RoundingMode.HALF_UP);
            total = total.add(lineTotal);
            lines.add(new CreateOrderLineCommand(
                    lineNumber++,
                    line.skuCode(),
                    line.quantity(),
                    unitPrice,
                    lineTotal,
                    line.channelLineId()));
        }

        try {
            return new CreateOrderCommand(
                    orderKey,
                    request.channel().name(),
                    request.marketplaceAccountId(),
                    request.externalOrderId(),
                    request.currency(),
                    total.setScale(4, RoundingMode.HALF_UP),
                    objectMapper.writeValueAsString(request.buyer()),
                    objectMapper.writeValueAsString(request.shippingAddress()),
                    importId,
                    correlationId,
                    lines);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize order snapshots", ex);
        }
    }

    private static String resolveCustomerId(ImportOrderRequestDto request) {
        if (request.buyer().email() != null && !request.buyer().email().isBlank()) {
            return request.buyer().email();
        }
        if (request.buyer().phone() != null && !request.buyer().phone().isBlank()) {
            return request.buyer().phone();
        }
        return "BUYER:" + request.buyer().name();
    }
}
