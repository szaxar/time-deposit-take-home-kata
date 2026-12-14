package org.ikigaidigital.infrastructure.persistence;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.r2dbc.convert.R2dbcCustomConversions;
import org.springframework.data.r2dbc.mapping.R2dbcMappingContext;

@Configuration
class PersistenceConfig {

    // The schema quotes its camelCase names ("timeDeposits", "planType"). Spring Data R2DBC does not quote by default,
    // and PostgreSQL would fold unquoted names to lower case, so the tables would not be found. Replaces Spring Boot's
    // mapping context, with the same type conversions.
    @Bean
    R2dbcMappingContext r2dbcMappingContext(R2dbcCustomConversions conversions) {
        R2dbcMappingContext context = new R2dbcMappingContext();
        context.setForceQuote(true);
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        return context;
    }
}
