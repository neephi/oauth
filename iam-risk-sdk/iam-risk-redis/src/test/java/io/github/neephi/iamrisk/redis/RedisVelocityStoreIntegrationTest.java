package io.github.neephi.iamrisk.redis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import io.github.neephi.iamrisk.core.RiskVelocityStore;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class RedisVelocityStoreIntegrationTest {

    private static final String HMAC_SECRET = "sdk-integration-test-hmac-secret-32-bytes";

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7.4.2-alpine"))
            .withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;
    private static RedisVelocityStore velocityStore;
    private static StringRedisTemplate redis;

    @BeforeAll
    static void setUp() {
        connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();

        redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        velocityStore = new RedisVelocityStore(
                redis,
                loadScript("iam-risk/redis/dedup-and-window.lua", List.class),
                loadScript("iam-risk/redis/count-window.lua", Long.class),
                HMAC_SECRET);
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void executesLuaScriptsAndDeduplicatesRetriedEvents() {
        String tenant = UUID.randomUUID().toString();

        RedisVelocityStore.VelocityResult first = record(tenant, "subject-1", "login-fail", "event-1", 1_000);
        RedisVelocityStore.VelocityResult retry = record(tenant, "subject-1", "login-fail", "event-1", 1_100);
        RedisVelocityStore.VelocityResult second = record(tenant, "subject-1", "login-fail", "event-2", 1_200);

        assertFalse(first.duplicate());
        assertEquals(1, first.windowCount());
        assertTrue(retry.duplicate());
        assertEquals(1, retry.windowCount());
        assertFalse(second.duplicate());
        assertEquals(2, second.windowCount());
    }

    @Test
    void prunesExpiredMembersAndCountsOnlyTheRequestedWindow() {
        String tenant = UUID.randomUUID().toString();
        velocityStore.recordEvent(tenant, "source", "failed-logins", "old", 1_000, 10_000, 60);
        velocityStore.recordEvent(tenant, "source", "failed-logins", "recent", 5_000, 10_000, 60);

        assertEquals(1, velocityStore.countWindow(tenant, "source", "failed-logins", 8_000, 4_000));
        assertEquals(2, velocityStore.recordEvent(
                tenant, "source", "failed-logins", "current", 8_000, 4_000, 60).windowCount());
        assertEquals(2, velocityStore.countWindow(tenant, "source", "failed-logins", 8_000, 4_000));
    }

    @Test
    void isolatesTenantAndMetricKeysAndDoesNotStoreRawIdentifiers() {
        String tenant = "tenant-" + UUID.randomUUID();
        String subject = "subject-private";
        String eventId = "event-private";

        velocityStore.recordEvent(tenant, subject, "token-exchange", eventId, 1_000, 10_000, 60);
        velocityStore.recordEvent("other-tenant", subject, "token-exchange", eventId, 1_000, 10_000, 60);
        velocityStore.recordEvent(tenant, subject, "admin-call", "different-event", 1_000, 10_000, 60);

        assertEquals(1, velocityStore.countWindow(tenant, subject, "token-exchange", 2_000, 10_000));
        assertEquals(1, velocityStore.countWindow("other-tenant", subject, "token-exchange", 2_000, 10_000));
        assertEquals(1, velocityStore.countWindow(tenant, subject, "admin-call", 2_000, 10_000));
        assertTrue(redis.keys("*").stream().noneMatch(key -> key.contains(tenant)
                || key.contains(subject) || key.contains(eventId)));
    }

    @Test
    void implementsTheSharedCoreVelocityStoreContract() {
        RiskVelocityStore store = velocityStore;
        String tenant = UUID.randomUUID().toString();
        RiskVelocityEvent event = new RiskVelocityEvent(
                tenant, "subject", "token-exchange", "event-1", "client", 12_000);

        assertFalse(store.recordEvent(event, 5_000, 30_000).duplicate());
        assertTrue(store.recordEvent(event, 5_000, 30_000).duplicate());
        assertEquals(1, store.countWindow(tenant, "subject", "token-exchange", 13_000, 5_000));
    }

    private static RedisVelocityStore.VelocityResult record(
            String tenant,
            String subject,
            String metric,
            String eventId,
            long now) {
        return velocityStore.recordEvent(tenant, subject, metric, eventId, now, 1_500, 60);
    }

    private static <T> RedisScript<T> loadScript(String path, Class<T> resultType) {
        DefaultRedisScript<T> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(path));
        script.setResultType(resultType);
        script.getScriptAsString();
        return script;
    }
}