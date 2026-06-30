package com.company.oms.platform.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxRepository {

    void save(OutboxEntry entry);

    List<OutboxEntry> findUnsent(int batchSize);

    void markSent(UUID id, Instant sentAt);

    void markFailed(UUID id, String error);
}
