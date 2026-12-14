package org.ikigaidigital.infrastructure.persistence;

import org.springframework.data.relational.core.sql.LockMode;
import org.springframework.data.relational.repository.Lock;
import org.springframework.data.repository.Repository;
import reactor.core.publisher.Flux;

/**
 * Spring Data queries on {@link TimeDepositEntity}. Extends the plain {@link Repository} rather than a CRUD repository,
 * so only the queries the application needs exist.
 */
interface TimeDepositEntityRepository extends Repository<TimeDepositEntity, Integer> {

    // SELECT ... WHERE "id" BETWEEN ? AND ? ORDER BY "id" FOR UPDATE: the rows stay locked until the transaction ends.
    @Lock(LockMode.PESSIMISTIC_WRITE)
    Flux<TimeDepositEntity> findByIdBetweenOrderByIdAsc(int firstId, int lastId);
}
