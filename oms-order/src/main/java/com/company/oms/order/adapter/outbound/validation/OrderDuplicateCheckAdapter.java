package com.company.oms.order.adapter.outbound.validation;

import org.springframework.stereotype.Component;

import com.company.oms.order.adapter.outbound.persistence.OrderJpaRepository;
import com.company.oms.order.validation.port.OrderDuplicateCheckPort;

@Component
public class OrderDuplicateCheckAdapter implements OrderDuplicateCheckPort {

    private final OrderJpaRepository orderJpaRepository;

    public OrderDuplicateCheckAdapter(OrderJpaRepository orderJpaRepository) {
        this.orderJpaRepository = orderJpaRepository;
    }

    @Override
    public boolean existsByOrderKey(String orderKey) {
        return orderJpaRepository.existsByOrderKey(orderKey);
    }
}
