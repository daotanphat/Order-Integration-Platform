package com.company.oms.integration.imports.application;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.inventory.api.InventoryReservationPort;
import com.company.oms.inventory.api.ReserveInventoryCommand;
import com.company.oms.inventory.api.ReserveInventoryLine;
import com.company.oms.order.api.CreateOrderCommand;
import com.company.oms.order.api.OrderCommandPort;
import com.company.oms.order.api.OrderSummary;
import com.company.oms.order.validation.OrderValidationRequest;
import com.company.oms.order.validation.OrderValidationService;
import com.company.oms.order.validation.ValidationViolationCode;
import com.company.oms.order.validation.exception.OrderValidationException;
import com.company.oms.platform.processed.ProcessedEventRepository;
import com.company.oms.shared.messaging.ImportOrderMessage;
import com.company.oms.shared.messaging.PermanentImportProcessingException;
import com.company.oms.shared.messaging.TransientImportProcessingException;

@Component
@Primary
public class ProcessImportOrderHandler implements ImportOrderConsumerHandler {

    public static final String CONSUMER_NAME = "import-order-accepted";

    private static final Logger log = LoggerFactory.getLogger(ProcessImportOrderHandler.class);

    private final ProcessedEventRepository processedEventRepository;
    private final ImportJobService importJobService;
    private final ImportOrderCommandMapper mapper;
    private final OrderValidationService orderValidationService;
    private final OrderCommandPort orderCommandPort;
    private final InventoryReservationPort inventoryReservationPort;

    public ProcessImportOrderHandler(
            ProcessedEventRepository processedEventRepository,
            ImportJobService importJobService,
            ImportOrderCommandMapper mapper,
            OrderValidationService orderValidationService,
            OrderCommandPort orderCommandPort,
            InventoryReservationPort inventoryReservationPort) {
        this.processedEventRepository = processedEventRepository;
        this.importJobService = importJobService;
        this.mapper = mapper;
        this.orderValidationService = orderValidationService;
        this.orderCommandPort = orderCommandPort;
        this.inventoryReservationPort = inventoryReservationPort;
    }

    @Override
    @Transactional
    public void handle(ImportOrderMessage message) {
        if (processedEventRepository.exists(message.messageId(), CONSUMER_NAME)) {
            log.info("Skipping already-processed import message messageId={} importId={}",
                    message.messageId(), message.importId());
            return;
        }

        try {
            importJobService.markProcessing(message.importId());

            ImportOrderRequestDto request = mapper.parseRequest(message);
            OrderValidationRequest validationRequest = mapper.toValidationRequest(message, request);
            orderValidationService.validateOrThrow(validationRequest);

            CreateOrderCommand createCommand = mapper.toCreateCommand(message, request);
            OrderSummary order = createOrderIdempotent(createCommand);
            runConfirmationSaga(message, order, createCommand);

            importJobService.markCompleted(message.importId());
            processedEventRepository.markProcessed(message.messageId(), CONSUMER_NAME);

            log.info(
                    "Import processed successfully importId={} orderId={} orderKey={}",
                    message.importId(),
                    order.id(),
                    order.orderKey());
        } catch (OrderValidationException ex) {
            handleValidationFailure(message, ex);
        } catch (DataIntegrityViolationException ex) {
            handleDuplicate(message, ex);
        } catch (DataAccessException ex) {
            throw new TransientImportProcessingException(
                    "Transient persistence failure for importId=" + message.importId(), ex);
        } catch (PermanentImportProcessingException | TransientImportProcessingException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            importJobService.markFailed(message.importId(), "PROCESSING_ERROR", ex.getMessage());
            throw new PermanentImportProcessingException(
                    "Import processing failed for importId=" + message.importId(), ex);
        }
    }

    private OrderSummary createOrderIdempotent(CreateOrderCommand command) {
        return orderCommandPort.findByOrderKey(command.orderKey())
                .orElseGet(() -> orderCommandPort.createOrder(command));
    }

    private void runConfirmationSaga(
            ImportOrderMessage message, OrderSummary order, CreateOrderCommand command) {
        if ("CONFIRMED".equals(order.status())) {
            return;
        }
        List<ReserveInventoryLine> lines = command.lines().stream()
                .map(line -> new ReserveInventoryLine(line.skuCode(), line.quantity()))
                .toList();
        try {
            inventoryReservationPort.reserve(new ReserveInventoryCommand(order.id(), lines));
            orderCommandPort.confirmOrder(order.id());
        } catch (RuntimeException ex) {
            inventoryReservationPort.release(order.id());
            orderCommandPort.cancelOrder(order.id(), ex.getMessage());
            importJobService.markRejected(message.importId(), "SAGA_FAILED", ex.getMessage());
            processedEventRepository.markProcessed(message.messageId(), CONSUMER_NAME);
            throw new PermanentImportProcessingException(
                    "Order confirmation saga failed for orderId=" + order.id() + ": " + ex.getMessage(),
                    ex);
        }
    }

    private void handleValidationFailure(ImportOrderMessage message, OrderValidationException ex) {
        if (ex.primaryCode() == ValidationViolationCode.DUPLICATE_ORDER) {
            importJobService.markDuplicate(message.importId());
            processedEventRepository.markProcessed(message.messageId(), CONSUMER_NAME);
            throw new PermanentImportProcessingException(ex.getMessage(), ex);
        }
        importJobService.markRejected(message.importId(), ex.primaryCode().name(), ex.getMessage());
        processedEventRepository.markProcessed(message.messageId(), CONSUMER_NAME);
        throw new PermanentImportProcessingException(ex.getMessage(), ex);
    }

    private void handleDuplicate(ImportOrderMessage message, DataIntegrityViolationException ex) {
        importJobService.markDuplicate(message.importId());
        processedEventRepository.markProcessed(message.messageId(), CONSUMER_NAME);
        throw new PermanentImportProcessingException(
                "Duplicate order constraint for importId=" + message.importId(), ex);
    }
}
