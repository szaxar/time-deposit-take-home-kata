package org.ikigaidigital.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Read model returned by {@link RetrieveTimeDepositsUseCase}: a time deposit together with its withdrawals.
 */
public record TimeDepositDetails(
        int id,
        String planType,
        BigDecimal balance,
        LocalDate openedDate,
        LocalDate lastInterestAppliedDate,
        List<WithdrawalDetails> withdrawals) {

    public record WithdrawalDetails(int id, BigDecimal amount, LocalDate date) {
    }
}
