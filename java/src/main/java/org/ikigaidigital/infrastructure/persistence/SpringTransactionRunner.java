package org.ikigaidigital.infrastructure.persistence;

import org.ikigaidigital.domain.TransactionRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Mono;

@Component
class SpringTransactionRunner implements TransactionRunner {

    private final TransactionalOperator transaction;

    SpringTransactionRunner(TransactionalOperator transaction) {
        this.transaction = transaction;
    }

    // The transaction travels in the Reactor context, so every repository call inside `work` joins it.
    @Override
    public <T> Mono<T> inTransaction(Mono<T> work) {
        return transaction.transactional(work);
    }
}
