package com.company.oms.platform.processed;

import java.util.UUID;

public interface ProcessedEventRepository {

    boolean exists(UUID eventId, String consumerName);

    void markProcessed(UUID eventId, String consumerName);
}
