package org.ikigaidigital.domain.interest;

import org.ikigaidigital.domain.TimeDeposit;

/**
 * Premium: 5% a year, earned from day 46, with no upper limit.
 */
public class PremiumInterestStrategy implements InterestStrategy {

    private static final double ANNUAL_RATE = 0.05;

    @Override
    public String planType() {
        return "premium";
    }

    @Override
    public boolean applies(long ageInDays) {
        return ageInDays > 45;
    }

    // balance * rate / 12, in this order: the original calculator's expression, so every double result stays the same.
    @Override
    public double calculateInterest(TimeDeposit deposit) {
        return deposit.getBalance() * ANNUAL_RATE / 12;
    }
}
