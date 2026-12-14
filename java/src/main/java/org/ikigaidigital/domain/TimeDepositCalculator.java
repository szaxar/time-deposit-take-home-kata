package org.ikigaidigital.domain;

import org.ikigaidigital.domain.interest.InterestStrategy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies one month of interest to each deposit. What a plan earns is decided by its {@link InterestStrategy}; what
 * all plans share stays here: the age in days, rounding half-up to cents, and recording the date when interest was
 * earned. A plan type without a strategy earns nothing.
 */
public class TimeDepositCalculator {

    private final Map<String, InterestStrategy> strategiesByPlan = new HashMap<>();

    /**
     * @param strategies one per plan; in the application, Spring passes every strategy it finds
     */
    public TimeDepositCalculator(List<InterestStrategy> strategies) {
        if (strategies.isEmpty()) {
            throw new IllegalArgumentException("no interest strategies: every deposit would earn nothing");
        }
        for (InterestStrategy strategy : strategies) {
            if (strategiesByPlan.putIfAbsent(strategy.planType(), strategy) != null) {
                throw new IllegalArgumentException("more than one strategy for plan " + strategy.planType());
            }
        }
    }

    public void updateBalance(List<TimeDeposit> xs, LocalDate asOfDate) {
        for (TimeDeposit deposit : xs) {
            long age = ChronoUnit.DAYS.between(deposit.getOpenedDate(), asOfDate);
            InterestStrategy strategy = strategiesByPlan.get(deposit.getPlanType());
            double interest = strategy != null && strategy.applies(age) ? strategy.calculateInterest(deposit) : 0;

            double a2d = deposit.getBalance() + (new BigDecimal(interest).setScale(2, RoundingMode.HALF_UP)).doubleValue();
            deposit.setBalance(a2d);
            if (interest > 0) {
                deposit.setLastInterestAppliedDate(asOfDate);
            }
        }
    }
}
