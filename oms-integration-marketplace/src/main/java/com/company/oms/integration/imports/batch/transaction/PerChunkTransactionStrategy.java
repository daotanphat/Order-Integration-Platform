package com.company.oms.integration.imports.batch.transaction;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * One chunk = one {@code REQUIRES_NEW} transaction; commit or rollback is scoped to that chunk only.
 */
@Component
public class PerChunkTransactionStrategy implements BatchTransactionStrategy {

    private final TransactionTemplate transactionTemplate;

    public PerChunkTransactionStrategy(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.transactionTemplate.setName("batch-import-chunk");
    }

    @Override
    public <T> T executeInNewTransaction(Supplier<T> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
