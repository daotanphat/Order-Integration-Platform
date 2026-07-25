package com.company.oms.inventory.api;

import java.util.UUID;

public interface InventoryReservationPort {

    void reserve(ReserveInventoryCommand command);

    void release(UUID orderId);
}
