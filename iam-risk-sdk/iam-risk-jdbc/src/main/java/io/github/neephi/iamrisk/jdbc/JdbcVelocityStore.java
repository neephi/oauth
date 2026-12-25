package io.github.neephi.iamrisk.jdbc;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import io.github.neephi.iamrisk.core.RiskVelocityResult;
import io.github.neephi.iamrisk.core.RiskVelocityStore;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.Objects;
import javax.sql.DataSource;

/** JDBC implementation compatible with MySQL, PostgreSQL, and SQLite. */
public final class JdbcVelocityStore implements RiskVelocityStore {

    private static final String CREATE_EVENTS = """
            CREATE TABLE IF NOT EXISTS iam_risk_velocity_events (
                tenant_key VARCHAR(128) NOT NULL,
                event_id VARCHAR(128) NOT NULL,
                expires_at BIGINT NOT NULL,
                PRIMARY KEY (tenant_key, event_id)
            )
            """;
    private static final String CREATE_MEMBERS = """
            CREATE TABLE IF NOT EXISTS iam_risk_velocity_members (
                tenant_key VARCHAR(128) NOT NULL,
                subject_key VARCHAR(128) NOT NULL,
                metric VARCHAR(128) NOT NULL,
                member_key VARCHAR(128) NOT NULL,
                last_seen BIGINT NOT NULL,
                expires_at BIGINT NOT NULL,
                PRIMARY KEY (tenant_key, subject_key, metric, member_key)
            )
            """;

    private final DataSource dataSource;

    public JdbcVelocityStore(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        initializeSchema();
    }

    @Override
    public RiskVelocityResult recordEvent(RiskVelocityEvent event, long windowMillis, long retentionMillis) {
        Objects.requireNonNull(event, "event");
        requirePositive(windowMillis, "windowMillis");
        requirePositive(retentionMillis, "retentionMillis");
        long expiresAt = addSaturated(event.occurredAtEpochMillis(), retentionMillis);

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                pruneExpiredEvents(connection, event.occurredAtEpochMillis());
                pruneExpiredMembers(connection, event.tenantKey(), event.subjectKey(), event.metric(),
                        event.occurredAtEpochMillis());

                boolean duplicate = !insertEvent(connection, event, expiresAt);
                if (!duplicate) {
                    refreshMemberRetention(connection, event, expiresAt);
                    upsertMember(connection, event, expiresAt);
                }

                long count = countWindow(connection, event.tenantKey(), event.subjectKey(), event.metric(),
                        event.occurredAtEpochMillis(), windowMillis);
                connection.commit();
                return new RiskVelocityResult(duplicate, count);
            } catch (SQLException | RuntimeException exception) {
                rollback(connection, exception);
                throw exception;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to record JDBC IAM velocity event", exception);
        }
    }

    @Override
    public long countWindow(
            String tenantKey,
            String subjectKey,
            String metric,
            long nowEpochMillis,
            long windowMillis) {
        requireText(tenantKey, "tenantKey");
        requireText(subjectKey, "subjectKey");
        requireText(metric, "metric");
        if (nowEpochMillis < 0) {
            throw new IllegalArgumentException("nowEpochMillis must not be negative");
        }
        requirePositive(windowMillis, "windowMillis");

        try (Connection connection = dataSource.getConnection()) {
            return countWindow(connection, tenantKey, subjectKey, metric, nowEpochMillis, windowMillis);
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to count JDBC IAM velocity window", exception);
        }
    }

    /** Delete all expired event markers and velocity members; schedule this from application maintenance. */
    public long purgeExpired(long nowEpochMillis) {
        if (nowEpochMillis < 0) {
            throw new IllegalArgumentException("nowEpochMillis must not be negative");
        }
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement eventsStatement = connection.prepareStatement(
                    "DELETE FROM iam_risk_velocity_events WHERE expires_at <= ?");
                    PreparedStatement membersStatement = connection.prepareStatement(
                            "DELETE FROM iam_risk_velocity_members WHERE expires_at <= ?")) {
                eventsStatement.setLong(1, nowEpochMillis);
                membersStatement.setLong(1, nowEpochMillis);
                long deleted = eventsStatement.executeUpdate() + (long) membersStatement.executeUpdate();
                connection.commit();
                return deleted;
            } catch (SQLException | RuntimeException exception) {
                rollback(connection, exception);
                throw exception;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to purge expired JDBC IAM velocity data", exception);
        }
    }

    private void initializeSchema() {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(CREATE_EVENTS);
            statement.execute(CREATE_MEMBERS);
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to initialize JDBC IAM velocity schema", exception);
        }
    }

    private static boolean insertEvent(Connection connection, RiskVelocityEvent event, long expiresAt)
            throws SQLException {
        Long existingExpiry = eventExpiry(connection, event.tenantKey(), event.eventId());
        if (existingExpiry != null) {
            if (existingExpiry > event.occurredAtEpochMillis()) {
                return false;
            }
            deleteEvent(connection, event.tenantKey(), event.eventId());
        }

        Savepoint savepoint = connection.setSavepoint();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO iam_risk_velocity_events (tenant_key, event_id, expires_at) VALUES (?, ?, ?)")) {
            statement.setString(1, event.tenantKey());
            statement.setString(2, event.eventId());
            statement.setLong(3, expiresAt);
            statement.executeUpdate();
            connection.releaseSavepoint(savepoint);
            return true;
        } catch (SQLException exception) {
            connection.rollback(savepoint);
            Long concurrentExpiry = eventExpiry(connection, event.tenantKey(), event.eventId());
            if (concurrentExpiry != null && concurrentExpiry > event.occurredAtEpochMillis()) {
                return false;
            }
            throw exception;
        }
    }

    private static void upsertMember(Connection connection, RiskVelocityEvent event, long expiresAt)
            throws SQLException {
        if (updateMember(connection, event, expiresAt) != 0) {
            return;
        }

        Savepoint savepoint = connection.setSavepoint();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO iam_risk_velocity_members
                    (tenant_key, subject_key, metric, member_key, last_seen, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            bindMember(statement, event);
            statement.setLong(5, event.occurredAtEpochMillis());
            statement.setLong(6, expiresAt);
            statement.executeUpdate();
            connection.releaseSavepoint(savepoint);
        } catch (SQLException exception) {
            connection.rollback(savepoint);
            if (updateMember(connection, event, expiresAt) == 0) {
                throw exception;
            }
        }
    }

    private static int updateMember(Connection connection, RiskVelocityEvent event, long expiresAt)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE iam_risk_velocity_members
                SET last_seen = CASE WHEN last_seen < ? THEN ? ELSE last_seen END,
                    expires_at = CASE WHEN expires_at < ? THEN ? ELSE expires_at END
                WHERE tenant_key = ? AND subject_key = ? AND metric = ? AND member_key = ?
                """)) {
            statement.setLong(1, event.occurredAtEpochMillis());
            statement.setLong(2, event.occurredAtEpochMillis());
            statement.setLong(3, expiresAt);
            statement.setLong(4, expiresAt);
            bindMember(statement, 5, event);
            return statement.executeUpdate();
        }
    }

    private static void refreshMemberRetention(Connection connection, RiskVelocityEvent event, long expiresAt)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE iam_risk_velocity_members
                SET expires_at = CASE WHEN expires_at < ? THEN ? ELSE expires_at END
                WHERE tenant_key = ? AND subject_key = ? AND metric = ?
                """)) {
            statement.setLong(1, expiresAt);
            statement.setLong(2, expiresAt);
            statement.setString(3, event.tenantKey());
            statement.setString(4, event.subjectKey());
            statement.setString(5, event.metric());
            statement.executeUpdate();
        }
    }

    private static long countWindow(
            Connection connection,
            String tenantKey,
            String subjectKey,
            String metric,
            long nowEpochMillis,
            long windowMillis) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(DISTINCT member_key) FROM iam_risk_velocity_members
                WHERE tenant_key = ? AND subject_key = ? AND metric = ?
                  AND last_seen >= ? AND expires_at > ?
                """)) {
            statement.setString(1, tenantKey);
            statement.setString(2, subjectKey);
            statement.setString(3, metric);
            statement.setLong(4, Math.max(0, nowEpochMillis - windowMillis));
            statement.setLong(5, nowEpochMillis);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getLong(1);
            }
        }
    }

    private static void pruneExpiredEvents(Connection connection, long nowEpochMillis) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM iam_risk_velocity_events WHERE expires_at <= ?")) {
            statement.setLong(1, nowEpochMillis);
            statement.executeUpdate();
        }
    }

    private static void pruneExpiredMembers(
            Connection connection, String tenantKey, String subjectKey, String metric, long nowEpochMillis)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                DELETE FROM iam_risk_velocity_members
                WHERE tenant_key = ? AND subject_key = ? AND metric = ? AND expires_at <= ?
                """)) {
            statement.setString(1, tenantKey);
            statement.setString(2, subjectKey);
            statement.setString(3, metric);
            statement.setLong(4, nowEpochMillis);
            statement.executeUpdate();
        }
    }

    private static Long eventExpiry(Connection connection, String tenantKey, String eventId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT expires_at FROM iam_risk_velocity_events WHERE tenant_key = ? AND event_id = ?
                """)) {
            statement.setString(1, tenantKey);
            statement.setString(2, eventId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getLong(1) : null;
            }
        }
    }

    private static void deleteEvent(Connection connection, String tenantKey, String eventId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM iam_risk_velocity_events WHERE tenant_key = ? AND event_id = ?")) {
            statement.setString(1, tenantKey);
            statement.setString(2, eventId);
            statement.executeUpdate();
        }
    }

    private static void bindMember(PreparedStatement statement, RiskVelocityEvent event) throws SQLException {
        bindMember(statement, 1, event);
    }

    private static void bindMember(PreparedStatement statement, int startIndex, RiskVelocityEvent event)
            throws SQLException {
        statement.setString(startIndex, event.tenantKey());
        statement.setString(startIndex + 1, event.subjectKey());
        statement.setString(startIndex + 2, event.metric());
        statement.setString(startIndex + 3, event.memberKey());
    }

    private static void rollback(Connection connection, Exception original) {
        try {
            connection.rollback();
        } catch (SQLException rollbackException) {
            original.addSuppressed(rollbackException);
        }
    }

    private static long addSaturated(long timestamp, long duration) {
        try {
            return Math.addExact(timestamp, duration);
        } catch (ArithmeticException exception) {
            return Long.MAX_VALUE;
        }
    }

    private static void requirePositive(long value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        if (value.length() > 128) {
            throw new IllegalArgumentException(name + " must not exceed 128 characters");
        }
    }
}