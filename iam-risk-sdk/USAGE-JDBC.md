# JDBC velocity store: MySQL, PostgreSQL, and SQLite

`iam-risk-jdbc` implements the core `RiskVelocityStore` port using standard JDBC. The source is in the upcoming `0.3.2-SNAPSHOT` SDK; use the `0.3.2` Maven Central coordinate only after that release is published. Add the driver for the database you actually use; drivers are intentionally not bundled by the adapter.

## Dependencies

Gradle:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-jdbc:0.3.2")
    runtimeOnly("org.postgresql:postgresql") // PostgreSQL
    // runtimeOnly("com.mysql:mysql-connector-j") // MySQL
    // runtimeOnly("org.xerial:sqlite-jdbc") // SQLite
}
```

Maven:

```xml
<dependency>
  <groupId>io.github.neephi</groupId>
  <artifactId>iam-risk-jdbc</artifactId>
  <version>0.3.2</version>
</dependency>
```

The driver must also be declared as a dependency in the consuming build. Java 25 is required by the SDK.

## Configure and record a trusted event

`JdbcVelocityStore` accepts any configured `javax.sql.DataSource`. It creates two tables with `CREATE TABLE IF NOT EXISTS` when constructed; give its database user only the required table create/read/write/delete privileges. Configure database URLs and credentials outside source control.

```java
DataSource dataSource = configuredDataSource;
RiskVelocityStore velocityStore = new JdbcVelocityStore(dataSource);

RiskVelocityEvent event = new RiskVelocityEvent(
        tenantKey, subjectKey, "failed-login", opaqueEventId, opaqueSourceKey, eventTimeMillis);
RiskVelocityResult recorded = velocityStore.recordEvent(event, Duration.ofMinutes(5).toMillis(),
        Duration.ofHours(1).toMillis());
long distinctSources = velocityStore.countWindow(
        tenantKey, subjectKey, "failed-login", clock.millis(), Duration.ofMinutes(5).toMillis());
```

In Spring Boot, use the application's configured `DataSource` and explicitly register the adapter; no storage backend is selected automatically:

```java
@Configuration
class VelocityStoreConfiguration {
    @Bean
    RiskVelocityStore riskVelocityStore(DataSource dataSource) {
        return new JdbcVelocityStore(dataSource);
    }
}
```

Resolve tenant and subject from verified application context, not an untrusted message field. Supply pseudonymized/opaque keys and a unique event ID; do not persist passwords, access tokens, raw credentials, or raw personal identifiers. The store deduplicates event IDs within a tenant and returns a distinct-member count for the inclusive sliding window. Map the resulting features to core `RiskSignals` in the application’s `RiskSignalsProvider`; the adapter does not infer feature mappings or make authorization decisions.

Expired rows are filtered from counts. Run `purgeExpired(nowEpochMillis)` from a controlled maintenance task to remove expired rows across tenants; do not run global cleanup synchronously on every request. Use a migration tool and a separately managed schema in production if automatic table creation is not appropriate.

## Backend notes and tests

- **PostgreSQL and MySQL** are intended for shared, multi-instance services. The SDK integration suite starts PostgreSQL and MySQL Testcontainers and exercises deduplication, tenant isolation, distinct-member counts, and expiration.
- **SQLite** is useful for local development and single-process applications, not as a shared distributed feature store. Its integration test uses a shared in-memory SQLite database and runs without Docker.
- The complete SDK test suite includes these tests. The PostgreSQL/MySQL cases run when Docker is available and are automatically skipped otherwise; SQLite remains an in-process test.

Use a migration strategy and database backup/retention policy appropriate for your deployment. Do not treat a successful database connection or an empty result as evidence that a request is safe when telemetry is missing.