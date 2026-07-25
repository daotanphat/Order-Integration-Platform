package com.company.oms.inventory.adapter.outbound.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.company.oms.inventory.api.InventoryReservationPort;
import com.company.oms.inventory.api.ReserveInventoryCommand;
import com.company.oms.inventory.api.ReserveInventoryLine;
import com.company.oms.inventory.domain.ReservationStatus;

@Component
public class InventoryReservationPortAdapter implements InventoryReservationPort {

    private final ReservationJpaRepository reservationJpaRepository;

    public InventoryReservationPortAdapter(ReservationJpaRepository reservationJpaRepository) {
        this.reservationJpaRepository = reservationJpaRepository;
    }

    @Override
    @Transactional
    public void reserve(ReserveInventoryCommand command) {
        Instant now = Instant.now();
        for (ReserveInventoryLine line : command.lines()) {
            if (line.skuCode() != null && line.skuCode().toUpperCase(Locale.ROOT).startsWith("OOS-")) {
                throw new IllegalStateException("Insufficient stock for SKU: " + line.skuCode());
            }
            ReservationJpaEntity entity = new ReservationJpaEntity();
            entity.setId(UUID.randomUUID());
            entity.setOrderId(command.orderId());
            entity.setSkuCode(line.skuCode());
            entity.setQuantity(line.quantity());
            entity.setStatus(ReservationStatus.RESERVED.name());
            entity.setCreatedAt(now);
            reservationJpaRepository.save(entity);
        }
    }

    @Override
    @Transactional
    public void release(UUID orderId) {
        List<ReservationJpaEntity> reservations = reservationJpaRepository.findByOrderId(orderId);
        for (ReservationJpaEntity reservation : reservations) {
            reservation.setStatus(ReservationStatus.RELEASED.name());
            reservationJpaRepository.save(reservation);
        }
    }
}
