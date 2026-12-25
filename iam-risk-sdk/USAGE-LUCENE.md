# Embedded Apache Lucene velocity store

`iam-risk-lucene` provides a local, embedded implementation of `RiskVelocityStore`. It is in the upcoming `0.3.2-SNAPSHOT` SDK; use `0.3.2` from Maven Central only after that release is published. Lucene is a library, not a network database: one application process must own the index writer and index directory.

## Dependency

Gradle:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-lucene:0.3.2")
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.neephi</groupId>
  <artifactId>iam-risk-lucene</artifactId>
  <version>0.3.2</version>
</dependency>
```

## Configure and use

Choose a private, persistent path writable by the application process. Close the store during graceful application shutdown:

```java
try (LuceneVelocityStore velocityStore = new LuceneVelocityStore(Path.of("./data/iam-risk-index"))) {
    RiskVelocityEvent event = new RiskVelocityEvent(
            tenantKey, subjectKey, "new-asn", opaqueEventId, opaqueAsnKey, eventTimeMillis);
    RiskVelocityResult result = velocityStore.recordEvent(
            event, Duration.ofHours(1).toMillis(), Duration.ofDays(1).toMillis());
    long distinctAsns = velocityStore.countWindow(
            tenantKey, subjectKey, "new-asn", clock.millis(), Duration.ofHours(1).toMillis());
}
```

Spring Boot can own the store bean and close its index writer during shutdown:

```java
@Configuration
class VelocityStoreConfiguration {
    @Bean(destroyMethod = "close")
    LuceneVelocityStore luceneVelocityStore(
            @Value("${iam.risk.lucene.index-directory}") Path indexDirectory) {
        return new LuceneVelocityStore(indexDirectory);
    }
}
```

The implementation hashes keys for its Lucene terms, deduplicates events, and counts one document per distinct tenant/subject/metric/member. Still pass opaque or keyed-pseudonymous identifiers; a plain hash is not a substitute for a keyed privacy control. Map retrieved features to core `RiskSignals` in the application, and retain deterministic policy as the authorization decision maker.

This embedded adapter is intended for local, test, or single-instance workloads. Do not point multiple application replicas at one Lucene directory or use it as a distributed shared store. Back up or rebuild the index according to your requirements, and call `purgeExpired(nowEpochMillis)` during maintenance if old index documents should be physically removed. Its integration test uses a temporary filesystem index and runs in-process, so it does not need Testcontainers or Docker.