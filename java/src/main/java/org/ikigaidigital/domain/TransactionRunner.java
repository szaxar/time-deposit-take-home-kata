package org.ikigaidigital.domain;

import reactor.core.publisher.Mono;

/**
 * Runs work in one database transaction, keeping the domain independent of how transactions are implemented.
 */
public interface TransactionRunner {

    <T> Mono<T> inTransaction(Mono<T> work);
}
