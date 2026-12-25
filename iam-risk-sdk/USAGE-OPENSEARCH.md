# OpenSearch velocity store

`iam-risk-opensearch` provides an OpenSearch-specific entry point to the SDK's shared Elasticsearch-compatible REST store. It is in the upcoming `0.3.2-SNAPSHOT` SDK; use version `0.3.2` from Maven Central only after that release has been published. The adapter creates its event and member indices at startup, so the configured account needs permission to create indices and read/write/delete documents.

## Dependency

Gradle:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-opensearch:0.3.2")
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.neephi</groupId>
  <artifactId>iam-risk-opensearch</artifactId>
  <version>0.3.2</version>
</dependency>
```

## Configure and use

Use the OpenSearch service endpoint and secret-managed credentials. The no-credential constructor is suitable only for a trusted local development service with security disabled.

```java
RiskVelocityStore velocityStore = new OpenSearchVelocityStore(
        URI.create(openSearchUrl), "iam-risk-velocity", openSearchUsername, openSearchPassword);

RiskVelocityEvent event = new RiskVelocityEvent(
        tenantKey, subjectKey, "mfa-denial", opaqueEventId, opaqueDeviceKey, eventTimeMillis);
RiskVelocityResult result = velocityStore.recordEvent(
        event, Duration.ofMinutes(15).toMillis(), Duration.ofDays(1).toMillis());
long distinctDevices = velocityStore.countWindow(
        tenantKey, subjectKey, "mfa-denial", clock.millis(), Duration.ofMinutes(15).toMillis());
```

For Spring Boot, wire the provider-specific store as an explicit bean and load credentials from protected configuration:

```java
@Configuration
class VelocityStoreConfiguration {
    @Bean
    RiskVelocityStore riskVelocityStore(
            @Value("${iam.risk.opensearch.url}") URI endpoint,
            @Value("${iam.risk.opensearch.username}") String username,
            @Value("${iam.risk.opensearch.password}") String password) {
        return new OpenSearchVelocityStore(endpoint, "iam-risk-velocity", username, password);
    }
}
```

Only trusted event collectors should create events. Use opaque or keyed-pseudonymous identifiers, never tokens or credentials. The store deduplicates event IDs and counts distinct members; your application maps the feature into core risk signals and makes the deterministic access decision. AI remains outside this authorization gate.

Call `purgeExpired(nowEpochMillis)` from a scheduled maintenance workflow. The OpenSearch integration test starts a single-node OpenSearch 2.17.1 Testcontainer and exercises the same idempotency, tenant, window, and expiry cases as Elasticsearch. It runs in the full SDK test suite and skips when Docker is unavailable. Use HTTPS, least-privilege index permissions, secret-managed credentials, and a retention plan in shared deployments.