# Elasticsearch velocity store

`iam-risk-elasticsearch` provides an Elasticsearch-specific entry point to the SDK's shared Elasticsearch-compatible REST store. It is in the upcoming `0.3.2-SNAPSHOT` SDK; use version `0.3.2` from Maven Central only after that release has been published. The adapter creates its event and member indices at startup, so the configured account needs permission to create indices and read/write/delete documents.

## Dependency

Gradle:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-elasticsearch:0.3.2")
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.neephi</groupId>
  <artifactId>iam-risk-elasticsearch</artifactId>
  <version>0.3.2</version>
</dependency>
```

## Configure and use

Use a secure endpoint and retrieve credentials from a secret manager or protected runtime configuration. Basic authentication is optional in the constructor for local development; production endpoints should use HTTPS and authenticated least-privilege accounts.

```java
RiskVelocityStore velocityStore = new ElasticsearchVelocityStore(
        URI.create(elasticsearchUrl), "iam-risk-velocity", elasticsearchUsername, elasticsearchPassword);

RiskVelocityEvent event = new RiskVelocityEvent(
        tenantKey, subjectKey, "privileged-action", opaqueEventId, opaqueActionKey, eventTimeMillis);
RiskVelocityResult result = velocityStore.recordEvent(
        event, Duration.ofMinutes(5).toMillis(), Duration.ofDays(1).toMillis());
long distinctActions = velocityStore.countWindow(
        tenantKey, subjectKey, "privileged-action", clock.millis(), Duration.ofMinutes(5).toMillis());
```

For Spring Boot, wire the client explicitly and source URL/credentials from protected configuration:

```java
@Configuration
class VelocityStoreConfiguration {
    @Bean
    RiskVelocityStore riskVelocityStore(
            @Value("${iam.risk.elasticsearch.url}") URI endpoint,
            @Value("${iam.risk.elasticsearch.username}") String username,
            @Value("${iam.risk.elasticsearch.password}") String password) {
        return new ElasticsearchVelocityStore(endpoint, "iam-risk-velocity", username, password);
    }
}
```

Tenant and subject values must come from verified context. Supply opaque or keyed-pseudonymous identifiers; do not store credentials, access tokens, or raw personal data. The adapter deduplicates event IDs and keeps a separate member document so window counts are distinct-member counts. It is a feature store only: the consuming application maps the count into `RiskSignals` and applies deterministic authorization policy.

The adapter exposes `purgeExpired(nowEpochMillis)` for scheduled index cleanup. The Elasticsearch Testcontainers test uses a single-node Elasticsearch 8.15.0 service to exercise event idempotency, tenant separation, window counts, and cleanup. It is part of the complete SDK suite and skips if Docker is unavailable. Use index lifecycle and retention controls suitable for the event volume; avoid broad cluster privileges in production.