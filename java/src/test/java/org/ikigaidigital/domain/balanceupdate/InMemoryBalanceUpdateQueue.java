package org.ikigaidigital.domain.balanceupdate;

import org.ikigaidigital.domain.IdRange;
import org.ikigaidigital.domain.InMemoryTimeDepositRepository;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import static org.ikigaidigital.domain.FakeTransactionRunner.requireTransaction;

/**
 * Pages split from the repository's ids, like the real queue splits the table. A claimed page is held as CLAIMED,
 * standing in for the row lock; the worker always ends a claim with markDone or recordFailure.
 */
class InMemoryBalanceUpdateQueue implements BalanceUpdateQueue {

    enum Status { PENDING, CLAIMED, DONE, FAILED }

    static final class Page {
        final long id;
        final long runId;
        final IdRange range;
        Status status = Status.PENDING;
        int attempts;
        String lastError;

        Page(long id, long runId, IdRange range) {
            this.id = id;
            this.runId = runId;
            this.range = range;
        }
    }

    private final InMemoryTimeDepositRepository deposits;
    private final List<Page> pages = new ArrayList<>();
    private final Map<Long, LocalDate> runDates = new ConcurrentHashMap<>();
    private final Map<Long, String> runStatuses = new ConcurrentHashMap<>();
    volatile boolean claimFails;

    InMemoryBalanceUpdateQueue(InMemoryTimeDepositRepository deposits) {
        this.deposits = deposits;
    }

    synchronized List<Status> pageStatuses() {
        return pages.stream().map(p -> p.status).toList();
    }

    synchronized Page page(int index) {
        return pages.get(index);
    }

    synchronized List<IdRange> pageRanges() {
        return pages.stream().map(p -> p.range).toList();
    }

    String runStatus(long runId) {
        return runStatuses.get(runId);
    }

    LocalDate runDate(long runId) {
        return runDates.get(runId);
    }

    @Override
    public Mono<Long> enqueue(LocalDate asOfDate, int pageSize) {
        return requireTransaction().then(Mono.fromCallable(() -> {
            synchronized (this) {
                long runId = runDates.size() + 1;
                runDates.put(runId, asOfDate);
                runStatuses.put(runId, "RUNNING");
                List<Integer> ids = new ArrayList<>(deposits.ids());
                IntStream.iterate(0, i -> i < ids.size(), i -> i + pageSize)
                        .mapToObj(i -> new IdRange(ids.get(i),
                                i + pageSize < ids.size() ? ids.get(i + pageSize) - 1 : Integer.MAX_VALUE))
                        .forEach(range -> pages.add(new Page(pages.size() + 1, runId, range)));
                return runId;
            }
        }));
    }

    @Override
    public Mono<BalanceUpdatePage> claimNextPage() {
        return requireTransaction().then(Mono.defer(() -> {
            if (claimFails) {
                return Mono.error(new IllegalStateException("database unavailable"));
            }
            synchronized (this) {
                return pages.stream().filter(p -> p.status == Status.PENDING).findFirst()
                        .map(p -> {
                            p.status = Status.CLAIMED;
                            return Mono.just(new BalanceUpdatePage(p.id, p.runId, runDates.get(p.runId), p.range));
                        })
                        .orElse(Mono.empty());
            }
        }));
    }

    @Override
    public Mono<Void> markDone(long pageId) {
        return requireTransaction().then(Mono.fromRunnable(() -> {
            synchronized (this) {
                find(pageId).status = Status.DONE;
            }
        }));
    }

    @Override
    public Mono<Void> recordFailure(long pageId, String error, int maxAttempts) {
        return Mono.fromRunnable(() -> {
            synchronized (this) {
                Page page = find(pageId);
                page.attempts++;
                page.lastError = error;
                page.status = page.attempts >= maxAttempts ? Status.FAILED : Status.PENDING;
            }
        });
    }

    @Override
    public Mono<Void> finishRunIfComplete(long runId) {
        return Mono.fromRunnable(() -> {
            synchronized (this) {
                List<Page> ofRun = pages.stream().filter(p -> p.runId == runId).toList();
                boolean open = ofRun.stream().anyMatch(p -> p.status == Status.PENDING || p.status == Status.CLAIMED);
                if (!open && runStatuses.get(runId).equals("RUNNING")) {
                    runStatuses.put(runId, ofRun.stream().anyMatch(p -> p.status == Status.FAILED) ? "FAILED" : "DONE");
                }
            }
        });
    }

    private Page find(long pageId) {
        return pages.stream().filter(p -> p.id == pageId).findFirst().orElseThrow();
    }
}
