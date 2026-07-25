package com.company.oms.integration.shopee.adapter.outbound.http;

public class ShopeeApiException extends RuntimeException {

    public ShopeeApiException(String message) {
        super(message);
    }

    public ShopeeApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
