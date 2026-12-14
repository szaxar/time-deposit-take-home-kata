package org.ikigaidigital.controller;

import org.ikigaidigital.domain.RetrieveTimeDepositsUseCase;
import org.ikigaidigital.domain.TimeDepositDetails.WithdrawalDetails;
import org.ikigaidigital.domain.TimeDepositPage;
import org.ikigaidigital.domain.TimeDepositDetails;
import org.ikigaidigital.domain.balanceupdate.UpdateBalancesUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.WebFluxTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@WebFluxTest(TimeDepositController.class)
class TimeDepositControllerTest {

    // 23:30 UTC: in a zone ahead of UTC this would already be the next day, so the default must come from the Clock.
    private static final Instant NOW = Instant.parse("2024-03-10T23:30:00Z");

    @Autowired
    private WebTestClient client;
    @Autowired
    private FakeRetrieveTimeDeposits retrieveTimeDeposits;
    @Autowired
    private RecordingUpdateBalances updateBalances;

    @BeforeEach
    void resetFakes() {
        retrieveTimeDeposits.deposits = List.of();
        retrieveTimeDeposits.nextAfterId = null;
        retrieveTimeDeposits.requests.clear();
        updateBalances.receivedDates.clear();
        updateBalances.failure = null;
    }

    @Test
    void getReturnsEveryDepositWithAllRequiredFieldsAndItsWithdrawals() {
        retrieveTimeDeposits.deposits = List.of(
                new TimeDepositDetails(1, "basic", new BigDecimal("1234.56"), LocalDate.of(2024, 1, 1),
                        LocalDate.of(2024, 2, 15),
                        List.of(new WithdrawalDetails(10, new BigDecimal("100.00"), LocalDate.of(2024, 1, 20)))),
                new TimeDepositDetails(2, "premium", new BigDecimal("5000.00"), LocalDate.of(2023, 6, 1),
                        null, List.of()));

        client.get().uri("/time-deposits").exchange()
                .expectStatus().isOk()
                .expectBody().json("""
                        [
                          {"id": 1, "planType": "basic", "balance": 1234.56, "openedDate": "2024-01-01",
                           "lastInterestAppliedDate": "2024-02-15",
                           "withdrawals": [{"id": 10, "amount": 100.00, "date": "2024-01-20"}]},
                          {"id": 2, "planType": "premium", "balance": 5000.00, "openedDate": "2023-06-01",
                           "lastInterestAppliedDate": null, "withdrawals": []}
                        ]
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void getWithoutParametersReturnsTheFirstPageOfAtMostAThousand() {
        client.get().uri("/time-deposits").exchange().expectStatus().isOk();

        assertThat(retrieveTimeDeposits.requests).containsExactly(new PageRequest(Integer.MIN_VALUE, 1000));
    }

    @Test
    void getPassesTheGivenPositionAndLimit() {
        client.get().uri("/time-deposits?afterId=42&limit=10").exchange().expectStatus().isOk();

        assertThat(retrieveTimeDeposits.requests).containsExactly(new PageRequest(42, 10));
    }

    @Test
    void getLinksToTheNextPageKeepingTheLimit() {
        retrieveTimeDeposits.nextAfterId = 7;

        client.get().uri("/time-deposits?afterId=5&limit=2").exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Link", "</time-deposits?afterId=7&limit=2>; rel=\"next\"");
    }

    @Test
    void getHasNoNextLinkOnTheLastPage() {
        client.get().uri("/time-deposits?limit=2").exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("Link");
    }

    @Test
    void getRejectsALimitOutsideOneToAThousand() {
        for (String limit : List.of("0", "-1", "1001")) {
            client.get().uri("/time-deposits?limit=" + limit).exchange().expectStatus().isBadRequest();
        }
        assertThat(retrieveTimeDeposits.requests).isEmpty();
    }

    @Test
    void getRejectsAnAfterIdThatIsNotANumber() {
        client.get().uri("/time-deposits?afterId=abc").exchange().expectStatus().isBadRequest();
    }

    @Test
    void getReturnsEmptyArrayWhenThereAreNoDeposits() {
        client.get().uri("/time-deposits").exchange()
                .expectStatus().isOk()
                .expectBody().json("[]", JsonCompareMode.STRICT);
    }

    @Test
    void updateUsesTheGivenDate() {
        client.post().uri("/time-deposits/balance-updates?date=2024-02-15").exchange()
                .expectStatus().isAccepted();

        assertThat(updateBalances.receivedDates).containsExactly(LocalDate.of(2024, 2, 15));
    }

    @Test
    void updateDefaultsToTodayInUtcWhenNoDateIsGiven() {
        client.post().uri("/time-deposits/balance-updates").exchange()
                .expectStatus().isAccepted();

        assertThat(updateBalances.receivedDates).containsExactly(LocalDate.of(2024, 3, 10));
    }

    @Test
    void updateRejectsMalformedDateInsteadOfFallingBackToToday() {
        client.post().uri("/time-deposits/balance-updates?date=15-02-2024").exchange()
                .expectStatus().isBadRequest();

        assertThat(updateBalances.receivedDates).isEmpty();
    }

    @Test
    void updateRejectsADateThatDoesNotExist() {
        client.post().uri("/time-deposits/balance-updates?date=2023-02-29").exchange()
                .expectStatus().isBadRequest();

        assertThat(updateBalances.receivedDates).isEmpty();
    }

    @Test
    void updateTreatsAnEmptyDateAsNoDate() {
        client.post().uri("/time-deposits/balance-updates?date=").exchange()
                .expectStatus().isAccepted();

        assertThat(updateBalances.receivedDates).containsExactly(LocalDate.of(2024, 3, 10));
    }

    @Test
    void updateReportsAFailureToRecordTheRunInsteadOfAccepted() {
        updateBalances.failure = new IllegalStateException("database unavailable");

        client.post().uri("/time-deposits/balance-updates?date=2024-02-15").exchange()
                .expectStatus().is5xxServerError();
    }

    @TestConfiguration
    static class Fakes {

        @Bean
        FakeRetrieveTimeDeposits retrieveTimeDeposits() {
            return new FakeRetrieveTimeDeposits();
        }

        @Bean
        RecordingUpdateBalances updateBalances() {
            return new RecordingUpdateBalances();
        }

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    record PageRequest(int afterId, int limit) {
    }

    static class FakeRetrieveTimeDeposits implements RetrieveTimeDepositsUseCase {
        List<TimeDepositDetails> deposits = List.of();
        Integer nextAfterId;
        final List<PageRequest> requests = new CopyOnWriteArrayList<>();

        @Override
        public Mono<TimeDepositPage> retrievePage(int afterId, int limit) {
            return Mono.fromCallable(() -> {
                requests.add(new PageRequest(afterId, limit));
                return new TimeDepositPage(deposits, nextAfterId);
            });
        }
    }

    /**
     * Records the date only when the update is subscribed to, so a controller that forgot to return the Mono, and
     * therefore never ran the update, would fail the tests.
     */
    static class RecordingUpdateBalances implements UpdateBalancesUseCase {
        final List<LocalDate> receivedDates = new CopyOnWriteArrayList<>();
        volatile RuntimeException failure;

        @Override
        public Mono<Void> updateBalances(LocalDate asOfDate) {
            return Mono.fromRunnable(() -> {
                receivedDates.add(asOfDate);
                if (failure != null) {
                    throw failure;
                }
            });
        }
    }
}
