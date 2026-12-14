package org.ikigaidigital.domain.interest;

import org.ikigaidigital.domain.TimeDeposit;

/**
 * Basic: 1% a year, earned from day 31, with no upper limit.
 */
public class BasicInterestStrategy implements InterestStrategy {

    private static final double ANNUAL_RATE = 0.01;

    @Override
    public String planType() {
        return "basic";
    }

    @Override
    public boolean applies(long ageInDays) {
        return ageInDays > 30;
    }

    // balance * rate / 12, in this order: the original calculator's expression, so every double result stays the same.
    @Override
    public double calculateInterest(TimeDeposit deposit) {
        return deposit.getBalance() * ANNUAL_RATE / 12;
    }
}
