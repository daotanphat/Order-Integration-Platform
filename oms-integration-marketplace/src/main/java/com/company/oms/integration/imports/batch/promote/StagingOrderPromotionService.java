package com.company.oms.integration.imports.batch.promote;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.application.ImportOrderCommandMapper;
import com.company.oms.integration.imports.application.support.OrderKeyBuilder;
import com.company.oms.integration.imports.batch.persistence.StagingImportRow;
import com.company.oms.integration.imports.batch.persistence.StagingImportRowRepository;
import com.company.oms.integration.imports.tracking.application.ImportJobTrackingService;
import com.company.oms.integration.imports.tracking.domain.ImportJobTracking;
import com.company.oms.order.api.CreateOrderCommand;
import com.company.oms.order.api.OrderCommandPort;
import com.company.oms.order.api.OrderSummary;
import com.company.oms.order.validation.OrderValidationService;
import com.company.oms.order.validation.exception.OrderValidationException;

/**
 * Promotes a staged bulk row into an OMS order (Feature B).
 */
@Service
public class StagingOrderPromotionService {

    private static final Logger log = LoggerFactory.getLogger(StagingOrderPromotionService.class);

    private final StagingImportRowRepository stagingRepository;
    private final ImportJobTrackingService trackingService;
    private final ImportOrderCommandMapper mapper;
    private final OrderValidationService orderValidationService;
    private final OrderCommandPort orderCommandPort;
    private final ObjectMapper objectMapper;

    public StagingOrderPromotionService(
            StagingImportRowRepository stagingRepository,
            ImportJobTrackingService trackingService,
            ImportOrderCommandMapper mapper,
            OrderValidationService orderValidationService,
            OrderCommandPort orderCommandPort,
            ObjectMapper objectMapper) {
        this.stagingRepository = stagingRepository;
        this.trackingService = trackingService;
        this.mapper = mapper;
        this.orderValidationService = orderValidationService;
        this.orderCommandPort = orderCommandPort;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void promote(StagingImportRow row) {
        try {
            ImportOrderRequestDto request = objectMapper.readValue(row.rawDataJson(), ImportOrderRequestDto.class);
            String orderKey = OrderKeyBuilder.build(request);
            ImportJobTracking tracking = trackingService.getRequired(row.batchId());

            orderValidationService.validateOrThrow(mapper.toValidationRequest(orderKey, request));
            CreateOrderCommand command = mapper.toCreateCommand(
                    orderKey,
                    row.batchId(),
                    tracking.correlationId(),
                    request);
            OrderSummary order = orderCommandPort.findByOrderKey(orderKey)
                    .orElseGet(() -> orderCommandPort.createOrder(command));
            if (!"CONFIRMED".equals(order.status())) {
                orderCommandPort.confirmOrder(order.id());
            }
            stagingRepository.markPromoted(row.batchId(), row.rowNum());
            log.debug(
                    "Promoted staging row batchId={} rowNum={} orderKey={}",
                    row.batchId(),
                    row.rowNum(),
                    orderKey);
        } catch (OrderValidationException | DataIntegrityViolationException | IllegalArgumentException ex) {
            stagingRepository.markPromoteFailed(row.batchId(), row.rowNum(), ex.getMessage());
            log.warn(
                    "Staging promote rejected batchId={} rowNum={}: {}",
                    row.batchId(),
                    row.rowNum(),
                    ex.getMessage());
        } catch (Exception ex) {
            stagingRepository.markPromoteFailed(row.batchId(), row.rowNum(), ex.getMessage());
            log.error("Staging promote failed batchId={} rowNum={}", row.batchId(), row.rowNum(), ex);
        }
    }
}
