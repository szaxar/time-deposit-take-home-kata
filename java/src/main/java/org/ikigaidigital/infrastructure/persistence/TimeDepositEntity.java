package org.ikigaidigital.infrastructure.persistence;

import org.ikigaidigital.domain.TimeDeposit;
import org.ikigaidigital.domain.TimeDepositDetails.WithdrawalDetails;
import org.ikigaidigital.domain.TimeDepositDetails;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * A row of {@code timeDeposits}. Kept apart from the domain {@link TimeDeposit}, so the calculator's class carries no
 * persistence annotations and the table can change without touching it. Column names are given explicitly: the
 * default naming strategy would turn {@code planType} into {@code plan_type}.
 */
@Table("timeDeposits")
record TimeDepositEntity(
        @Id @Column("id") int id,
        @Column("planType") String planType,
        @Column("balance") BigDecimal balance,
        @Column("openedDate") LocalDate openedDate,
        @Column("lastInterestAppliedDate") LocalDate lastInterestAppliedDate) {

    // The calculator works in double; the column holds exact cents.
    TimeDeposit toDomain() {
        return new TimeDeposit(id, planType, balance.doubleValue(), openedDate, lastInterestAppliedDate);
    }

    TimeDepositDetails toDetails(List<WithdrawalEntity> withdrawals) {
        return new TimeDepositDetails(id, planType, balance, openedDate, lastInterestAppliedDate,
                withdrawals.stream()
                        .map(w -> new WithdrawalDetails(w.id(), w.amount(), w.date()))
                        .toList());
    }
}
