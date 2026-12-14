package org.ikigaidigital.domain.balanceupdate;

import org.ikigaidigital.domain.FakeTransactionRunner;
import org.ikigaidigital.domain.IdRange;
import org.ikigaidigital.domain.InMemoryTimeDepositRepository;
import org.ikigaidigital.domain.TimeDeposit;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.ikigaidigital.domain.balanceupdate.InMemoryBalanceUpdateQueue.Status.PENDING;

class BalanceUpdateServiceTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);
    private static final LocalDate AS_OF = LocalDate.of(2024, 2, 15);

    private final FakeTransactionRunner transactions = new FakeTransactionRunner();
    private final InMemoryTimeDepositRepository repository = new InMemoryTimeDepositRepository();
    private final InMemoryBalanceUpdateQueue queue = new InMemoryBalanceUpdateQueue(repository);

    @Test
    void updateRecordsARunSplitIntoPagesWithoutChangingAnyBalance() {
        repository.add(basicDeposits(1, 5));

        service(2).updateBalances(AS_OF).block();

        assertThat(queue.runDate(1)).isEqualTo(AS_OF);
        assertThat(queue.runStatus(1)).isEqualTo("RUNNING");
        assertThat(queue.pageRanges()).containsExactly(
                new IdRange(1, 2), new IdRange(3, 4), new IdRange(5, Integer.MAX_VALUE));
        assertThat(queue.pageStatuses()).containsOnly(PENDING);
        assertThat(repository.balances()).containsOnly(1000.00); // the workers apply the interest, not the request
        assertThat(transactions.count.get()).isEqualTo(1);
    }

    @Test
    void updateWithoutDepositsRecordsARunThatIsAlreadyDone() {
        service(2).updateBalances(AS_OF).block();

        assertThat(queue.pageRanges()).isEmpty();
        assertThat(queue.runStatus(1)).isEqualTo("DONE");
    }

    @Test
    void updateRecordsNothingUntilSubscribed() {
        repository.add(basicDeposits(1, 1));

        service(1).updateBalances(AS_OF);

        assertThat(queue.runStatus(1)).isNull();
    }

    @Test
    void rejectsAPageSizeThatCouldNotSplitTheDeposits() {
        assertThatThrownBy(() -> service(0)).isInstanceOf(IllegalArgumentException.class);
    }

    private BalanceUpdateService service(int pageSize) {
        return new BalanceUpdateService(queue, transactions, pageSize);
    }

    private static List<TimeDeposit> basicDeposits(int firstId, int lastId) {
        return IntStream.rangeClosed(firstId, lastId)
                .mapToObj(id -> new TimeDeposit(id, "basic", 1000.00, OPENED))
                .toList();
    }
}
