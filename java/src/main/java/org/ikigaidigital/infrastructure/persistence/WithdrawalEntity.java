package org.ikigaidigital.infrastructure.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A row of {@code withdrawals}. R2DBC has no relationships like JPA's {@code @OneToMany}: withdrawals refer to their
 * deposit by id and are loaded together with it by a join (see {@link R2dbcTimeDepositRepository}).
 */
@Table("withdrawals")
record WithdrawalEntity(
        @Id @Column("id") int id,
        @Column("timeDepositId") int timeDepositId,
        @Column("amount") BigDecimal amount,
        @Column("date") LocalDate date) {
}
