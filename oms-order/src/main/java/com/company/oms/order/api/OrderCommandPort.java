package com.company.oms.order.api;

import java.util.Optional;
import java.util.UUID;

public interface OrderCommandPort {

    OrderSummary createOrder(CreateOrderCommand command);

    void confirmOrder(UUID orderId);

    void cancelOrder(UUID orderId, String reason);

    Optional<OrderSummary> findByOrderKey(String orderKey);
}
