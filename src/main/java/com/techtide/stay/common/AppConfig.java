package com.techtide.stay.common;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.time.Clock;
import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Application-wide beans: clock, scheduling, distributed locks and OpenAPI metadata. */
@Configuration
@EnableAsync(proxyTargetClass = true)
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class AppConfig {
    /** @return the clock used for all "now" and "today" decisions */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * @param dataSource the application's PostgreSQL data source
     * @return a ShedLock provider that uses database time, so server clock drift does not matter
     */
    @Bean
    public LockProvider lockProvider(DataSource dataSource) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(new JdbcTemplate(dataSource)).usingDbTime().build());
    }

    /**
     * @param brand configurable product name
     * @return OpenAPI document metadata, including the two authentication schemes shown in Swagger UI
     */
    @Bean
    public OpenAPI openApi(@Value("${app.brand-name}") String brand) {
        return new OpenAPI()
                .info(new Info().title(brand + " API").version("1.0.0")
                        .description("Multi-tenant hotel booking engine, channel sync and analytics. "
                                + "Money is in minor units (pence, cents, kobo). Stay ranges are [checkIn, checkOut)."))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"))
                        .addSecuritySchemes("widgetKey", new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name("X-Widget-Key")));
    }
}
