package org.ikigaidigital.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
class ClockConfig {

    // UTC so that "today" is the same on every instance, whatever the host's time zone.
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
