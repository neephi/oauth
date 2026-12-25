package io.github.neephi.iamrisk.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteDataSource;

class JdbcVelocityStoreSqliteTest {

    @Test
    void deduplicatesEventsAndCountsDistinctMembersInTenantScopedWindows() throws SQLException {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        dataSource.setUrl("jdbc:sqlite:file:iam-risk-" + UUID.randomUUID() + "?mode=memory&cache=shared");

        try (Connection keepAlive = dataSource.getConnection()) {
            JdbcVelocityStore store = new JdbcVelocityStore(dataSource);

            assertFalse(store.recordEvent(event("tenant-a", "event-1", "member-a", 1_000), 5_000, 20_000)
                    .duplicate());
            assertTrue(store.recordEvent(event("tenant-a", "event-1", "member-a", 1_100), 5_000, 20_000)
                    .duplicate());
            assertFalse(store.recordEvent(event("tenant-a", "event-2", "member-a", 1_200), 5_000, 20_000)
                    .duplicate());
            assertFalse(store.recordEvent(event("tenant-a", "event-3", "member-b", 1_300), 5_000, 20_000)
                    .duplicate());
            assertFalse(store.recordEvent(event("tenant-b", "event-1", "member-a", 1_300), 5_000, 20_000)
                    .duplicate());
            assertFalse(store.recordEvent(new RiskVelocityEvent(
                    "tenant-a", "subject-a", "admin-action", "event-4", "member-a", 1_400), 5_000, 20_000)
                    .duplicate());

            assertEquals(2, store.countWindow("tenant-a", "subject-a", "failed-login", 1_500, 5_000));
            assertEquals(1, store.countWindow("tenant-b", "subject-a", "failed-login", 1_500, 5_000));
            assertEquals(1, store.countWindow("tenant-a", "subject-a", "admin-action", 1_500, 5_000));
            assertEquals(1, store.countWindow("tenant-a", "subject-a", "failed-login", 6_201, 5_000));
            assertEquals(0, store.countWindow("tenant-a", "subject-a", "failed-login", 21_300, 5_000));
        }
    }

    private static RiskVelocityEvent event(String tenant, String eventId, String member, long occurredAt) {
        return new RiskVelocityEvent(tenant, "subject-a", "failed-login", eventId, member, occurredAt);
    }
}