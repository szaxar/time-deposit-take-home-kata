package org.ikigaidigital.infrastructure.config;

import org.ikigaidigital.domain.TimeDeposit;
import org.ikigaidigital.domain.TimeDepositCalculator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Loads only the interest wiring, no database: Spring must find every strategy and hand them to the calculator.
 */
@SpringJUnitConfig(InterestConfig.class)
class InterestConfigTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    @Autowired
    private TimeDepositCalculator calculator;

    @Test
    void theInjectedCalculatorAppliesEveryPlan() {
        TimeDeposit basic = new TimeDeposit(1, "basic", 1000.00, OPENED);
        TimeDeposit student = new TimeDeposit(2, "student", 1000.00, OPENED);
        TimeDeposit premium = new TimeDeposit(3, "premium", 1000.00, OPENED);
        TimeDeposit unknown = new TimeDeposit(4, "gold", 1000.00, OPENED);

        calculator.updateBalance(List.of(basic, student, premium, unknown), OPENED.plusDays(46));

        assertThat(basic.getBalance()).isEqualTo(1000.83);
        assertThat(student.getBalance()).isEqualTo(1002.50);
        assertThat(premium.getBalance()).isEqualTo(1004.17);
        assertThat(unknown.getBalance()).isEqualTo(1000.00);
    }
}
