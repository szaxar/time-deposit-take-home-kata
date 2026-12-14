package org.ikigaidigital.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TimeDepositServiceTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    private final InMemoryTimeDepositRepository repository = new InMemoryTimeDepositRepository();
    private final TimeDepositService service = new TimeDepositService(repository);

    @Test
    void returnsAFullPageAndWhereTheNextOneStarts() {
        repository.add(deposits(1, 5));

        TimeDepositPage page = service.retrievePage(Integer.MIN_VALUE, 2).block();

        assertThat(page.deposits()).extracting(TimeDepositDetails::id).containsExactly(1, 2);
        assertThat(page.nextAfterId()).isEqualTo(2);
    }

    @Test
    void continuesAfterTheGivenId() {
        repository.add(deposits(1, 5));

        TimeDepositPage page = service.retrievePage(2, 2).block();

        assertThat(page.deposits()).extracting(TimeDepositDetails::id).containsExactly(3, 4);
        assertThat(page.nextAfterId()).isEqualTo(4);
    }

    @Test
    void hasNoNextPageWhenTheLastPageIsExactlyFull() {
        // 4 deposits, pages of 2: the second page is full, but nothing follows it, so no empty third page is offered.
        repository.add(deposits(1, 4));

        TimeDepositPage page = service.retrievePage(2, 2).block();

        assertThat(page.deposits()).extracting(TimeDepositDetails::id).containsExactly(3, 4);
        assertThat(page.nextAfterId()).isNull();
    }

    @Test
    void hasNoNextPageWhenTheLastPageIsPartlyFilled() {
        repository.add(deposits(1, 3));

        TimeDepositPage page = service.retrievePage(2, 2).block();

        assertThat(page.deposits()).extracting(TimeDepositDetails::id).containsExactly(3);
        assertThat(page.nextAfterId()).isNull();
    }

    @Test
    void returnsAnEmptyPageAfterTheLastDeposit() {
        repository.add(deposits(1, 2));

        TimeDepositPage page = service.retrievePage(2, 2).block();

        assertThat(page.deposits()).isEmpty();
        assertThat(page.nextAfterId()).isNull();
    }

    @Test
    void rejectsALimitThatCouldReturnNothing() {
        assertThatThrownBy(() -> service.retrievePage(0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private static List<TimeDeposit> deposits(int firstId, int lastId) {
        return IntStream.rangeClosed(firstId, lastId)
                .mapToObj(id -> new TimeDeposit(id, "basic", 1000.00, OPENED))
                .toList();
    }
}
