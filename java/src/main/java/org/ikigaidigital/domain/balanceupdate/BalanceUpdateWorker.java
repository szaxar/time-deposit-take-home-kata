package org.ikigaidigital.domain.balanceupdate;

import org.ikigaidigital.domain.TimeDepositCalculator;
import org.ikigaidigital.domain.TimeDepositRepository;
import org.ikigaidigital.domain.TransactionRunner;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Applies interest page by page. Every instance runs workers against the same queue, so a run is shared by all of them.
 */
public class BalanceUpdateWorker {

    private final BalanceUpdateQueue queue;
    private final TimeDepositRepository repository;
    private final TransactionRunner transactions;
    private final TimeDepositCalculator calculator;
    private final int maxAttempts;

    public BalanceUpdateWorker(BalanceUpdateQueue queue,
                               TimeDepositRepository repository,
                               TransactionRunner transactions,
                               TimeDepositCalculator calculator,
                               int maxAttempts) {
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("maxAttempts must be positive, was " + maxAttempts);
        }
        this.queue = queue;
        this.repository = repository;
        this.transactions = transactions;
        this.calculator = calculator;
        this.maxAttempts = maxAttempts;
    }

    /**
     * Works through pending pages, up to {@code concurrency} at a time, until none is left.
     */
    public Mono<Void> drain(int concurrency) {
        Mono<Void> lane = processNextPage().repeat().takeWhile(Boolean::booleanValue).then();
        return Flux.range(0, concurrency).flatMap(laneNumber -> lane, concurrency).then();
    }

    /**
     * Claims one pending page and applies interest to its deposits. The claim, the new balances and the page's done
     * mark share one transaction: if anything fails, or the instance dies, all of it rolls back and the page is free
     * for another worker, so each page is paid exactly once. Emits true if a page was handled, false if none was
     * pending.
     */
    public Mono<Boolean> processNextPage() {
        return Mono.defer(() -> {
                    AtomicReference<BalanceUpdatePage> claimed = new AtomicReference<>();
                    return transactions.inTransaction(queue.claimNextPage()
                                    .doOnNext(claimed::set)
                                    .flatMap(page -> updateBalances(page).then(queue.markDone(page.id()))
                                            .thenReturn(page)))
                            // The transaction has rolled back by now; the attempt is counted outside it.
                            .onErrorResume(error -> claimed.get() == null
                                    ? Mono.error(error)
                                    : queue.recordFailure(claimed.get().id(), describe(error), maxAttempts)
                                            .thenReturn(claimed.get()));
                })
                // After the commit: whichever worker finishes the last page then sees every other page's result.
                .flatMap(page -> queue.finishRunIfComplete(page.runId()).thenReturn(true))
                .defaultIfEmpty(false);
    }

    private Mono<Void> updateBalances(BalanceUpdatePage page) {
        return repository.findForUpdate(page.range())
                .collectList()
                .flatMap(deposits -> {
                    calculator.updateBalance(deposits, page.asOfDate());
                    return repository.saveBalances(deposits);
                });
    }

    private static String describe(Throwable error) {
        return error.getClass().getSimpleName() + ": " + error.getMessage();
    }
}
