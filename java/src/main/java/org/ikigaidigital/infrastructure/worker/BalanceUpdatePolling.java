package org.ikigaidigital.infrastructure.worker;

import org.ikigaidigital.domain.balanceupdate.BalanceUpdateWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Checks the queue for pending pages at a fixed interval and works through them. Runs on every instance unless
 * {@code time-deposits.worker.enabled} is false, e.g. on instances that should only serve the API.
 */
@Component
@ConditionalOnProperty(name = "time-deposits.worker.enabled", havingValue = "true", matchIfMissing = true)
class BalanceUpdatePolling implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(BalanceUpdatePolling.class);

    private final BalanceUpdateWorker worker;
    private final Duration pollInterval;
    private final int concurrency;
    private volatile Disposable polling;

    BalanceUpdatePolling(BalanceUpdateWorker worker,
                         @Value("${time-deposits.worker.poll-interval}") Duration pollInterval,
                         @Value("${time-deposits.worker.concurrency}") int concurrency) {
        this.worker = worker;
        this.pollInterval = pollInterval;
        this.concurrency = concurrency;
    }

    @Override
    public void start() {
        polling = Flux.interval(Duration.ZERO, pollInterval)
                // A drain that outlasts the interval is not joined by a second one; ticks meanwhile are skipped.
                .onBackpressureDrop()
                .concatMap(tick -> worker.drain(concurrency)
                        .onErrorResume(error -> {
                            log.warn("Balance update worker stopped; it resumes at the next poll", error);
                            return Mono.empty();
                        }), 1)
                .subscribe();
    }

    // Cancels the pages in progress: their transactions roll back and the pages become pending for other instances.
    @Override
    public void stop() {
        polling.dispose();
    }

    @Override
    public boolean isRunning() {
        return polling != null && !polling.isDisposed();
    }
}
