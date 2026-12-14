package org.ikigaidigital.domain.balanceupdate;

import reactor.core.publisher.Mono;

import java.time.LocalDate;

public interface UpdateBalancesUseCase {

    Mono<Void> updateBalances(LocalDate asOfDate);
}
