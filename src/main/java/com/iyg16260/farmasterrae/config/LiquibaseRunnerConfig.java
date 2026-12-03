package com.iyg16260.farmasterrae.config;

import liquibase.integration.spring.SpringLiquibase;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.liquibase.LiquibaseProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.util.CollectionUtils;

import javax.sql.DataSource;
import java.util.List;

/**
 * Applies the data-only Liquibase changelog once Hibernate has created the schema.
 * <p>
 * Liquibase auto-configuration is disabled so that it does not run before Hibernate. Instead, the
 * changelog runs from a {@link CommandLineRunner} that precedes every other runner, such as
 * {@link AdminBootstrapRunner}, so those runners can rely on the seeded profiles.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LiquibaseProperties.class)
public class LiquibaseRunnerConfig {

    /** Runs before every other runner so they can rely on the seeded profiles. */
    public static final int RUNNER_ORDER = Ordered.HIGHEST_PRECEDENCE;

    @Bean
    @Order(RUNNER_ORDER)
    public CommandLineRunner liquibaseDataSeedRunner(DataSource dataSource, LiquibaseProperties liquibaseProperties) {
        return args -> createLiquibase(dataSource, liquibaseProperties).afterPropertiesSet();
    }

    /**
     * Builds the {@link SpringLiquibase} instance without running it.
     */
    static SpringLiquibase createLiquibase(DataSource dataSource, LiquibaseProperties properties) {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(properties.getChangeLog());
        liquibase.setContexts(joinContexts(properties.getContexts()));
        liquibase.setDefaultSchema(properties.getDefaultSchema());
        liquibase.setDropFirst(properties.isDropFirst());
        liquibase.setShouldRun(properties.isEnabled());
        if (properties.getAnalyticsEnabled() != null) {
            liquibase.setAnalyticsEnabled(properties.getAnalyticsEnabled());
        }
        return liquibase;
    }

    /**
     * Joins the configured contexts into the comma-separated form Liquibase expects.
     * <p>
     * Returns {@code null} when no context is configured, so Liquibase applies its own default
     * instead of filtering on a literal {@code "null"} or {@code "[]"} context.
     */
    private static String joinContexts(List<String> contexts) {
        if (CollectionUtils.isEmpty(contexts)) {
            return null;
        }
        return String.join(",", contexts);
    }
}
