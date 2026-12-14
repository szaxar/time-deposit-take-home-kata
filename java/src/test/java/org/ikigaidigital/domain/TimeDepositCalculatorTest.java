package org.ikigaidigital.domain;

import org.ikigaidigital.domain.interest.BasicInterestStrategy;
import org.ikigaidigital.domain.interest.InterestStrategy;
import org.ikigaidigital.domain.interest.PremiumInterestStrategy;
import org.ikigaidigital.domain.interest.StudentInterestStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Characterization tests: they pin down what the production calculator does today, including its quirks, so that
 * nothing built around it changes the numbers. Expected values come from running the unchanged calculator.
 */
class TimeDepositCalculatorTest {

    private static final LocalDate OPENED = LocalDate.of(2023, 1, 1);
    private static final LocalDate EARLIER_DATE = LocalDate.of(2022, 12, 1);

    private final TimeDepositCalculator calculator = StandardCalculator.create();

    // Age = whole days from openedDate to the as-of date. One month of interest = balance x annual rate / 12, rounded.
    @ParameterizedTest(name = "{0}, {1} days old: {2}")
    @CsvSource({
            // basic, 1%: earns from day 31 on, with no upper limit
            "basic,   30,   1000.00",
            "basic,   31,   1000.83",
            "basic,   3650, 1000.83",
            // student, 3%: earns from day 31 up to day 365
            "student, 30,   1000.00",
            "student, 31,   1002.50",
            "student, 365,  1002.50",
            "student, 366,  1000.00",
            // premium, 5%: earns from day 46 on
            "premium, 30,   1000.00",
            "premium, 45,   1000.00",
            "premium, 46,   1004.17",
            "premium, 3650, 1004.17",
            // any other plan never earns, and plan names are case-sensitive
            "gold,    400,  1000.00",
            "Basic,   400,  1000.00",
            "'',      400,  1000.00",
    })
    void appliesOneMonthOfInterestByPlanAndAge(String planType, int ageInDays, double expectedBalance) {
        TimeDeposit deposit = new TimeDeposit(1, planType, 1000.00, OPENED);

        calculator.updateBalance(List.of(deposit), OPENED.plusDays(ageInDays));

        assertThat(deposit.getBalance()).isEqualTo(expectedBalance);
    }

    @Test
    void recordsTheAsOfDateWhenInterestWasEarned() {
        TimeDeposit deposit = new TimeDeposit(1, "basic", 1000.00, OPENED, EARLIER_DATE);
        LocalDate asOf = OPENED.plusDays(31);

        calculator.updateBalance(List.of(deposit), asOf);

        assertThat(deposit.getLastInterestAppliedDate()).isEqualTo(asOf);
    }

    @Test
    void keepsThePreviousDateWhenNoInterestWasEarned() {
        TimeDeposit deposit = new TimeDeposit(1, "basic", 1000.00, OPENED, EARLIER_DATE);

        calculator.updateBalance(List.of(deposit), OPENED.plusDays(30));

        assertThat(deposit.getLastInterestAppliedDate()).isEqualTo(EARLIER_DATE);
    }

    @Test
    void roundsTheInterestHalfUpToCents() {
        // premium: 1000.00 x 5% / 12 = 4.1666... -> 4.17 (up); basic: 1000.00 x 1% / 12 = 0.8333... -> 0.83 (down)
        TimeDeposit premium = new TimeDeposit(1, "premium", 1000.00, OPENED);
        TimeDeposit basic = new TimeDeposit(2, "basic", 1000.00, OPENED);

        calculator.updateBalance(List.of(premium, basic), OPENED.plusDays(46));

        assertThat(premium.getBalance()).isEqualTo(1004.17);
        assertThat(basic.getBalance()).isEqualTo(1000.83);
    }

    @Test
    void roundsAnExactHalfCentUp() {
        // basic: 150.00 x 1% / 12 = 0.125 exactly (also in double). HALF_UP gives 0.13; HALF_EVEN or HALF_DOWN 0.12.
        TimeDeposit deposit = new TimeDeposit(1, "basic", 150.00, OPENED);

        calculator.updateBalance(List.of(deposit), OPENED.plusDays(31));

        assertThat(deposit.getBalance()).isEqualTo(150.13);
    }

    @Test
    void doesNotRecordTheDateForAZeroBalance() {
        // Plan and age qualify, but the interest is 0, and only interest above zero records the date.
        TimeDeposit deposit = new TimeDeposit(1, "basic", 0.00, OPENED, EARLIER_DATE);

        calculator.updateBalance(List.of(deposit), OPENED.plusDays(31));

        assertThat(deposit.getBalance()).isEqualTo(0.00);
        assertThat(deposit.getLastInterestAppliedDate()).isEqualTo(EARLIER_DATE);
    }

    @Test
    void lowersANegativeBalanceWithoutRecordingTheDate() {
        // Quirk kept as is: -1000.00 x 1% / 12 = -0.83, which is added; the date is not set, as the interest is below 0.
        TimeDeposit deposit = new TimeDeposit(1, "basic", -1000.00, OPENED);

        calculator.updateBalance(List.of(deposit), OPENED.plusDays(31));

        assertThat(deposit.getBalance()).isEqualTo(-1000.83);
        assertThat(deposit.getLastInterestAppliedDate()).isNull();
    }

    @Test
    void recordsTheDateEvenWhenTheInterestRoundsToZero() {
        // Quirk kept as is: 1.00 x 1% / 12 = 0.0008 rounds to 0.00, but the unrounded interest is above zero.
        TimeDeposit deposit = new TimeDeposit(1, "basic", 1.00, OPENED);
        LocalDate asOf = OPENED.plusDays(31);

        calculator.updateBalance(List.of(deposit), asOf);

        assertThat(deposit.getBalance()).isEqualTo(1.00);
        assertThat(deposit.getLastInterestAppliedDate()).isEqualTo(asOf);
    }

    @Test
    void countsCalendarDaysSoALeapYearIsOneDayLonger() {
        // 2024 is a leap year: 2024-01-01 to 2025-01-01 is 366 days, past the student limit.
        TimeDeposit deposit = new TimeDeposit(1, "student", 1000.00, LocalDate.of(2024, 1, 1));

        calculator.updateBalance(List.of(deposit), LocalDate.of(2025, 1, 1));

        assertThat(deposit.getBalance()).isEqualTo(1000.00);
    }

    @Test
    void earnsNothingWhenTheAsOfDateIsBeforeTheOpeningDate() {
        TimeDeposit deposit = new TimeDeposit(1, "basic", 1000.00, OPENED);

        calculator.updateBalance(List.of(deposit), OPENED.minusDays(100));

        assertThat(deposit.getBalance()).isEqualTo(1000.00);
        assertThat(deposit.getLastInterestAppliedDate()).isNull();
    }

    @Test
    void aNewPlanCanBeAddedWithoutChangingTheCalculator() {
        // Extension point: a new strategy for "gold", next to the standard plans, which keep their results.
        TimeDepositCalculator withGold = new TimeDepositCalculator(List.of(
                new BasicInterestStrategy(), new StudentInterestStrategy(), new PremiumInterestStrategy(),
                new GoldInterestStrategy()));
        TimeDeposit gold = new TimeDeposit(1, "gold", 1200.00, OPENED);
        TimeDeposit basic = new TimeDeposit(2, "basic", 1000.00, OPENED);

        withGold.updateBalance(List.of(gold, basic), OPENED.plusDays(60));

        assertThat(gold.getBalance()).isEqualTo(1202.00);
        assertThat(basic.getBalance()).isEqualTo(1000.83);
    }

    @Test
    void rejectsACalculatorWithoutStrategies() {
        // Otherwise a wiring mistake would make every deposit silently earn nothing.
        assertThatThrownBy(() -> new TimeDepositCalculator(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsTwoStrategiesForTheSamePlan() {
        assertThatThrownBy(() -> new TimeDepositCalculator(List.of(new BasicInterestStrategy(), new BasicInterestStrategy())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("basic");
    }

    @Test
    void addsOneMonthPerCallSoASecondCallCompoundsOnTheNewBalance() {
        // The calculator never reads lastInterestAppliedDate: calling it twice for the same date pays twice.
        TimeDeposit deposit = new TimeDeposit(1, "basic", 1000.00, OPENED);
        LocalDate asOf = OPENED.plusDays(31);

        calculator.updateBalance(List.of(deposit), asOf);
        calculator.updateBalance(List.of(deposit), asOf);

        // 1000.83 + 0.83 in double arithmetic; the repository rounds this to 1001.66 when storing it.
        assertThat(deposit.getBalance()).isEqualTo(1001.6600000000001);
    }

    // 2% a year from day 60: a plan the bank might add later.
    private static class GoldInterestStrategy implements InterestStrategy {
        @Override
        public String planType() {
            return "gold";
        }

        @Override
        public boolean applies(long ageInDays) {
            return ageInDays >= 60;
        }

        @Override
        public double calculateInterest(TimeDeposit deposit) {
            return deposit.getBalance() * 0.02 / 12;
        }
    }
}
