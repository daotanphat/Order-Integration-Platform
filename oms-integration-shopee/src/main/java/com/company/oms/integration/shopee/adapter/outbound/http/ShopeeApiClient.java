package com.company.oms.integration.shopee.adapter.outbound.http;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import com.company.oms.integration.shopee.config.ShopeeProperties;

@Component
@ConditionalOnProperty(prefix = "oms.shopee", name = "enabled", havingValue = "true")
public class ShopeeApiClient {

    private static final Logger log = LoggerFactory.getLogger(ShopeeApiClient.class);

    private static final String PATH_ORDER_LIST = "/api/v2/order/get_order_list";
    private static final String PATH_ORDER_DETAIL = "/api/v2/order/get_order_detail";
    private static final String PATH_REFRESH_TOKEN = "/api/v2/auth/access_token/get";

    private static final Set<String> AUTH_ERROR_CODES = Set.of(
            "error_auth",
            "error_sign",
            "invalid_acceess_token",
            "invalid_access_token",
            "error_token",
            "access_token_expired");

    private static final long REFRESH_SKEW_SECONDS = 120;

    private final RestClient restClient;
    private final ShopeeProperties properties;
    private final ShopeeTokenStore tokenStore;
    private final ObjectMapper objectMapper;
    private final Object refreshLock = new Object();

    public ShopeeApiClient(
            @Qualifier("shopeeRestClient") RestClient restClient,
            ShopeeProperties properties,
            ShopeeTokenStore tokenStore,
            ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.tokenStore = tokenStore;
        this.objectMapper = objectMapper;
    }

    public List<String> getOrderSns(Instant timeFrom, Instant timeTo) {
        List<String> orderSns = new ArrayList<>();
        String cursor = "";
        boolean more = true;
        while (more) {
            final String requestCursor = cursor;
            JsonNode response = get(PATH_ORDER_LIST, builder -> builder
                    .queryParam("time_range_field", "update_time")
                    .queryParam("time_from", timeFrom.getEpochSecond())
                    .queryParam("time_to", timeTo.getEpochSecond())
                    .queryParam("page_size", 50)
                    .queryParam("cursor", requestCursor));
            JsonNode responseNode = requireOk(response, PATH_ORDER_LIST).path("response");
            JsonNode list = responseNode.path("order_list");
            if (list.isArray()) {
                for (JsonNode item : list) {
                    String orderSn = text(item, "order_sn");
                    if (orderSn != null && !orderSn.isBlank()) {
                        orderSns.add(orderSn);
                    }
                }
            }
            more = responseNode.path("more").asBoolean(false);
            String nextCursor = text(responseNode, "next_cursor");
            cursor = nextCursor == null ? "" : nextCursor;
            if (!more) {
                break;
            }
        }
        return orderSns;
    }

    public JsonNode getOrderDetail(String orderSn) {
        JsonNode response = get(PATH_ORDER_DETAIL, builder -> builder
                .queryParam("order_sn_list", orderSn)
                .queryParam(
                        "response_optional_fields",
                        "buyer_user_id,buyer_username,item_list,recipient_address,payment_method,total_amount,currency"));
        JsonNode list = requireOk(response, PATH_ORDER_DETAIL).path("response").path("order_list");
        if (!list.isArray() || list.isEmpty()) {
            throw new ShopeeApiException("Order detail not found for order_sn=" + orderSn);
        }
        return list.get(0);
    }

    public void ensureValidAccessToken() {
        if (tokenStore.isAccessTokenExpiredOrNearExpiry(Instant.now(), REFRESH_SKEW_SECONDS)) {
            refreshAccessToken();
        }
    }

    public void refreshAccessToken() {
        synchronized (refreshLock) {
            if (!tokenStore.isAccessTokenExpiredOrNearExpiry(Instant.now(), REFRESH_SKEW_SECONDS)
                    && tokenStore.hasAccessToken()) {
                return;
            }
            if (!tokenStore.hasRefreshToken()) {
                throw new ShopeeApiException("Shopee refresh_token is missing; cannot renew access_token");
            }

            long timestamp = Instant.now().getEpochSecond();
            String baseString = properties.partnerId() + PATH_REFRESH_TOKEN + timestamp;
            String sign = ShopeeSignature.signApiRequest(properties.partnerKey(), baseString);

            String uri = UriComponentsBuilder.fromPath(PATH_REFRESH_TOKEN)
                    .queryParam("partner_id", properties.partnerId())
                    .queryParam("timestamp", timestamp)
                    .queryParam("sign", sign)
                    .build(true)
                    .toUriString();

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("refresh_token", tokenStore.refreshToken());
            payload.put("partner_id", parsePartnerId(properties.partnerId()));
            payload.put("shop_id", properties.shopId());

            String body;
            try {
                body = restClient.post()
                        .uri(uri)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(objectMapper.writeValueAsString(payload))
                        .retrieve()
                        .body(String.class);
            } catch (Exception ex) {
                throw new ShopeeApiException("Failed to call Shopee refresh token API", ex);
            }

            JsonNode root;
            try {
                root = objectMapper.readTree(body == null ? "{}" : body);
            } catch (Exception ex) {
                throw new ShopeeApiException("Failed to parse Shopee refresh token response", ex);
            }

            requireOk(root, PATH_REFRESH_TOKEN);

            String accessToken = firstText(root, "access_token", root.path("response"));
            String refreshToken = firstText(root, "refresh_token", root.path("response"));
            long expireIn = firstLong(root, "expire_in", root.path("response"), 14_400L);
            if (accessToken == null || accessToken.isBlank()) {
                throw new ShopeeApiException("Shopee refresh response missing access_token");
            }

            Instant expiresAt = Instant.now().plusSeconds(Math.max(60, expireIn));
            tokenStore.update(accessToken, refreshToken, expiresAt);
            log.info(
                    "Shopee access_token refreshed shopId={} expiresAt={}",
                    properties.shopId(),
                    expiresAt);
        }
    }

    private JsonNode get(String path, QueryCustomizer customizer) {
        ensureValidAccessToken();
        JsonNode response = doGet(path, customizer);
        if (isAuthError(response)) {
            log.warn(
                    "Shopee auth error on {}; refreshing token and retrying once error={}",
                    path,
                    response.path("error").asText());
            refreshAccessToken();
            response = doGet(path, customizer);
        }
        return response;
    }

    private JsonNode doGet(String path, QueryCustomizer customizer) {
        long timestamp = Instant.now().getEpochSecond();
        String accessToken = tokenStore.accessToken();
        if (accessToken == null || accessToken.isBlank()) {
            throw new ShopeeApiException("Shopee access_token is empty");
        }

        String baseString = properties.partnerId()
                + path
                + timestamp
                + accessToken
                + properties.shopId();
        String sign = ShopeeSignature.signApiRequest(properties.partnerKey(), baseString);

        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromPath(path)
                .queryParam("partner_id", properties.partnerId())
                .queryParam("timestamp", timestamp)
                .queryParam("access_token", accessToken)
                .queryParam("shop_id", properties.shopId())
                .queryParam("sign", sign);
        customizer.customize(uriBuilder);

        String body = restClient.get()
                .uri(uriBuilder.build(true).toUriString())
                .retrieve()
                .body(String.class);

        try {
            return objectMapper.readTree(body == null ? "{}" : body);
        } catch (Exception ex) {
            throw new ShopeeApiException("Failed to parse Shopee response for " + path, ex);
        }
    }

    private static boolean isAuthError(JsonNode root) {
        String errorCode = root.path("error").asText("").trim().toLowerCase();
        if (errorCode.isBlank()) {
            return false;
        }
        if (AUTH_ERROR_CODES.contains(errorCode)) {
            return true;
        }
        String message = root.path("message").asText("").toLowerCase();
        return message.contains("access_token") || message.contains("invalid token") || message.contains("token expired");
    }

    private static JsonNode requireOk(JsonNode root, String path) {
        String errorCode = root.path("error").asText("");
        if (!errorCode.isBlank()) {
            String message = root.path("message").asText(errorCode);
            log.warn("Shopee API error path={} error={} message={}", path, errorCode, message);
            throw new ShopeeApiException("Shopee API error on " + path + ": " + errorCode + " - " + message);
        }
        return root;
    }

    private static Object parsePartnerId(String partnerId) {
        try {
            return Long.parseLong(partnerId);
        } catch (NumberFormatException ex) {
            return partnerId;
        }
    }

    private static String firstText(JsonNode root, String field, JsonNode nested) {
        String value = text(root, field);
        if (value != null) {
            return value;
        }
        return text(nested, field);
    }

    private static long firstLong(JsonNode root, String field, JsonNode nested, long defaultValue) {
        if (root != null && root.path(field).isNumber()) {
            return root.path(field).asLong(defaultValue);
        }
        if (nested != null && nested.path(field).isNumber()) {
            return nested.path(field).asLong(defaultValue);
        }
        String asText = firstText(root, field, nested);
        if (asText != null) {
            try {
                return Long.parseLong(asText);
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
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

    @FunctionalInterface
    private interface QueryCustomizer {
        void customize(UriComponentsBuilder builder);
    }
}
