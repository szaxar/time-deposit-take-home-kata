package org.ikigaidigital.domain;

import org.ikigaidigital.domain.interest.BasicInterestStrategy;
import org.ikigaidigital.domain.interest.PremiumInterestStrategy;
import org.ikigaidigital.domain.interest.StudentInterestStrategy;

import java.util.List;

/**
 * The calculator with today's plans, for tests that run without Spring. In the application, Spring injects every
 * strategy it finds (see InterestConfig); InterestConfigTest checks that it finds these three.
 */
public final class StandardCalculator {

    private StandardCalculator() {
    }

    public static TimeDepositCalculator create() {
        return new TimeDepositCalculator(List.of(
                new BasicInterestStrategy(), new StudentInterestStrategy(), new PremiumInterestStrategy()));
    }
}
