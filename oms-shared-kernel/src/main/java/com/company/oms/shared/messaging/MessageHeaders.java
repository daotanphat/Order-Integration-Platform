package com.company.oms.shared.messaging;

/**
 * AMQP message property and header names used by the OMS publisher.
 */
public final class MessageHeaders {

    public static final String EVENT_TYPE = "x-event-type";
    public static final String AGGREGATE_TYPE = "x-aggregate-type";
    public static final String AGGREGATE_ID = "x-aggregate-id";
    public static final String IMPORT_ID = "x-import-id";
    public static final String ORDER_KEY = "x-order-key";
    public static final String RETRY_COUNT = "x-retry-count";
    public static final String FAILURE_REASON = "x-failure-reason";
    public static final String FAILURE_PERMANENT = "x-failure-permanent";

    public static final String AGGREGATE_TYPE_IMPORT_JOB = "IMPORT_JOB";

    private MessageHeaders() {
    }
}
