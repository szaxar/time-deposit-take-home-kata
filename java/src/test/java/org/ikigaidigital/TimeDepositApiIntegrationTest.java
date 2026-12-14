package org.ikigaidigital;

import org.ikigaidigital.domain.balanceupdate.BalanceUpdateWorker;
import org.ikigaidigital.domain.balanceupdate.UpdateBalancesUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real application against PostgreSQL. Seed data is left out (schema migrations only), so every test
 * starts from rows it inserts itself. A page size of 2 makes even small data sets span several pages, and the
 * background worker polls every 100 ms, so an update finishes quickly after it is accepted.
 * Needs Docker; without it the tests are reported as skipped rather than failed.
 */
@SpringBootTest(properties = {
        "spring.flyway.locations=classpath:db/migration",
        "time-deposits.update.page-size=2",
        "time-deposits.worker.poll-interval=100ms"})
@AutoConfigureWebTestClient
@Testcontainers(disabledWithoutDocker = true)
class TimeDepositApiIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    // The application connects with R2DBC, Flyway with JDBC: both point at the container.
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.r2dbc.url", () -> "r2dbc:postgresql://%s:%d/%s".formatted(
                postgres.getHost(), postgres.getFirstMappedPort(), postgres.getDatabaseName()));
        registry.add("spring.r2dbc.username", postgres::getUsername);
        registry.add("spring.r2dbc.password", postgres::getPassword);
        registry.add("spring.flyway.url", postgres::getJdbcUrl);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
    }

    private static final LocalDate AS_OF = LocalDate.of(2024, 2, 15);

    @Autowired
    private WebTestClient client;
    @Autowired
    private DatabaseClient db;
    @Autowired
    private UpdateBalancesUseCase updateBalances;
    @Autowired
    private BalanceUpdateWorker worker;

    @BeforeEach
    void emptyTables() {
        Flux.just("balanceUpdatePages", "balanceUpdateRuns", "withdrawals", "timeDeposits")
                .concatMap(table -> db.sql("DELETE FROM \"" + table + "\"").then())
                .blockLast();
    }

    @Test
    void getReturnsStoredDepositsWithTheirWithdrawals() {
        insertDeposit(1, "basic", "1234.56", LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1));
        insertDeposit(2, "premium", "5000.00", LocalDate.of(2023, 6, 1), null);
        insertWithdrawal(10, 1, "100.00", LocalDate.of(2024, 1, 20));
        insertWithdrawal(11, 1, "50.25", LocalDate.of(2024, 1, 25));

        client.get().uri("/time-deposits").exchange()
                .expectStatus().isOk()
                .expectBody().json("""
                        [
                          {"id": 1, "planType": "basic", "balance": 1234.56, "openedDate": "2024-01-01",
                           "lastInterestAppliedDate": "2024-02-01",
                           "withdrawals": [{"id": 10, "amount": 100.00, "date": "2024-01-20"},
                                           {"id": 11, "amount": 50.25, "date": "2024-01-25"}]},
                          {"id": 2, "planType": "premium", "balance": 5000.00, "openedDate": "2023-06-01",
                           "lastInterestAppliedDate": null, "withdrawals": []}
                        ]
                        """, JsonCompareMode.STRICT);
    }

    @Test
    void getPagesThroughEveryDepositKeepingEachOnesWithdrawalsTogether() {
        insertDeposit(1, "basic", "1000.00", LocalDate.of(2024, 1, 1), null);
        insertDeposit(2, "basic", "2000.00", LocalDate.of(2024, 1, 1), null);
        insertDeposit(3, "basic", "3000.00", LocalDate.of(2024, 1, 1), null);
        // Deposit 2 has two withdrawals: the first page is 2 deposits but 3 joined rows, so a limit on rows would cut it.
        insertWithdrawal(10, 2, "10.00", LocalDate.of(2024, 1, 10));
        insertWithdrawal(11, 2, "11.00", LocalDate.of(2024, 1, 11));
        insertWithdrawal(12, 3, "12.00", LocalDate.of(2024, 1, 12));

        client.get().uri("/time-deposits?limit=2").exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Link", "</time-deposits?afterId=2&limit=2>; rel=\"next\"")
                .expectBody()
                .jsonPath("$[*].id").isEqualTo(List.of(1, 2))
                .jsonPath("$[1].withdrawals[*].id").isEqualTo(List.of(10, 11));

        client.get().uri("/time-deposits?afterId=2&limit=2").exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("Link")
                .expectBody()
                .jsonPath("$[*].id").isEqualTo(List.of(3))
                .jsonPath("$[0].withdrawals[*].id").isEqualTo(List.of(12));
    }

    @Test
    void updateStoresNewBalancesForEveryDepositAcrossSeveralPages() {
        // Ages on 2024-02-15: opened 2024-01-01 -> 45 days, 2023-12-31 -> 46 days.
        insertDeposit(1, "basic", "1000.00", LocalDate.of(2024, 1, 1), null);    // earns 1% / 12
        insertDeposit(2, "student", "1200.00", LocalDate.of(2024, 1, 1), null);  // earns 3% / 12
        insertDeposit(3, "premium", "1000.00", LocalDate.of(2024, 1, 1), null);  // 45 days: too young for premium
        insertDeposit(4, "premium", "1000.00", LocalDate.of(2023, 12, 31), null); // 46 days: earns 5% / 12
        insertDeposit(5, "gold", "3000.00", LocalDate.of(2023, 1, 1), null);    // unknown plan: never earns

        client.post().uri("/time-deposits/balance-updates?date=2024-02-15").exchange()
                .expectStatus().isAccepted();
        awaitRunsFinished();

        assertThat(storedDeposits()).containsExactly(
                new StoredDeposit(1, new BigDecimal("1000.83"), AS_OF),
                new StoredDeposit(2, new BigDecimal("1203.00"), AS_OF),
                new StoredDeposit(3, new BigDecimal("1000.00"), null),
                new StoredDeposit(4, new BigDecimal("1004.17"), AS_OF),
                new StoredDeposit(5, new BigDecimal("3000.00"), null));
    }

    @Test
    void updateReachesEveryDepositWhenIdsHaveGaps() {
        // Page size 2 over ids 1, 5, 6, 100: ranges [1, 5] and [6, open end]. The gaps must not hide a deposit,
        // and a count that is an exact multiple of the page size must not leave out the last one.
        for (int id : new int[]{1, 5, 6, 100}) {
            insertDeposit(id, "basic", "1000.00", LocalDate.of(2024, 1, 1), null);
        }

        client.post().uri("/time-deposits/balance-updates?date=2024-02-15").exchange()
                .expectStatus().isAccepted();
        awaitRunsFinished();

        assertThat(storedDeposits()).extracting(StoredDeposit::balance)
                .containsExactly(new BigDecimal("1000.83"), new BigDecimal("1000.83"),
                        new BigDecimal("1000.83"), new BigDecimal("1000.83"));
    }

    @Test
    void updateKeepsThePreviousDateOfADepositThatEarnedNothing() {
        LocalDate previous = LocalDate.of(2024, 1, 15);
        insertDeposit(1, "gold", "3000.00", LocalDate.of(2023, 1, 1), previous); // unknown plan: never earns

        client.post().uri("/time-deposits/balance-updates?date=2024-02-15").exchange()
                .expectStatus().isAccepted();
        awaitRunsFinished();

        assertThat(storedDeposits()).containsExactly(new StoredDeposit(1, new BigDecimal("3000.00"), previous));
    }

    @Test
    void updateWithoutDepositsIsAcceptedAndFinishesAtOnce() {
        client.post().uri("/time-deposits/balance-updates?date=2024-02-15").exchange()
                .expectStatus().isAccepted();
        awaitRunsFinished();

        assertThat(storedDeposits()).isEmpty();
        assertThat(runStatuses()).containsExactly("DONE");
    }

    @Test
    void tenWorkersSharingOneRunPayEveryDepositExactlyOnce() {
        // Ten drains at once stand in for ten instances; the background poller joins in as an eleventh.
        Flux.range(1, 40)
                .concatMap(id -> insert(id, "basic", "1000.00", LocalDate.of(2024, 1, 1), null))
                .blockLast();
        updateBalances.updateBalances(AS_OF).block(); // 20 pages of 2

        Flux.range(0, 10).flatMap(instance -> worker.drain(4)).blockLast();
        awaitRunsFinished();

        // Two workers on one page would pay it twice: 1001.66 instead of 1000.83.
        assertThat(storedDeposits()).hasSize(40)
                .extracting(StoredDeposit::balance).containsOnly(new BigDecimal("1000.83"));
        assertThat(pageStatuses()).hasSize(20).containsOnly("DONE");
        assertThat(runStatuses()).containsExactly("DONE");
    }

    @Test
    void concurrentUpdatesEachApplyInterestWithoutOverwritingTheOther() {
        // Without row locks, both runs could read 1000.00 and both write 1000.83, losing one run's interest.
        Flux.range(1, 40)
                .concatMap(id -> insert(id, "basic", "1000.00", LocalDate.of(2024, 1, 1), null))
                .blockLast();

        Mono.when(updateBalances.updateBalances(AS_OF), updateBalances.updateBalances(AS_OF)).block();
        awaitRunsFinished();

        // 1000.00 + 0.83 = 1000.83, then 1000.83 + 0.83 (0.834... rounded) = 1001.66
        assertThat(storedDeposits()).hasSize(40)
                .extracting(StoredDeposit::balance).containsOnly(new BigDecimal("1001.66"));
    }

    private void insertDeposit(int id, String planType, String balance, LocalDate openedDate,
                               LocalDate lastInterestAppliedDate) {
        insert(id, planType, balance, openedDate, lastInterestAppliedDate).block();
    }

    private Mono<Void> insert(int id, String planType, String balance, LocalDate openedDate,
                              LocalDate lastInterestAppliedDate) {
        GenericExecuteSpec insert = db.sql("""
                        INSERT INTO "timeDeposits" ("id", "planType", "balance", "openedDate", "lastInterestAppliedDate")
                        VALUES (:id, :planType, :balance, :openedDate, :lastInterestAppliedDate)""")
                .bind("id", id)
                .bind("planType", planType)
                .bind("balance", new BigDecimal(balance))
                .bind("openedDate", openedDate);
        insert = lastInterestAppliedDate == null
                ? insert.bindNull("lastInterestAppliedDate", LocalDate.class)
                : insert.bind("lastInterestAppliedDate", lastInterestAppliedDate);
        return insert.then();
    }

    private void insertWithdrawal(int id, int timeDepositId, String amount, LocalDate date) {
        db.sql("""
                        INSERT INTO "withdrawals" ("id", "timeDepositId", "amount", "date")
                        VALUES (:id, :timeDepositId, :amount, :date)""")
                .bind("id", id)
                .bind("timeDepositId", timeDepositId)
                .bind("amount", new BigDecimal(amount))
                .bind("date", date)
                .then()
                .block();
    }

    private List<StoredDeposit> storedDeposits() {
        return db.sql("""
                        SELECT "id", "balance", "lastInterestAppliedDate" FROM "timeDeposits" ORDER BY "id"
                        """)
                .map(row -> new StoredDeposit(row.get("id", Integer.class), row.get("balance", BigDecimal.class),
                        row.get("lastInterestAppliedDate", LocalDate.class)))
                .all()
                .collectList()
                .block();
    }

    // The update runs in the background: waits until no run is RUNNING any more.
    private void awaitRunsFinished() {
        Mono.defer(() -> db.sql("SELECT COUNT(*) AS \"running\" FROM \"balanceUpdateRuns\" WHERE \"status\" = 'RUNNING'")
                        .map(row -> row.get("running", Long.class))
                        .one())
                .filter(running -> running == 0)
                .repeatWhenEmpty(checks -> checks.delayElements(Duration.ofMillis(100)))
                .timeout(Duration.ofSeconds(30))
                .block();
    }

    private List<String> runStatuses() {
        return db.sql("SELECT \"status\" FROM \"balanceUpdateRuns\" ORDER BY \"id\"")
                .map(row -> row.get("status", String.class)).all().collectList().block();
    }

    private List<String> pageStatuses() {
        return db.sql("SELECT \"status\" FROM \"balanceUpdatePages\" ORDER BY \"id\"")
                .map(row -> row.get("status", String.class)).all().collectList().block();
    }

    private record StoredDeposit(int id, BigDecimal balance, LocalDate lastInterestAppliedDate) {
    }
}
