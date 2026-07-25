package com.company.oms.integration.shopee.adapter.outbound.http;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class ShopeeSignature {

    private ShopeeSignature() {
    }

    public static String signApiRequest(String partnerKey, String baseString) {
        return hmacSha256Hex(partnerKey, baseString);
    }

    /**
     * Shopee push auth: HMAC-SHA256(partner_key, URL + "|" + body) as hex,
     * compared to Authorization header (case-insensitive).
     */
    public static boolean verifyPush(String partnerKey, String requestUrl, String body, String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank() || partnerKey == null || partnerKey.isBlank()) {
            return false;
        }
        String base = requestUrl + "|" + (body == null ? "" : body);
        String expected = hmacSha256Hex(partnerKey, base);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                authorizationHeader.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    private static String hmacSha256Hex(String key, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Failed to compute Shopee HMAC signature", ex);
        }
    }
}
