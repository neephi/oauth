package io.github.neephi.iamrisk.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SuppressWarnings({"rawtypes", "deprecation"})
class JdbcVelocityStoreIntegrationTest {

    @Container
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Test
    void persistsAndCountsVelocityFeaturesInMySql() {
        verifyBackend(dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
    }

    @Test
    void persistsAndCountsVelocityFeaturesInPostgreSql() {
        verifyBackend(dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    private static DriverManagerDataSource dataSource(String url, String username, String password) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setUrl(url);
        dataSource.setUsername(username);
        dataSource.setPassword(password);
        return dataSource;
    }

    private static void verifyBackend(DriverManagerDataSource dataSource) {
        JdbcVelocityStore store = new JdbcVelocityStore(dataSource);
        RiskVelocityEvent first = event("tenant", "event-1", "account-a", 1_000);

        assertFalse(store.recordEvent(first, 5_000, 20_000).duplicate());
        assertTrue(store.recordEvent(first, 5_000, 20_000).duplicate());
        store.recordEvent(event("tenant", "event-2", "account-a", 1_200), 5_000, 20_000);
        store.recordEvent(event("tenant", "event-3", "account-b", 1_300), 5_000, 20_000);
        store.recordEvent(new RiskVelocityEvent("tenant", "subject", "admin-action", "event-4", "account-a", 1_400),
                5_000, 20_000);

        assertEquals(2, store.countWindow("tenant", "subject", "failed-login", 1_500, 5_000));
        assertEquals(0, store.countWindow("another-tenant", "subject", "failed-login", 1_500, 5_000));
        assertEquals(1, store.countWindow("tenant", "subject", "admin-action", 1_500, 5_000));
        assertEquals(0, store.countWindow("tenant", "subject", "failed-login", 21_300, 5_000));
    }

    private static RiskVelocityEvent event(String tenant, String eventId, String member, long occurredAt) {
        return new RiskVelocityEvent(tenant, "subject", "failed-login", eventId, member, occurredAt);
    }
}