# Redis velocity-store usage

`iam-risk-redis:0.3.2` is an optional Spring Data Redis adapter for HMAC-pseudonymized, tenant-scoped velocity keys. It supplies event idempotency and Lua-backed sliding-window operations; it does not collect events or map them into risk signals automatically.

## Dependencies and secret configuration

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-redis:0.3.2")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
}
```

Configure a Redis connection using Spring Boot's normal `spring.data.redis` properties and provide a unique HMAC secret with at least 32 UTF-8 bytes through protected configuration:

```yaml
spring:
  data:
    redis:
      url: ${REDIS_URL:redis://localhost:6379}

iam:
  risk:
    redis:
      hmac-secret: ${IAM_RISK_REDIS_HMAC_SECRET}
```

Do not commit the secret. The auto-configuration loads the Lua resources and exposes `RedisVelocityStore` only when Redis classes and `iam.risk.redis.hmac-secret` are present.

## Record and query a window

```java
long now = clock.millis();
long fiveMinutes = 5 * 60_000L;
long ttlSeconds = 15 * 60L;

RedisVelocityStore.VelocityResult result = velocityStore.recordEvent(
        tenantId,
        pseudonymizedSourceKey,
        "failed-login-attempts",
        eventId,
        now,
        fiveMinutes,
        ttlSeconds);

long failures = velocityStore.countWindow(
        tenantId,
        pseudonymizedSourceKey,
        "failed-login-attempts",
        now,
        fiveMinutes);
```

`eventId` is the idempotency key; a retry returns `duplicate=true` and does not add another member. The member used for a window's sorted set determines what its cardinality represents. To count distinct accounts separately, use a distinct event ID per metric and a tenant-pseudonymized account identifier as the member:

```java
velocityStore.recordEvent(
        tenantId,
        pseudonymizedSourceKey,
        "failed-login-distinct-accounts",
        eventId + ":accounts",
        pseudonymizedAccountId,
        now,
        fiveMinutes,
        ttlSeconds);
```

Use stable metric names and consistent tenant/subject conventions for writes and reads. The adapter HMACs tenant, subject, metric, event ID, and member before using them in Redis; keep the secret stable when reading existing keys, and plan a deliberate migration when rotating it.

## Map features into the core

Implement the consuming application's `RiskSignalsProvider` or feature-store adapter to read the relevant windows and construct `RiskSignals`. The Redis library does not decide which event names represent a core signal. The current context provider contains tenant and subject only; it does not resolve a request's source key, so source-scoped credential-stuffing checks require an application-specific source-aware boundary.

Redis Lua operations have Testcontainers-backed integration tests in the SDK suite. Run the [complete SDK tests](USAGE.md#common-integration-rules) with Docker enabled to exercise a real Redis container.