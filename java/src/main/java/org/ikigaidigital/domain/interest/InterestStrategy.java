package org.ikigaidigital.domain.interest;

import org.ikigaidigital.domain.TimeDeposit;

/**
 * How one plan earns interest (the strategy in the strategy pattern; {@code TimeDepositCalculator} is the context).
 * A new plan is a new implementation; the calculator does not change.
 */
public interface InterestStrategy {

    /**
     * The {@code planType} this strategy applies to, as stored on the deposit (case-sensitive).
     */
    String planType();

    /**
     * Whether a deposit of this plan earns interest at this age in days.
     */
    boolean applies(long ageInDays);

    /**
     * One month of interest for {@code deposit}, unrounded; only called when {@link #applies} is true. The calculator
     * rounds it to cents and adds it to the balance.
     */
    double calculateInterest(TimeDeposit deposit);
}
