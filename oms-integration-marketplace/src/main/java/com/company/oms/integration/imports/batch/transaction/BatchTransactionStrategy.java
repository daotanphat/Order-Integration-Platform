package com.company.oms.integration.imports.batch.transaction;

import java.util.function.Supplier;

/**
 * Runs each batch chunk inside an isolated database transaction.
 */
public interface BatchTransactionStrategy {

    <T> T executeInNewTransaction(Supplier<T> action);
}
