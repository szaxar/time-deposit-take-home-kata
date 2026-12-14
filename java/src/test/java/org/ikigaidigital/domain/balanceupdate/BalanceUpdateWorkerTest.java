package org.ikigaidigital.domain.balanceupdate;

import org.ikigaidigital.domain.FakeTransactionRunner;
import org.ikigaidigital.domain.StandardCalculator;
import org.ikigaidigital.domain.InMemoryTimeDepositRepository;
import org.ikigaidigital.domain.TimeDeposit;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.ikigaidigital.domain.balanceupdate.InMemoryBalanceUpdateQueue.Status.DONE;
import static org.ikigaidigital.domain.balanceupdate.InMemoryBalanceUpdateQueue.Status.FAILED;
import static org.ikigaidigital.domain.balanceupdate.InMemoryBalanceUpdateQueue.Status.PENDING;

class BalanceUpdateWorkerTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);
    private static final LocalDate AS_OF = LocalDate.of(2024, 2, 15); // 45 days after OPENED
    private static final int MAX_ATTEMPTS = 3;

    private final FakeTransactionRunner transactions = new FakeTransactionRunner();
    private final InMemoryTimeDepositRepository repository = new InMemoryTimeDepositRepository();
    private final InMemoryBalanceUpdateQueue queue = new InMemoryBalanceUpdateQueue(repository);
    private final BalanceUpdateWorker worker =
            new BalanceUpdateWorker(queue, repository, transactions, StandardCalculator.create(), MAX_ATTEMPTS);

    @Test
    void processesOnePageAtATimeAndOnlyItsDeposits() {
        repository.add(basicDeposits(1, 4));
        enqueue(2); // pages [1, 2] and [3, open end]

        assertThat(worker.processNextPage().block()).isTrue();

        assertThat(repository.balances()).containsExactly(1000.83, 1000.83, 1000.00, 1000.00);
        assertThat(queue.pageStatuses()).containsExactly(DONE, PENDING);
        assertThat(queue.runStatus(1)).isEqualTo("RUNNING");
    }

    @Test
    void finishesTheRunWithItsLastPage() {
        repository.add(basicDeposits(1, 4));
        enqueue(2);

        worker.processNextPage().block();
        worker.processNextPage().block();

        assertThat(repository.balances()).containsOnly(1000.83);
        assertThat(queue.runStatus(1)).isEqualTo("DONE");
    }

    @Test
    void appliesInterestAsOfTheRunsDateAndRecordsOnlyWhereItWasEarned() {
        repository.add(List.of(
                new TimeDeposit(1, "basic", 1000.00, OPENED),
                new TimeDeposit(2, "premium", 1000.00, OPENED))); // 45 days: premium needs more than 45
        enqueue(2);

        worker.processNextPage().block();

        assertThat(repository.stored(1).getLastInterestAppliedDate()).isEqualTo(AS_OF);
        assertThat(repository.stored(2).getLastInterestAppliedDate()).isNull();
        assertThat(repository.stored(2).getBalance()).isEqualTo(1000.00);
    }

    @Test
    void reportsNoWorkWhenNoPageIsPending() {
        assertThat(worker.processNextPage().block()).isFalse();
        assertThat(transactions.count.get()).isEqualTo(1); // looking for a page is the only transaction
    }

    @Test
    void returnsAFailedPageToTheQueueWithTheAttemptCounted() {
        repository.add(basicDeposits(1, 2));
        enqueue(2);
        repository.failingId = 1;

        assertThat(worker.processNextPage().block()).isTrue();

        assertThat(queue.pageStatuses()).containsExactly(PENDING);
        assertThat(queue.page(0).attempts).isEqualTo(1);
        assertThat(queue.page(0).lastError).isEqualTo("IllegalStateException: database unavailable");
        assertThat(repository.balances()).containsOnly(1000.00);
        assertThat(queue.runStatus(1)).isEqualTo("RUNNING");
    }

    @Test
    void givesUpOnAPageAfterTheLastAttemptAndMarksTheRunFailed() {
        repository.add(basicDeposits(1, 2));
        enqueue(1); // pages [1, 1] and [2, open end]
        repository.failingId = 1;

        worker.drain(1).block();

        assertThat(queue.pageStatuses()).containsExactly(FAILED, DONE);
        assertThat(queue.page(0).attempts).isEqualTo(MAX_ATTEMPTS);
        assertThat(repository.balances()).containsExactly(1000.00, 1000.83); // the other page was still paid
        assertThat(queue.runStatus(1)).isEqualTo("FAILED");
    }

    @Test
    void drainWorksThroughEveryPendingPageAndStops() {
        repository.add(basicDeposits(1, 5));
        enqueue(2);

        worker.drain(2).block();

        assertThat(repository.balances()).containsOnly(1000.83);
        assertThat(queue.pageStatuses()).containsOnly(DONE);
        assertThat(queue.runStatus(1)).isEqualTo("DONE");
    }

    @Test
    void drainUpdatesPagesAtTheSameTimeButNoMoreThanTheConcurrencyAllows() {
        repository.add(basicDeposits(1, 6));
        enqueue(1);
        repository.delay = Duration.ofMillis(20); // each page stays in progress long enough to overlap

        worker.drain(2).block();

        assertThat(repository.mostPagesAtOnce.get()).isEqualTo(2);
        assertThat(repository.balances()).containsOnly(1000.83);
    }

    @Test
    void reportsAnErrorBeforeAnyPageIsClaimedSoThePollerCanRetryLater() {
        queue.claimFails = true;

        assertThatThrownBy(() -> worker.processNextPage().block()).hasMessage("database unavailable");
    }

    @Test
    void rejectsAMaxAttemptsThatWouldNeverTryAPage() {
        assertThatThrownBy(() -> new BalanceUpdateWorker(queue, repository, transactions, StandardCalculator.create(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void enqueue(int pageSize) {
        transactions.inTransaction(queue.enqueue(AS_OF, pageSize)).block();
    }

    private static List<TimeDeposit> basicDeposits(int firstId, int lastId) {
        return IntStream.rangeClosed(firstId, lastId)
                .mapToObj(id -> new TimeDeposit(id, "basic", 1000.00, OPENED))
                .toList();
    }
}
