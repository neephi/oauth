# MongoDB velocity store

`iam-risk-mongodb` implements `RiskVelocityStore` using the MongoDB synchronous Java driver. It is in the upcoming `0.3.2-SNAPSHOT` SDK; use the Maven Central `0.3.2` coordinate only after the release is published.

## Dependency

Gradle:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-mongodb:0.3.2")
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.neephi</groupId>
  <artifactId>iam-risk-mongodb</artifactId>
  <version>0.3.2</version>
</dependency>
```

## Configure and use

The application owns the `MongoClient` lifecycle, connection pool, TLS, credentials, and database selection. The adapter creates its collections and query indexes when constructed.

```java
try (MongoClient mongoClient = MongoClients.create(mongodbUri)) {
    RiskVelocityStore velocityStore = new MongoVelocityStore(mongoClient, "iam_risk");
    RiskVelocityEvent event = new RiskVelocityEvent(
            tenantKey, subjectKey, "oauth-exchange", opaqueEventId, opaqueClientKey, eventTimeMillis);

    RiskVelocityResult result = velocityStore.recordEvent(
            event, Duration.ofMinutes(5).toMillis(), Duration.ofHours(24).toMillis());
    long distinctClients = velocityStore.countWindow(
            tenantKey, subjectKey, "oauth-exchange", clock.millis(), Duration.ofMinutes(5).toMillis());
}
```

In Spring Boot, inject the application's managed `MongoClient` and wire the store as an application bean:

```java
@Configuration
class VelocityStoreConfiguration {
    @Bean
    RiskVelocityStore riskVelocityStore(MongoClient mongoClient) {
        return new MongoVelocityStore(mongoClient, "iam_risk");
    }
}
```

Resolve tenant and subject from verified authentication context. Use opaque or keyed-pseudonymous identifiers and unique event IDs; never place tokens, credentials, or raw personal data in event fields. The adapter deduplicates per tenant and counts distinct members in the requested sliding window. It does not collect identity events, map metrics to core `RiskSignals`, or enforce authorization; wire it into an application-owned `RiskSignalsProvider` and deterministic policy.

Schedule `purgeExpired(nowEpochMillis)` to remove expired event and member documents. The MongoDB integration test starts a MongoDB Testcontainer and covers deduplication, tenant scoping, sliding-window counting, and expiry. It runs with the complete SDK test suite and skips when Docker is unavailable.

For multi-document consistency, the adapter uses an idempotent event marker plus an upserted member document; a retry after a partial failure is safe and repairs the member feature. Keep MongoDB authentication and network access restricted, and enable TLS and backups in shared environments.