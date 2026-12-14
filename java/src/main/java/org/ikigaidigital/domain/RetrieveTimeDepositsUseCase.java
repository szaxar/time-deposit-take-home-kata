package org.ikigaidigital.domain;

import reactor.core.publisher.Mono;

public interface RetrieveTimeDepositsUseCase {

    /**
     * Returns up to {@code limit} deposits with an id greater than {@code afterId}, ordered by id, each with its
     * withdrawals. Following {@link TimeDepositPage#nextAfterId()} until it is null visits every deposit once.
     */
    Mono<TimeDepositPage> retrievePage(int afterId, int limit);
}
