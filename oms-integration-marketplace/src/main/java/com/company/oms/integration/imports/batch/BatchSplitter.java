package com.company.oms.integration.imports.batch;

import com.company.oms.integration.imports.batch.config.BatchImportProperties;
import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.model.BatchImportOrderItem;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Splits a bulk import job into JDBC-sized chunks (500–1,000 orders each).
 */
@Component
public class BatchSplitter {

    private final BatchImportProperties properties;

    public BatchSplitter(BatchImportProperties properties) {
        this.properties = properties;
    }

    public List<BatchChunk> split(UUID importJobId, List<BatchImportOrderItem> orders) {
        validateJobSize(orders.size());

        int chunkSize = properties.chunkSize();
        List<BatchChunk> chunks = new ArrayList<>();
        int chunkIndex = 0;

        for (int offset = 0; offset < orders.size(); offset += chunkSize) {
            int end = Math.min(offset + chunkSize, orders.size());
            List<BatchImportOrderItem> slice = List.copyOf(orders.subList(offset, end));
            chunks.add(new BatchChunk(importJobId, chunkIndex, offset, end, slice));
            chunkIndex++;
        }
        return chunks;
    }

    private void validateJobSize(int orderCount) {
        if (orderCount < properties.minJobSize()) {
            throw new IllegalArgumentException(
                    "Import job must contain at least " + properties.minJobSize() + " orders, got " + orderCount);
        }
        if (orderCount > properties.maxJobSize()) {
            throw new IllegalArgumentException(
                    "Import job must contain at most " + properties.maxJobSize() + " orders, got " + orderCount);
        }
    }
}
