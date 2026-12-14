package org.ikigaidigital.domain;

import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Marks the work as transactional in the Reactor context, where the real transaction travels too, and counts
 * transactions. It cannot roll anything back: tests make work fail before it changes state.
 */
public class FakeTransactionRunner implements TransactionRunner {

    private static final String IN_TRANSACTION = "inTransaction";

    public final AtomicInteger count = new AtomicInteger();

    @Override
    public <T> Mono<T> inTransaction(Mono<T> work) {
        return Mono.defer(() -> {
            count.incrementAndGet();
            return work.contextWrite(context -> context.put(IN_TRANSACTION, true));
        });
    }

    public static Mono<Void> requireTransaction() {
        return Mono.deferContextual(context -> context.hasKey(IN_TRANSACTION)
                ? Mono.empty()
                : Mono.error(new IllegalStateException("used outside a transaction")));
    }
}
