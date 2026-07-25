package com.company.oms.integration.shopee.application.mapping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.company.oms.integration.imports.api.dto.BuyerRequestDto;
import com.company.oms.integration.imports.api.dto.ImportOrderLineRequestDto;
import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.api.dto.PaymentRequestDto;
import com.company.oms.integration.imports.api.dto.ShippingAddressRequestDto;
import com.company.oms.integration.shopee.config.ShopeeProperties;
import com.company.oms.shared.domain.Channel;

@Component
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeeOrderMapper {

    private final ShopeeProperties properties;

    public ShopeeOrderMapper(ShopeeProperties properties) {
        this.properties = properties;
    }

    public ImportOrderRequestDto toImportRequest(JsonNode order) {
        String orderSn = requiredText(order, "order_sn");
        List<ImportOrderLineRequestDto> lines = mapLines(order.path("item_list"));
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("Shopee order has no item_list: " + orderSn);
        }

        JsonNode recipient = order.path("recipient_address");
        String buyerName = firstNonBlank(
                text(recipient, "name"),
                text(order, "buyer_username"),
                "Shopee Buyer");
        String phone = firstNonBlank(text(recipient, "phone"), "0000000000");
        String line1 = firstNonBlank(
                text(recipient, "full_address"),
                text(recipient, "address"),
                "Unknown address");
        String city = firstNonBlank(text(recipient, "city"), text(recipient, "state"), "Unknown");
        String postal = firstNonBlank(text(recipient, "zipcode"), "000000");
        String country = normalizeCountry(firstNonBlank(
                text(recipient, "region"),
                properties.defaultCountry()));

        String currency = firstNonBlank(text(order, "currency"), "VND");
        if (currency.length() != 3) {
            currency = "VND";
        }

        String paidAmount = money(order.path("total_amount"));
        String paymentMethod = firstNonBlank(text(order, "payment_method"), "SHOPEE");

        return new ImportOrderRequestDto(
                Channel.SHOPEE,
                String.valueOf(properties.shopId()),
                orderSn,
                currency,
                lines,
                new BuyerRequestDto(buyerName, phone, null),
                new ShippingAddressRequestDto(line1, null, city, postal, country),
                new PaymentRequestDto(paymentMethod, paidAmount));
    }

    private List<ImportOrderLineRequestDto> mapLines(JsonNode itemList) {
        List<ImportOrderLineRequestDto> lines = new ArrayList<>();
        if (!itemList.isArray()) {
            return lines;
        }
        for (JsonNode item : itemList) {
            String sku = firstNonBlank(
                    text(item, "model_sku"),
                    text(item, "item_sku"),
                    text(item, "model_id"),
                    text(item, "item_id"));
            if (sku == null) {
                throw new IllegalArgumentException("Shopee item missing sku fields");
            }
            int quantity = item.path("model_quantity_purchased").asInt(item.path("quantity_purchased").asInt(0));
            if (quantity <= 0) {
                quantity = 1;
            }
            String unitPrice = money(item.path("model_discounted_price").isMissingNode()
                    || item.path("model_discounted_price").isNull()
                    ? item.path("model_original_price")
                    : item.path("model_discounted_price"));
            if (unitPrice == null) {
                unitPrice = "0";
            }
            String channelLineId = firstNonBlank(
                    text(item, "order_item_id"),
                    text(item, "item_id"));
            lines.add(new ImportOrderLineRequestDto(sku, quantity, unitPrice, channelLineId));
        }
        return lines;
    }

    private static String money(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return BigDecimal.valueOf(node.asDouble()).setScale(2, RoundingMode.HALF_UP).toPlainString();
        }
        String text = node.asText();
        if (text == null || text.isBlank()) {
            return null;
        }
        return new BigDecimal(text).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String normalizeCountry(String raw) {
        if (raw == null || raw.isBlank()) {
            return "VN";
        }
        String trimmed = raw.trim();
        if (trimmed.length() == 2) {
            return trimmed.toUpperCase();
        }
        return switch (trimmed.toUpperCase()) {
            case "VIETNAM", "VIET NAM", "VN" -> "VN";
            case "SINGAPORE", "SG" -> "SG";
            case "THAILAND", "TH" -> "TH";
            case "MALAYSIA", "MY" -> "MY";
            case "PHILIPPINES", "PH" -> "PH";
            case "INDONESIA", "ID" -> "ID";
            default -> trimmed.substring(0, Math.min(2, trimmed.length())).toUpperCase();
        };
    }

    private static String requiredText(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null) {
            throw new IllegalArgumentException("Missing required Shopee field: " + field);
        }
        return value;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        String text = value.asText();
        return text == null || text.isBlank() ? null : text;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
