package org.ikigaidigital.domain;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

public interface TimeDepositRepository {

    /**
     * Returns up to {@code limit} deposits with an id greater than {@code afterId}, ordered by id, each with all of its
     * withdrawals: the limit counts deposits, not withdrawals.
     */
    Flux<TimeDepositDetails> findPageWithWithdrawals(int afterId, int limit);

    /**
     * Returns the deposits in {@code range}, ordered by id. The rows stay locked until the surrounding transaction
     * ends, so concurrent updates cannot overwrite each other's balances.
     */
    Flux<TimeDeposit> findForUpdate(IdRange range);

    /**
     * Stores each deposit's {@code balance} and {@code lastInterestAppliedDate}.
     */
    Mono<Void> saveBalances(List<TimeDeposit> deposits);
}
