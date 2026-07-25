package com.company.oms.order.adapter.outbound.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.order.api.CreateOrderCommand;
import com.company.oms.order.api.CreateOrderLineCommand;
import com.company.oms.order.api.OrderCommandPort;
import com.company.oms.order.api.OrderSummary;
import com.company.oms.order.domain.OrderStatus;

@Component
public class OrderCommandPortAdapter implements OrderCommandPort {

    private final OrderJpaRepository orderJpaRepository;

    public OrderCommandPortAdapter(OrderJpaRepository orderJpaRepository) {
        this.orderJpaRepository = orderJpaRepository;
    }

    @Override
    @Transactional
    public OrderSummary createOrder(CreateOrderCommand command) {
        Instant now = Instant.now();
        OrderJpaEntity entity = new OrderJpaEntity();
        entity.setId(UUID.randomUUID());
        entity.setOrderKey(command.orderKey());
        entity.setChannel(command.channel());
        entity.setMarketplaceAccountId(command.marketplaceAccountId());
        entity.setExternalOrderId(command.externalOrderId());
        entity.setStatus(OrderStatus.RECEIVED.name());
        entity.setCurrency(command.currency());
        entity.setTotalAmount(command.totalAmount());
        entity.setBuyerSnapshot(command.buyerSnapshotJson());
        entity.setShippingAddress(command.shippingAddressJson());
        entity.setImportJobId(command.importJobId());
        entity.setCorrelationId(command.correlationId());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        for (CreateOrderLineCommand lineCommand : command.lines()) {
            OrderLineJpaEntity line = new OrderLineJpaEntity();
            line.setId(UUID.randomUUID());
            line.setLineNumber((short) lineCommand.lineNumber());
            line.setSkuCode(lineCommand.skuCode());
            line.setQuantity(lineCommand.quantity());
            line.setUnitPrice(lineCommand.unitPrice());
            line.setLineTotal(lineCommand.lineTotal());
            line.setChannelLineId(lineCommand.channelLineId());
            line.setLineStatus("OPEN");
            line.setCreatedAt(now);
            entity.addLine(line);
        }

        OrderJpaEntity saved = orderJpaRepository.save(entity);
        return toSummary(saved);
    }

    @Override
    @Transactional
    public void confirmOrder(UUID orderId) {
        OrderJpaEntity entity = orderJpaRepository.findById(orderId)
                .orElseThrow(() -> new IllegalStateException("Order not found: " + orderId));
        entity.setStatus(OrderStatus.CONFIRMED.name());
        entity.setConfirmedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());
        orderJpaRepository.save(entity);
    }

    @Override
    @Transactional
    public void cancelOrder(UUID orderId, String reason) {
        OrderJpaEntity entity = orderJpaRepository.findById(orderId)
                .orElseThrow(() -> new IllegalStateException("Order not found: " + orderId));
        entity.setStatus(OrderStatus.CANCELLED.name());
        entity.setUpdatedAt(Instant.now());
        orderJpaRepository.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderSummary> findByOrderKey(String orderKey) {
        return orderJpaRepository.findByOrderKey(orderKey).map(this::toSummary);
    }

    private OrderSummary toSummary(OrderJpaEntity entity) {
        return new OrderSummary(entity.getId(), entity.getOrderKey(), entity.getStatus(), entity.getCreatedAt());
    }
}
