package com.company.oms.integration.imports.batch.failure;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.batch.failure.persistence.BatchChunkFailureJpaEntity;
import com.company.oms.integration.imports.batch.model.BatchImportOrderItem;

@Component
public class DataFailureCsvExporter {

    private static final String HEADER = String.join(
            ",",
            "row_num",
            "channel",
            "marketplace_account_id",
            "external_order_id",
            "currency",
            "sku_code",
            "quantity",
            "unit_price",
            "channel_line_id",
            "buyer_name",
            "buyer_phone",
            "buyer_email",
            "ship_line1",
            "ship_line2",
            "ship_city",
            "ship_postal_code",
            "ship_country",
            "payment_method",
            "paid_amount",
            "error_code",
            "error_message",
            "chunk_index",
            "import_job_id");

    private final ChunkFailureLedger failureLedger;
    private final ObjectMapper objectMapper;

    public DataFailureCsvExporter(ChunkFailureLedger failureLedger, ObjectMapper objectMapper) {
        this.failureLedger = failureLedger;
        this.objectMapper = objectMapper;
    }

    public String exportCsv(UUID importJobId) {
        List<BatchChunkFailureJpaEntity> failures = failureLedger.findDataFailures(importJobId);
        StringWriter out = new StringWriter();
        out.write(HEADER);
        out.write('\n');
        for (BatchChunkFailureJpaEntity failure : failures) {
            List<BatchImportOrderItem> items = failureLedger.toChunk(failure).items();
            for (BatchImportOrderItem item : items) {
                try {
                    appendOrderLines(out, item, failure);
                } catch (IOException ex) {
                    throw new IllegalStateException("Failed to build DATA failure CSV", ex);
                }
            }
        }
        return out.toString();
    }

    private void appendOrderLines(
            StringWriter out, BatchImportOrderItem item, BatchChunkFailureJpaEntity failure) throws IOException {
        JsonNode order = objectMapper.readTree(
                item.rawPayloadJson() == null || item.rawPayloadJson().isBlank()
                        ? "{}"
                        : item.rawPayloadJson());
        JsonNode lines = order.path("lines");
        if (!lines.isArray() || lines.isEmpty()) {
            writeRow(out, item.rowNum(), order, null, failure);
            return;
        }
        for (JsonNode line : lines) {
            writeRow(out, item.rowNum(), order, line, failure);
        }
    }

    private void writeRow(
            StringWriter out,
            int rowNum,
            JsonNode order,
            JsonNode line,
            BatchChunkFailureJpaEntity failure) {
        JsonNode buyer = order.path("buyer");
        JsonNode shipping = order.path("shippingAddress");
        JsonNode payment = order.path("payment");
        out.write(csv(String.valueOf(rowNum)));
        out.write(',');
        out.write(csv(text(order, "channel")));
        out.write(',');
        out.write(csv(text(order, "marketplaceAccountId")));
        out.write(',');
        out.write(csv(text(order, "externalOrderId")));
        out.write(',');
        out.write(csv(text(order, "currency")));
        out.write(',');
        out.write(csv(line == null ? "" : text(line, "skuCode")));
        out.write(',');
        out.write(csv(line == null ? "" : text(line, "quantity")));
        out.write(',');
        out.write(csv(line == null ? "" : text(line, "unitPrice")));
        out.write(',');
        out.write(csv(line == null ? "" : text(line, "channelLineId")));
        out.write(',');
        out.write(csv(text(buyer, "name")));
        out.write(',');
        out.write(csv(text(buyer, "phone")));
        out.write(',');
        out.write(csv(text(buyer, "email")));
        out.write(',');
        out.write(csv(text(shipping, "line1")));
        out.write(',');
        out.write(csv(text(shipping, "line2")));
        out.write(',');
        out.write(csv(text(shipping, "city")));
        out.write(',');
        out.write(csv(text(shipping, "postalCode")));
        out.write(',');
        out.write(csv(text(shipping, "country")));
        out.write(',');
        out.write(csv(text(payment, "method")));
        out.write(',');
        out.write(csv(text(payment, "paidAmount")));
        out.write(',');
        out.write(csv(nullToEmpty(failure.getErrorCode())));
        out.write(',');
        out.write(csv(nullToEmpty(failure.getErrorMessage())));
        out.write(',');
        out.write(csv(String.valueOf(failure.getChunkIndex())));
        out.write(',');
        out.write(csv(failure.getImportJobId().toString()));
        out.write('\n');
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        return value.asText("");
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String csv(String value) {
        String v = value == null ? "" : value;
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }
}
