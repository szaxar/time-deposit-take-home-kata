package org.ikigaidigital.domain.interest;

import org.ikigaidigital.domain.TimeDeposit;

/**
 * Student: 3% a year, earned from day 31 up to day 365.
 */
public class StudentInterestStrategy implements InterestStrategy {

    private static final double ANNUAL_RATE = 0.03;

    @Override
    public String planType() {
        return "student";
    }

    @Override
    public boolean applies(long ageInDays) {
        return ageInDays > 30 && ageInDays < 366;
    }

    // balance * rate / 12, in this order: the original calculator's expression, so every double result stays the same.
    @Override
    public double calculateInterest(TimeDeposit deposit) {
        return deposit.getBalance() * ANNUAL_RATE / 12;
    }
}
