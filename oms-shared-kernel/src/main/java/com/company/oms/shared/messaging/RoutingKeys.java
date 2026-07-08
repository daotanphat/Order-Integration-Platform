package com.company.oms.shared.messaging;

public final class RoutingKeys {

    public static final String IMPORT_ORDER_ACCEPTED = "import.order.accepted";
    public static final String IMPORT_ORDER_RETRY_5S = "import.order.retry.5s";
    public static final String IMPORT_ORDER_RETRY_30S = "import.order.retry.30s";
    public static final String IMPORT_ORDER_RETRY_300S = "import.order.retry.300s";

    private RoutingKeys() {
    }
}
