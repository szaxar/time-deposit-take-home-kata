package org.ikigaidigital.domain;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.ikigaidigital.domain.FakeTransactionRunner.requireTransaction;

/**
 * Hands out and stores copies, like a database would: a worker that forgot to save would leave balances unchanged.
 */
public class InMemoryTimeDepositRepository implements TimeDepositRepository {

    private final ConcurrentSkipListMap<Integer, TimeDeposit> rows = new ConcurrentSkipListMap<>();
    public volatile Integer failingId;
    public volatile Duration delay = Duration.ZERO;
    private final AtomicInteger pagesInProgress = new AtomicInteger();
    public final AtomicInteger mostPagesAtOnce = new AtomicInteger();

    public void add(List<TimeDeposit> deposits) {
        deposits.forEach(d -> rows.put(d.getId(), copy(d)));
    }

    public TimeDeposit stored(int id) {
        return rows.get(id);
    }

    public List<Double> balances() {
        return rows.values().stream().map(TimeDeposit::getBalance).toList();
    }

    public Set<Integer> ids() {
        return rows.keySet();
    }

    // Deposits only: withdrawals are joined in SQL, which the integration tests cover.
    @Override
    public Flux<TimeDepositDetails> findPageWithWithdrawals(int afterId, int limit) {
        return Flux.fromIterable(rows.tailMap(afterId, false).values())
                .take(limit)
                .map(d -> new TimeDepositDetails(d.getId(), d.getPlanType(), BigDecimal.valueOf(d.getBalance()),
                        d.getOpenedDate(), d.getLastInterestAppliedDate(), List.of()));
    }

    @Override
    public Flux<TimeDeposit> findForUpdate(IdRange range) {
        return requireTransaction()
                .then(Mono.fromRunnable(() -> mostPagesAtOnce.accumulateAndGet(pagesInProgress.incrementAndGet(), Math::max)))
                // Keeps the page in progress for a moment, as a real query would, so other pages can start meanwhile.
                .then(Mono.delay(delay))
                .thenMany(Flux.defer(() -> {
                    if (failingId != null && failingId >= range.firstId() && failingId <= range.lastId()) {
                        pagesInProgress.decrementAndGet();
                        return Flux.error(new IllegalStateException("database unavailable"));
                    }
                    return Flux.fromIterable(rows.subMap(range.firstId(), true, range.lastId(), true).values())
                            .map(this::copy);
                }));
    }

    @Override
    public Mono<Void> saveBalances(List<TimeDeposit> deposits) {
        return requireTransaction().then(Mono.fromRunnable(() -> {
            deposits.forEach(d -> rows.put(d.getId(), copy(d)));
            pagesInProgress.decrementAndGet();
        }));
    }

    private TimeDeposit copy(TimeDeposit d) {
        return new TimeDeposit(d.getId(), d.getPlanType(), d.getBalance(), d.getOpenedDate(),
                d.getLastInterestAppliedDate());
    }
}
