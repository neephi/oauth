package io.github.neephi.iamrisk.mongodb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import io.github.neephi.iamrisk.core.RiskVelocityEvent;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.containers.wait.strategy.Wait;

@Testcontainers(disabledWithoutDocker = true)
class MongoVelocityStoreIntegrationTest {

    @Container
    private static final GenericContainer<?> MONGO = new GenericContainer<>(DockerImageName.parse("mongo:7.0.14"))
            .withExposedPorts(27017)
            .waitingFor(Wait.forLogMessage(".*Waiting for connections.*\\n", 1));

    @Test
    void storesDeduplicatedTenantScopedVelocityEventsInMongo() {
        String databaseName = "iamrisk_" + UUID.randomUUID().toString().replace("-", "");
        try (MongoClient client = MongoClients.create("mongodb://" + MONGO.getHost() + ":"
                + MONGO.getMappedPort(27017))) {
            MongoVelocityStore store = new MongoVelocityStore(client, databaseName);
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
        }
    }

    private static RiskVelocityEvent event(String tenant, String eventId, String member, long occurredAt) {
        return new RiskVelocityEvent(tenant, "subject-a", "failed-login", eventId, member, occurredAt);
    }
}