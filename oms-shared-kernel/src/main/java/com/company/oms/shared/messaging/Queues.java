package com.company.oms.shared.messaging;

/**
 * RabbitMQ queue names used by the import publisher path.
 */
public final class Queues {

    public static final String IMPORT_ACCEPTED = "oms.import.accepted";
    public static final String DLQ_IMPORT_ACCEPTED = "oms.dlq.import.accepted";

    private Queues() {
    }
}
