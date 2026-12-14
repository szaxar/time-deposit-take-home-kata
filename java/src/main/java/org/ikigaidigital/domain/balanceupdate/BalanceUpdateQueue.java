package org.ikigaidigital.domain.balanceupdate;

import reactor.core.publisher.Mono;

import java.time.LocalDate;

/**
 * Balance update runs, split into pages that workers on any instance pick up and process.
 */
public interface BalanceUpdateQueue {

    /**
     * Records a run for {@code asOfDate} and its pages of at most {@code pageSize} deposits each, all pending.
     * Emits the run's id.
     */
    Mono<Long> enqueue(LocalDate asOfDate, int pageSize);

    /**
     * Claims the next pending page, or completes empty if there is none. Must run inside a transaction: the page stays
     * locked until it ends, so no other worker gets it, and if the transaction rolls back the page is pending again.
     */
    Mono<BalanceUpdatePage> claimNextPage();

    Mono<Void> markDone(long pageId);

    /**
     * Counts a failed attempt at a page: it becomes pending again, or failed once it has had {@code maxAttempts}.
     */
    Mono<Void> recordFailure(long pageId, String error, int maxAttempts);

    /**
     * Marks the run done, or failed if any page failed, once none of its pages is pending; otherwise does nothing.
     */
    Mono<Void> finishRunIfComplete(long runId);
}
