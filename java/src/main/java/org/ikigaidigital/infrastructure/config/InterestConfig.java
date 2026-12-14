package org.ikigaidigital.infrastructure.config;

import org.ikigaidigital.domain.TimeDepositCalculator;
import org.ikigaidigital.domain.interest.InterestStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

import java.util.List;

/**
 * Registers every {@link InterestStrategy} in the interest package as a bean, without Spring annotations on the
 * strategies themselves, and gives them all to the calculator. A new plan is a new strategy class: nothing to change
 * here or in the calculator.
 */
@Configuration
@ComponentScan(basePackageClasses = InterestStrategy.class, useDefaultFilters = false,
        includeFilters = @Filter(type = FilterType.ASSIGNABLE_TYPE, classes = InterestStrategy.class))
class InterestConfig {

    @Bean
    TimeDepositCalculator timeDepositCalculator(List<InterestStrategy> strategies) {
        return new TimeDepositCalculator(strategies);
    }
}
