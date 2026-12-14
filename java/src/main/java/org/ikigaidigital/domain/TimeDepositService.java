package org.ikigaidigital.domain;

import reactor.core.publisher.Mono;

public class TimeDepositService implements RetrieveTimeDepositsUseCase {

    private final TimeDepositRepository repository;

    public TimeDepositService(TimeDepositRepository repository) {
        this.repository = repository;
    }

    // Asks for one deposit more than the page holds: if it comes back, there is a next page. This avoids both a
    // separate count query and offering an empty last page when the deposits fill the pages exactly.
    @Override
    public Mono<TimeDepositPage> retrievePage(int afterId, int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        return repository.findPageWithWithdrawals(afterId, limit + 1)
                .collectList()
                .map(deposits -> deposits.size() > limit
                        ? new TimeDepositPage(deposits.subList(0, limit), deposits.get(limit - 1).id())
                        : new TimeDepositPage(deposits, null));
    }
}
