package org.ikigaidigital.domain.balanceupdate;

import org.ikigaidigital.domain.TransactionRunner;
import reactor.core.publisher.Mono;

import java.time.LocalDate;

public class BalanceUpdateService implements UpdateBalancesUseCase {

    private final BalanceUpdateQueue queue;
    private final TransactionRunner transactions;
    private final int pageSize;

    public BalanceUpdateService(BalanceUpdateQueue queue, TransactionRunner transactions, int pageSize) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("pageSize must be positive, was " + pageSize);
        }
        this.queue = queue;
        this.transactions = transactions;
        this.pageSize = pageSize;
    }

    /**
     * Records a run for {@code asOfDate}, split into pages, and completes; workers on every instance then apply the
     * interest in the background (see {@link BalanceUpdateWorker}). Only page boundaries are written, not deposits,
     * so this takes seconds even when the update itself takes hours.
     */
    @Override
    public Mono<Void> updateBalances(LocalDate asOfDate) {
        return transactions.inTransaction(queue.enqueue(asOfDate, pageSize)
                        // A run without deposits has no pages, so it is complete straight away.
                        .flatMap(queue::finishRunIfComplete))
                .then();
    }
}
