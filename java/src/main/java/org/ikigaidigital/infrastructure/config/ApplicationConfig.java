package org.ikigaidigital.infrastructure.config;

import org.ikigaidigital.domain.TimeDepositCalculator;
import org.ikigaidigital.domain.TimeDepositRepository;
import org.ikigaidigital.domain.TimeDepositService;
import org.ikigaidigital.domain.TransactionRunner;
import org.ikigaidigital.domain.balanceupdate.BalanceUpdateQueue;
import org.ikigaidigital.domain.balanceupdate.BalanceUpdateService;
import org.ikigaidigital.domain.balanceupdate.BalanceUpdateWorker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Wires the domain here so that it stays free of Spring annotations.
@Configuration
class ApplicationConfig {

    @Bean
    TimeDepositService timeDepositService(TimeDepositRepository repository) {
        return new TimeDepositService(repository);
    }

    @Bean
    BalanceUpdateService balanceUpdateService(BalanceUpdateQueue queue,
                                              TransactionRunner transactions,
                                              @Value("${time-deposits.update.page-size}") int pageSize) {
        return new BalanceUpdateService(queue, transactions, pageSize);
    }

    @Bean
    BalanceUpdateWorker balanceUpdateWorker(BalanceUpdateQueue queue,
                                            TimeDepositRepository repository,
                                            TransactionRunner transactions,
                                            TimeDepositCalculator calculator,
                                            @Value("${time-deposits.worker.max-attempts}") int maxAttempts) {
        return new BalanceUpdateWorker(queue, repository, transactions, calculator, maxAttempts);
    }
}
