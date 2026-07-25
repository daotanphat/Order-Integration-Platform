package com.company.oms.integration.shopee.adapter.inbound.web;

import java.util.Iterator;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.company.oms.integration.shopee.adapter.outbound.http.ShopeeSignature;
import com.company.oms.integration.shopee.application.ShopeeIngestOrchestrator;
import com.company.oms.integration.shopee.config.ShopeeProperties;

@RestController
@RequestMapping("/internal/integrations/shopee")
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeeWebhookController {

    private static final Logger log = LoggerFactory.getLogger(ShopeeWebhookController.class);
    public static final String SOURCE = "WEBHOOK";

    private final ShopeeProperties properties;
    private final ShopeeIngestOrchestrator orchestrator;
    private final ObjectMapper objectMapper;

    public ShopeeWebhookController(
            ShopeeProperties properties,
            ShopeeIngestOrchestrator orchestrator,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.orchestrator = orchestrator;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> onPush(
            @RequestBody String rawBody,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            HttpServletRequest request) {
        String requestUrl = requestUrl(request);
        if (!ShopeeSignature.verifyPush(properties.partnerKey(), requestUrl, rawBody, authorization)) {
            log.warn("Rejected Shopee push: invalid Authorization signature");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        try {
            JsonNode root = objectMapper.readTree(rawBody == null ? "{}" : rawBody);
            String orderSn = extractOrderSn(root);
            if (orderSn == null || orderSn.isBlank()) {
                log.info("Shopee push ignored: no order_sn in payload code={}", root.path("code").asText());
                return ResponseEntity.ok().build();
            }
            UUID correlationId = UUID.randomUUID();
            orchestrator.ingestOrderSn(orderSn, SOURCE, correlationId);
            return ResponseEntity.ok().build();
        } catch (Exception ex) {
            log.error("Failed to handle Shopee push", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    private static String requestUrl(HttpServletRequest request) {
        StringBuffer url = request.getRequestURL();
        // Prefer public tunnel URL if forwarded by proxy
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        String forwardedHost = request.getHeader("X-Forwarded-Host");
        if (forwardedHost != null && !forwardedHost.isBlank()) {
            String proto = forwardedProto != null && !forwardedProto.isBlank() ? forwardedProto : "https";
            return proto + "://" + forwardedHost + request.getRequestURI();
        }
        return url.toString();
    }

    private static String extractOrderSn(JsonNode root) {
        JsonNode data = root.path("data");
        String direct = text(data, "order_sn");
        if (direct != null) {
            return direct;
        }
        JsonNode orders = data.path("ordersn");
        if (!orders.isMissingNode() && !orders.isNull()) {
            return orders.asText();
        }
        // Some payloads nest items
        JsonNode items = data.path("items");
        if (items.isArray()) {
            for (JsonNode item : items) {
                String sn = text(item, "order_sn");
                if (sn != null) {
                    return sn;
                }
            }
        }
        Iterator<String> fields = data.fieldNames();
        while (fields.hasNext()) {
            String name = fields.next();
            if ("order_sn".equalsIgnoreCase(name) || "ordersn".equalsIgnoreCase(name)) {
                return data.get(name).asText();
            }
        }
        return null;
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
}
