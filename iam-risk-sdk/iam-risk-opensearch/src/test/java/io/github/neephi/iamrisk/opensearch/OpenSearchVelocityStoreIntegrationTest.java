package io.github.neephi.iamrisk.opensearch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class OpenSearchVelocityStoreIntegrationTest {

    @Container
    private static final GenericContainer<?> OPENSEARCH = new GenericContainer<>(
            DockerImageName.parse("opensearchproject/opensearch:2.17.1"))
            .withExposedPorts(9200)
            .withEnv("discovery.type", "single-node")
            .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
            .withEnv("plugins.security.disabled", "true")
            .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m")
            .waitingFor(Wait.forHttp("/").forPort(9200).forStatusCode(200))
            .withStartupTimeout(Duration.ofMinutes(3));

    @Test
    void storesDeduplicatedVelocityFeaturesInOpenSearch() {
        String index = "iam-risk-" + UUID.randomUUID().toString().replace("-", "");
        OpenSearchVelocityStore store = new OpenSearchVelocityStore(
                URI.create("http://" + OPENSEARCH.getHost() + ":" + OPENSEARCH.getMappedPort(9200)), index);
        RiskVelocityEvent event = event("tenant-a", "event-1", "member-a", 1_000);

        assertFalse(store.recordEvent(event, 5_000, 20_000).duplicate());
        assertTrue(store.recordEvent(event, 5_000, 20_000).duplicate());
        store.recordEvent(event("tenant-a", "event-2", "member-a", 1_200), 5_000, 20_000);
        store.recordEvent(event("tenant-a", "event-3", "member-b", 1_300), 5_000, 20_000);
        store.recordEvent(event("tenant-b", "event-1", "member-a", 1_300), 5_000, 20_000);
        store.recordEvent(new RiskVelocityEvent(
                "tenant-a", "subject-a", "admin-action", "event-4", "member-a", 1_400), 5_000, 20_000);

        assertEquals(2, store.countWindow("tenant-a", "subject-a", "failed-login", 1_500, 5_000));
        assertEquals(1, store.countWindow("tenant-b", "subject-a", "failed-login", 1_500, 5_000));
        assertEquals(1, store.countWindow("tenant-a", "subject-a", "admin-action", 1_500, 5_000));
        assertEquals(0, store.countWindow("tenant-a", "subject-a", "failed-login", 21_300, 5_000));
        store.purgeExpired(21_300);
    }

    private static RiskVelocityEvent event(String tenant, String eventId, String member, long occurredAt) {
        return new RiskVelocityEvent(tenant, "subject-a", "failed-login", eventId, member, occurredAt);
    }
}