package org.ikigaidigital.controller;

import org.ikigaidigital.domain.TimeDepositDetails;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * JSON shape of a time deposit as required by the README. Kept separate from the application read model
 * so the public API contract does not change when the domain does.
 */
record TimeDepositResponse(
        int id,
        String planType,
        BigDecimal balance,
        LocalDate openedDate,
        LocalDate lastInterestAppliedDate,
        List<WithdrawalResponse> withdrawals) {

    record WithdrawalResponse(int id, BigDecimal amount, LocalDate date) {
    }

    static TimeDepositResponse from(TimeDepositDetails deposit) {
        return new TimeDepositResponse(
                deposit.id(),
                deposit.planType(),
                deposit.balance(),
                deposit.openedDate(),
                deposit.lastInterestAppliedDate(),
                deposit.withdrawals().stream()
                        .map(w -> new WithdrawalResponse(w.id(), w.amount(), w.date()))
                        .toList());
    }
}
