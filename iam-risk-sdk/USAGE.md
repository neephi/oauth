# IAM Risk SDK Usage Guide

This is the entry point to the SDK's component-specific integration guides. Each guide focuses on one artifact and includes its dependency, setup, usage, and integration boundaries. Examples use Maven Central and the `io.github.neephi.iamrisk.*` Java packages.

The SDK requires Java 25. Core, Spring Boot starter, Redis, and AI artifacts are published at version `0.3.1`. Transport adapters and the new JDBC, MongoDB, Elasticsearch, OpenSearch, and Lucene stores are currently `0.3.2-SNAPSHOT` source; use their `0.3.2` coordinates only after that release is published in Maven Central.

## Choose a component guide

| Component | Guide | Use it for |
| --- | --- | --- |
| `iam-risk-core` | [Core Java](USAGE-CORE.md) | Signal models, deterministic findings, remediation plans, and explicitly invoked handlers. |
| `iam-risk-spring-boot-starter` | [Spring Boot and Spring Security](USAGE-SPRING.md) | Risk-aware routes, route-level step-up, `@RequireStepUp`, and the evidence evaluator. |
| `iam-risk-redis` | [Redis velocity store](USAGE-REDIS.md) | Tenant-scoped event counters, idempotency, and sliding-window features. |
| `iam-risk-search` | [Shared search adapter](USAGE-SEARCH.md) | Internal Elasticsearch-compatible REST implementation; use the Elasticsearch or OpenSearch artifact directly. |
| `iam-risk-ai` | [AI advisory](USAGE-AI.md) | Bounded advisory text from an OpenAI-compatible provider. |
| `iam-risk-spring-webflux` | [WebFlux and reactive WebSocket](USAGE-WEBFLUX.md) | Reactive routes, `Mono`/`Flux` methods, and inbound WebSocket messages. |
| `iam-risk-spring-integration` | [TCP and Spring Integration](USAGE-TCP.md) | Protected Spring Integration channels and TCP gateway operations. |
| `iam-risk-grpc` | [gRPC](USAGE-GRPC.md) | Step-up checks on selected gRPC server methods. |
| `iam-risk-kafka` | [Kafka](USAGE-KAFKA.md) | Step-up checks before selected records reach Kafka listeners. |
| `iam-risk-rabbitmq` | [RabbitMQ](USAGE-RABBITMQ.md) | Step-up checks before selected deliveries reach Rabbit listeners. |
| `iam-risk-jdbc` | [JDBC: MySQL, PostgreSQL, and SQLite](USAGE-JDBC.md) | JDBC velocity persistence for relational databases; add the selected vendor driver. |
| `iam-risk-mongodb` | [MongoDB](USAGE-MONGODB.md) | MongoDB document storage for deduplicated velocity events and member features. |
| `iam-risk-elasticsearch` | [Elasticsearch](USAGE-ELASTICSEARCH.md) | Elasticsearch-compatible event and member indices for velocity features. |
| `iam-risk-opensearch` | [OpenSearch](USAGE-OPENSEARCH.md) | OpenSearch-compatible event and member indices for velocity features. |
| `iam-risk-lucene` | [Apache Lucene](USAGE-LUCENE.md) | Embedded, single-process index for local or single-instance workloads. |

## Common integration rules

- Add only the modules your application uses. Core, Spring Boot starter, Redis, and AI are published at `0.3.1`; transport and storage adapters are `0.3.2-SNAPSHOT` source until `0.3.2` is published.
- The application must authenticate the caller, resolve tenant and subject from trusted context, and supply reliable risk signals or authentication evidence.
- Do not treat caller-controlled HTTP headers, TCP payloads, gRPC metadata, broker headers, or AI output as proof of identity or MFA.
- Deterministic application policy makes allow/deny decisions. AI is advisory and cannot authorize requests or mutate IAM configuration.
- For a full test run use `.\gradlew.bat -p .\iam-risk-sdk test` in PowerShell, or `./gradlew -p iam-risk-sdk test` on macOS/Linux. JDBC, MongoDB, Elasticsearch, and OpenSearch integration tests require Docker and skip when it is unavailable; SQLite and Lucene tests run in-process.

The component-specific guides above are the canonical usage documentation. The former combined guide is kept collapsed below so existing section links remain available.

## Combine modules in one application

SDK modules are composable libraries, not an automatically connected pipeline. Your application authenticates callers, resolves trusted tenant/subject context, collects events, maps stored features into `RiskSignals`, and chooses where to enforce step-up. Redis is an optional feature store; AI is always advisory and must not control an authorization decision.

| Integration scenario | Modules to combine | Composition and availability |
| --- | --- | --- |
| Spring MVC/API with velocity-based risk | `iam-risk-core` + `iam-risk-spring-boot-starter` + optional `iam-risk-redis` and `iam-risk-ai` | Use the Spring starter on selected routes or `@RequireStepUp` methods. The application maps trusted Redis features into core signals; call AI separately for operator-facing explanations. All listed artifacts are published at `0.3.1`. |
| TCP command with Redis signals and AI advice | `iam-risk-core` + `iam-risk-spring-boot-starter` + `iam-risk-spring-integration` + optional `iam-risk-redis` and `iam-risk-ai` | Authenticate the connection, resolve verified identity, load/map features, and run deterministic policy before the protected operation. The Spring Integration adapter and transport-neutral `StepUpGuard` are `0.3.2-SNAPSHOT` source until that release is published. |
| Reactive HTTP or WebSocket messages | `iam-risk-core` + `iam-risk-spring-webflux` + optional `iam-risk-redis` and `iam-risk-ai` | Resolve authentication from trusted reactive context, evaluate application-provided signals, and apply reactive route/method/message checks. `iam-risk-spring-webflux` is `0.3.2-SNAPSHOT` source until published. |
| gRPC service methods | `iam-risk-core` + `iam-risk-spring-boot-starter` + `iam-risk-grpc` + optional `iam-risk-redis` and `iam-risk-ai` | Establish verified authentication before the gRPC step-up interceptor. Return the adapter's status/trailers to the client; the client completes stronger authentication and retries. `iam-risk-grpc` is `0.3.2-SNAPSHOT` source until published. |
| Kafka or RabbitMQ consumers | `iam-risk-core` + `iam-risk-spring-boot-starter` + `iam-risk-kafka` or `iam-risk-rabbitmq` + optional `iam-risk-redis` and `iam-risk-ai` | Resolve identity and assurance from a trusted source, not broker headers. If a human must step up, require it before publishing the command or reject/quarantine it for a deliberate workflow; a background listener cannot redirect a user. These broker adapters are `0.3.2-SNAPSHOT` source until published. |
| Relational velocity store | `iam-risk-core` + `iam-risk-jdbc` + optional transport/security adapter and `iam-risk-ai` | Use MySQL or PostgreSQL for shared instances, or SQLite for a single-process install. The application maps window counts into signals; JDBC and drivers are not auto-selected. Store adapter is `0.3.2-SNAPSHOT` source until published. |
| Document/search velocity store | `iam-risk-core` + one of `iam-risk-mongodb`, `iam-risk-elasticsearch`, or `iam-risk-opensearch` + optional `iam-risk-ai` | Select one backend, resolve tenant/subject from verified context, and map queried features before deterministic evaluation. These adapters are `0.3.2-SNAPSHOT` source until published. |
| Embedded search feature store | `iam-risk-core` + `iam-risk-lucene` + optional `iam-risk-ai` | Use only for local or single-instance workloads; Lucene is not a shared distributed database. The Lucene adapter is `0.3.2-SNAPSHOT` source until published. |

### Example: TCP + Redis + deterministic core + AI

For a TCP-protected operation, the application can compose the modules in this order:

1. Authenticate the TCP connection and obtain a verified Spring `Authentication`; associate it with the connection/session in an application-owned resolver. Never accept identity or MFA claims from an unverified payload or message header.
2. Record trusted events in `RedisVelocityStore` and read the appropriate windows. The Redis adapter provides storage operations but does not infer which metrics correspond to core signals.
3. Map those features into `RiskSignals` and evaluate them with `IamRiskDecisionAgent`.
4. If deterministic policy requires step-up, call `StepUpGuard` before invoking the sensitive method. Translate missing/insufficient evidence into the response or error behavior defined by your TCP protocol.
5. Optionally send minimized signals and the already-computed decision to `RiskAdvisor` from a separate reporting/operations path. Never wait for AI to decide whether the TCP operation is allowed.

The enforcement portion is application orchestration; `featureStore` and `paymentService` below are application-owned components. This snippet only applies the core's step-up flag; it does not implement source throttling, client throttling, or human approval for other findings. Those controls must be configured by the application. The TCP guard APIs shown here are in `0.3.2-SNAPSHOT` source, not in the published `0.3.1` artifacts:

```java
RiskSignals signals = featureStore.load(trustedContext);
RiskDecision decision = decisionAgent.evaluate(signals);

if (decision.stepUpRequired()) {
    stepUpGuard.requireSatisfied(
            verifiedAuthentication,
            "tcp-command",
            Map.of("operation", "confirm-transfer"));
}

return paymentService.confirmTransfer(command);
```

An optional advisory may use the same signals and decision without becoming part of the gate:

```java
RiskAdvisory advisory = riskAdvisor.advise(signals, decision);
```

For Redis conventions, see [Redis usage](USAGE-REDIS.md); for relational, document, search, and embedded stores, see the [JDBC](USAGE-JDBC.md), [MongoDB](USAGE-MONGODB.md), [Elasticsearch](USAGE-ELASTICSEARCH.md), [OpenSearch](USAGE-OPENSEARCH.md), and [Lucene](USAGE-LUCENE.md) guides. The [TCP guide](USAGE-TCP.md) covers transport guards, and the [AI guide](USAGE-AI.md) covers advisory-only integration. For HTTP, reactive, gRPC, Kafka, and RabbitMQ, use their component guides in the table above.

## Composition examples: transport + store + AI

The adapters can be combined, but the consuming application owns the orchestration between them. The transport establishes trusted authentication and tenant scope; the selected `RiskVelocityStore` records or reads opaque identifiers; the core maps features to deterministic findings; an optional AI request explains those findings after the policy result is known.

| Composition | Example flow | Enforcement boundary |
| --- | --- | --- |
| Kafka + Redis + AI | A trusted event consumer records velocity in Redis, maps the window counts into core signals, then sends a minimized decision summary to an asynchronous AI advisory/reporting path. | The deterministic consumer/application policy decides whether to process, retry, or quarantine. AI output never gates the record. |
| Kafka + MongoDB + AI | Persist event history/idempotency metadata in MongoDB, compute the features needed for the risk decision, and optionally create an AI explanation for an operator. | Do not treat Kafka headers or model responses as identity or assurance evidence. A background consumer cannot redirect a human for MFA. |
| RabbitMQ + PostgreSQL + AI | An authenticated producer publishes a command; the listener reads persisted velocity data and applies the deterministic policy; a separate workflow may generate bounded advice. | Missing assurance should lead to an explicit reject/defer/dead-letter policy, not an endless redelivery loop. |
| TCP + Redis + AI | Resolve the authenticated TCP connection, record/read Redis features, evaluate the core, and call `StepUpGuard` before the sensitive command. | Enforce synchronously using trusted evidence; call AI only after or asynchronously beside the decision. |
| gRPC/WebFlux + OpenSearch or Elasticsearch + AI | The transport adapter resolves authentication, the selected search store supplies window features, and core rules determine whether the RPC/request proceeds. | The transport maps the deterministic result to its own challenge/error protocol; AI can only explain it. |
| Local/single-process + SQLite or Lucene | A local service stores synthetic or local-only features and uses the same core interface. | SQLite and Lucene are embedded examples, not multi-instance shared stores. |

For a representative application orchestration, the mapping and enforcement functions below are application-owned extension points. Do not pass raw credentials or personal data to the advisor, and do not call the advisor from an access-control decision:

```java
RiskVelocityResult recorded = velocityStore.recordEvent(trustedPseudonymousEvent, windowMillis, retentionMillis);
RiskSignals signals = featureMapper.toRiskSignals(verifiedContext, recorded);
RiskDecision decision = decisionAgent.evaluate(signals);

authorizationPolicy.enforce(verifiedAuthentication, decision);

// Optional operator-facing path; it cannot change the decision above.
adviceExecutor.execute(() -> riskAdvisor.advise(signals, decision));
```

For Kafka, RabbitMQ, TCP, gRPC, WebFlux/WebSocket, and database-specific wiring, follow the linked component guide rather than trusting identity claims in transport metadata. Only use fresh, verified authentication evidence for step-up; the published challenge handlers are HTTP-specific, while non-HTTP transports must translate a denied check into their own protocol response.

<details>
<summary>Legacy combined usage examples</summary>

## Plain Java consumer

The Java-only core has no Spring, Redis, or AI runtime requirement. Add this dependency to a Gradle consumer:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-core:0.3.1")
}
```

For a Maven consumer, use Maven Central (the default Maven repository) and add the coordinates to `pom.xml`:

```xml
<dependency>
    <groupId>io.github.neephi</groupId>
    <artifactId>iam-risk-core</artifactId>
    <version>0.3.1</version>
</dependency>
```

Evaluate trusted, already-collected features and inspect the resulting findings and deterministic remediation plan:

```java
import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskDecision;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner;
import io.github.neephi.iamrisk.core.RiskSignals;
import java.util.List;

public class IamRiskExample {

    public static void main(String[] args) {
        RiskSignals signals = new RiskSignals(
                12, 6, false, false, false,
                0, false, 0, 0, 0, 0);

        IamRiskDecisionAgent agent = new IamRiskDecisionAgent();
        RiskDecision decision = agent.evaluate(signals);
        List<RiskRemediationPlanner.Remediation> plan =
                RiskRemediationPlanner.defaults().plan(decision);

        System.out.println("Score: " + decision.score());
        System.out.println("Step-up required: " + decision.stepUpRequired());
        decision.findings().forEach(System.out::println);
        plan.forEach(System.out::println);
    }
}
```

The sample signals meet the core's credential-stuffing rule (at least 10 failed logins from one source and at least 5 distinct accounts in five minutes). The plan is a deterministic description of controls; your application must implement and enforce those controls. The core is not an attack detector by itself: it evaluates features supplied by the consuming application.

## Threat signals and expected behavior

`IamRiskDecisionAgent` evaluates features supplied by the application; it is not an event collector or a trained model. These are the current deterministic rules:

| Threat | Signal condition | Finding and recommendation |
| --- | --- | --- |
| Credential stuffing | At least 10 failed logins and 5 distinct accounts from one source within 5 minutes. | Score `0.92`; recommend source-scoped rate limiting without locking victim accounts. |
| Session hijacking | Impossible-travel signal, or both a new ASN and a new device. | Score `0.96` for impossible travel or `0.78` for new network plus device; recommend step-up and session review. |
| OAuth/NHI runaway | At least 50 token exchanges in 5 minutes, or unusual scopes. | Score `0.78` for a burst, `0.86` for unusual scopes, or `0.97` for both; recommend workload throttling and owner alerting. |
| Privilege escalation | At least 3 privileged actions in 5 minutes, or any sensitive grant. | Score `0.95`; recommend holding the change for human approval. |
| MFA fatigue | At least 5 push attempts and 3 denials in 15 minutes. | Score `0.95`; recommend stopping pushes and requiring an alternate factor. |

The overall decision sets `stepUpRequired` when its highest finding score is at least `0.75` by default. `RiskRemediationPlanner` returns a deterministic description of actions. SDK `0.3.1` also provides an opt-in executor for application-owned handlers; it does not execute handlers automatically from authorization or AI output. The consuming application remains responsible for each control and any identity-provider operation.

When `RiskAwareAuthorizationManager` is attached to a route, it allows a low-risk request; for a high-risk request it allows only an authenticated principal already carrying the configured MFA authority (`AMR_MFA` by default), otherwise it denies the request. This generic manager does not distinguish the five threat-specific actions and does not create an interactive MFA challenge. Use explicit route/method step-up for a challenge, and add application-owned policy for source throttling, workloads, and approvals. Do not treat AI advice as enforcement.

## Opt-in remediation handlers

Use the executor from a trusted application workflow when you explicitly want to run application-level controls described by a deterministic plan. It is not part of the Spring Security filter chain and is never invoked by AI output. Register one handler per action; use `eventId` for idempotency, return `APPROVAL_REQUIRED` when a human decision is needed, and keep identity-provider administration outside these application handlers.

This plain Java handler applies a source-scoped protected-API throttle without locking the targeted account. `ProtectedApiThrottle` is an application-owned component:

```java
import io.github.neephi.iamrisk.core.RiskRemediationHandler;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Action;

final class SourceThrottleHandler implements RiskRemediationHandler {

    private final ProtectedApiThrottle throttle;

    SourceThrottleHandler(ProtectedApiThrottle throttle) {
        this.throttle = throttle;
    }

    @Override
    public Action action() {
        return Action.BLOCK_SOURCE_ON_PROTECTED_APIS_WITHOUT_ACCOUNT_LOCKOUT;
    }

    @Override
    public Outcome handle(Command command) {
        String sourceKey = command.context().sourceKey();
        if (sourceKey == null) {
            return new Outcome(Result.NOT_APPLICABLE, "source-key-missing");
        }
        throttle.limit(
                command.context().riskContext().tenantId(),
                sourceKey,
                command.context().eventId());
        return new Outcome(Result.APPLIED, "source-limited");
    }
}
```

After collecting trusted identifiers and evaluating the features, explicitly invoke the executor:

```java
import io.github.neephi.iamrisk.core.RiskContext;
import io.github.neephi.iamrisk.core.RiskRemediationContext;
import io.github.neephi.iamrisk.core.RiskRemediationExecutor;
import java.util.List;

var executor = new RiskRemediationExecutor(List.of(new SourceThrottleHandler(throttle)));
var context = new RiskRemediationContext(
        eventId,
        new RiskContext(tenantId, subjectId),
        pseudonymizedSourceKey,
        workloadId,
        resourceId);
List<RiskRemediationExecutor.Execution> outcomes = executor.execute(context, decision);
```

The executor returns one result per planned action: `APPLIED`, `APPROVAL_REQUIRED`, `NOT_APPLICABLE`, `NOT_CONFIGURED`, or `FAILED`. A handler exception becomes a generic `FAILED` result and does not expose its exception details. The executor does not change the risk decision or the authorization result; applications must decide where and when to call it, provide idempotent controls, and audit results. Do not automatically execute sensitive changes that require owner approval.

With Spring Boot, register each application handler as a bean. The starter auto-configures `RiskRemediationPlanner` and `RiskRemediationExecutor` and collects the handler beans; call the executor explicitly from a trusted workflow, not from `RiskAwareAuthorizationManager` or the filter chain:

```java
@Configuration
public class RemediationConfiguration {

    @Bean
    RiskRemediationHandler sourceThrottleHandler(ProtectedApiThrottle throttle) {
        return new SourceThrottleHandler(throttle);
    }
}
```

Inject the executor into an application-owned workflow and pass it a context built from trusted values:

```java
@Service
public class RiskResponseWorkflow {

    private final IamRiskDecisionAgent decisionAgent;
    private final RiskRemediationExecutor executor;

    public RiskResponseWorkflow(IamRiskDecisionAgent decisionAgent, RiskRemediationExecutor executor) {
        this.decisionAgent = decisionAgent;
        this.executor = executor;
    }

    public List<RiskRemediationExecutor.Execution> evaluateAndHandle(
            RiskSignals trustedSignals, RiskRemediationContext trustedContext) {
        var decision = decisionAgent.evaluate(trustedSignals);
        return executor.execute(trustedContext, decision);
    }
}
```

Do not invoke this workflow directly from an untrusted request parameter or treat an `APPLIED` result as proof that an identity-provider action occurred. Handlers should report only the application-level control they own; identity-provider integrations and approval workflows require their own explicit, audited implementation.

## Spring Boot and Spring Security consumer

Add the starter and configure the consumer's identity provider. The dependency example assumes the consumer uses Spring Boot dependency management (for example, the Spring Boot Gradle plugin or its BOM) to manage starter versions; use a Spring Boot version compatible with the SDK's Spring dependencies. The example uses validated JWT resource-server authentication and a trusted `tenant_id` claim; adapt the claim name to the verified token schema used by your issuer.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.1")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    // Add these optional modules only when using the corresponding adapter.
    implementation("io.github.neephi:iam-risk-redis:0.3.1")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("io.github.neephi:iam-risk-ai:0.3.1")
}
```

Configure the issuer and the required risk threshold/MFA authority:

```yaml
iam:
  risk:
    step-up-threshold: 0.75
    mfa-authority: AMR_MFA
    step-up-acr: gold
    step-up-max-age: 5m
    redis:
      hmac-secret: ${IAM_RISK_REDIS_HMAC_SECRET}
    ai:
      endpoint: ${IAM_RISK_AI_ENDPOINT}
      model: ${IAM_RISK_AI_MODEL}
      api-key: ${IAM_RISK_AI_API_KEY:}
      timeout: 3s

spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: ${IAM_ISSUER_URI}
  data:
    redis:
      url: ${REDIS_URL:redis://localhost:6379}
```

Implement the application-owned feature-store boundary with trusted telemetry or feature data. Do not populate signals from untrusted request fields:

```java
package example.security;

import io.github.neephi.iamrisk.core.RiskContext;
import io.github.neephi.iamrisk.core.RiskSignals;

public interface RiskFeatureStore {
    RiskSignals load(RiskContext context);
}
```

Provide the two required SDK extension beans and explicitly attach the manager to sensitive routes:

```java
package example.security;

import io.github.neephi.iamrisk.core.RiskContext;
import io.github.neephi.iamrisk.core.RiskSignalsProvider;
import io.github.neephi.iamrisk.spring.RiskAwareAuthorizationManager;
import io.github.neephi.iamrisk.spring.RiskContextResolver;
import io.github.neephi.iamrisk.spring.StepUpAccessDeniedHandler;
import io.github.neephi.iamrisk.spring.StepUpAuthorizationManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class RiskSecurityConfiguration {

    @Bean
    RiskContextResolver riskContextResolver() {
        return (authentication, request) -> {
            Object principal = authentication.getPrincipal();
            if (!(principal instanceof Jwt jwt)) {
                throw new IllegalStateException("Expected an authenticated JWT principal");
            }
            String tenantId = jwt.getClaimAsString("tenant_id");
            return new RiskContext(tenantId, jwt.getSubject());
        };
    }

    @Bean
    RiskSignalsProvider riskSignalsProvider(RiskFeatureStore featureStore) {
        return featureStore::load;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RiskAwareAuthorizationManager riskAuthorizationManager,
            StepUpAuthorizationManager stepUpAuthorizationManager,
            StepUpAccessDeniedHandler stepUpAccessDeniedHandler) throws Exception {
        return http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/payments/confirm/**").access(AuthorizationManagers.allOf(
                                AuthorityAuthorizationManager.hasAuthority("SCOPE_payments:confirm"),
                                stepUpAuthorizationManager))
                        .requestMatchers("/api/sensitive/**").access(AuthorizationManagers.allOf(
                                AuthorityAuthorizationManager.hasAuthority("SCOPE_sensitive"),
                                riskAuthorizationManager))
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .accessDeniedHandler(stepUpAccessDeniedHandler))
                .oauth2ResourceServer(resourceServer ->
                        resourceServer.jwt(Customizer.withDefaults()))
                .build();
    }
}
```

`RiskFeatureStore` is an application interface shown here to make the integration boundary explicit; implement it using your trusted event or feature store and make that implementation a Spring bean. The auto-configuration supplies `IamRiskDecisionAgent` and `RiskAwareAuthorizationManager` after it finds both extension beans. The manager only governs routes where you attach it; it does not silently protect every route.

When a decision reaches the configured threshold, the manager allows the request only if the authenticated principal already has the configured MFA authority (`AMR_MFA` by default). Your JWT authentication converter or authentication provider must map verified, sufficiently fresh MFA evidence to that authority. Context resolution and signal-provider runtime errors also deny the request. The manager returns a denial; it does not mark a step-up challenge, so this path normally results in `403` unless your application adds a risk-specific challenge integration.

### Connect Redis velocity features

When `iam-risk-redis` and Spring Data Redis are on the classpath and `iam.risk.redis.hmac-secret` is configured, the Redis adapter auto-configures `RedisVelocityStore` and loads its Lua scripts. Use the same tenant, subject/source key, metric name, time window, and member convention for writes and reads. For example, a trusted telemetry collector can record a unique failed-login event while using a pseudonymized account identifier as the ZSET member:

```java
velocityStore.recordEvent(
        tenantId,
        pseudonymizedSourceKey,
        "failed-login-attempts",
        eventId + ":attempts",
        eventId,
        nowEpochMs,
        5 * 60_000L,
        15 * 60L);
velocityStore.recordEvent(
        tenantId,
        pseudonymizedSourceKey,
        "failed-login-distinct-accounts",
        eventId + ":accounts",
        pseudonymizedAccountId,
        nowEpochMs,
        5 * 60_000L,
        15 * 60L);

long failedAttempts = velocityStore.countWindow(
        tenantId, pseudonymizedSourceKey, "failed-login-attempts", nowEpochMs, 5 * 60_000L);
long distinctAccounts = velocityStore.countWindow(
        tenantId, pseudonymizedSourceKey, "failed-login-distinct-accounts", nowEpochMs, 5 * 60_000L);
```

`eventId` makes retries idempotent; `member` determines what the ZSET cardinality represents. This example derives a distinct idempotency identifier for each metric because the SDK deduplicates event identifiers within a tenant. `RiskSignalsProvider` is the bridge used by the filter-chain manager: its application-owned `RiskFeatureStore.load(RiskContext)` reads the required windows and constructs all `RiskSignals` fields. The SDK intentionally does not infer metric names or event meanings.

Important integration limit: `RiskContext` contains only tenant and subject identifiers, and the current `RiskSignalsProvider` receives only that context. It does not receive the current request's source key. The Redis adapter can store source-scoped counters, but the generic risk manager cannot safely look up the current source for credential-stuffing enforcement without an application-specific source-aware authorization integration. Do not substitute a subject ID for the source ID; add a source-aware integration or leave that gate out until one is implemented.

## Manual step-up

The route-level manager is already attached to `/api/payments/confirm/**` in the combined filter-chain example above. Add the `iam-risk-spring-boot-starter:0.3.1` dependency shown earlier; there is no separate chain bean to add.

Configure the challenge values to match the high-assurance flow supported by your identity provider. These values populate the `WWW-Authenticate` response when an explicitly protected route needs step-up:

```yaml
iam:
  risk:
    mfa-authority: AMR_MFA
    step-up-acr: gold
    step-up-max-age: 5m
```

The starter auto-configures `StepUpAuthorizationManager`, `StepUpAccessDeniedHandler`, and a default `StepUpAuthenticationEvaluator` that checks for the configured MFA authority. For a JWT/OIDC application, replace the default evaluator with one that verifies the issuer's high-assurance claim and freshness. The complete configuration below reads the required ACR and maximum age from `iam.risk.step-up-acr` and `iam.risk.step-up-max-age`; it also allows 30 seconds of clock skew:

```java
import io.github.neephi.iamrisk.spring.IamRiskProperties;
import io.github.neephi.iamrisk.spring.StepUpAuthenticationEvaluator;
import java.time.Instant;
import java.util.Date;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@Configuration
public class StepUpSecurityConfiguration {

    @Bean
    StepUpAuthenticationEvaluator stepUpAuthenticationEvaluator(IamRiskProperties properties) {
        return (authentication, request) -> {
            if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
                return false;
            }

            Jwt jwt = jwtAuthentication.getToken();
            Object claim = jwt.getClaims().get("auth_time");
            Instant authTime = claim instanceof Instant instant ? instant
                    : claim instanceof Number seconds ? Instant.ofEpochSecond(seconds.longValue())
                    : claim instanceof Date date ? date.toInstant()
                    : null;
            if (!properties.getStepUpAcr().equals(jwt.getClaimAsString("acr")) || authTime == null) {
                return false;
            }

            Instant now = Instant.now();
            return !authTime.isBefore(now.minus(properties.getStepUpMaxAge()))
                    && !authTime.isAfter(now.plusSeconds(30));
        };
    }

}
```

The route matcher is the manual trigger: it applies regardless of risk score. An authenticated request that fails the evaluator is denied and marked for step-up; the handler returns `401` with a challenge such as `Bearer error="insufficient_user_authentication", acr_values="gold", max_age="300"` and `Cache-Control: no-store`. The client must start an OIDC authorization flow requesting that ACR and maximum age, then retry with the newly issued token. Unauthenticated requests are not mislabeled as step-up challenges. If the evaluator fails unexpectedly, access is denied without claiming that authentication can fix the failure.

## Method-level step-up

Use `@RequireStepUp` on a public method of a Spring-managed bean when only one operation needs stronger authentication, rather than applying a step-up manager to every route handled by a controller. For Servlet requests, the auto-configured aspect evaluates the current `Authentication` with the same `StepUpAuthenticationEvaluator` used by `StepUpAuthorizationManager`:

```java
import io.github.neephi.iamrisk.spring.RequireStepUp;
import org.springframework.stereotype.Service;

@Service
public class PaymentService {

    @RequireStepUp
    public PaymentReceipt confirmTransfer(Transfer transfer) {
        return paymentGateway.submit(transfer);
    }
}
```

Make sure the `SecurityFilterChain` configures `StepUpAccessDeniedHandler` as shown above. For Servlet requests, an authenticated call that fails the evaluator is denied before the method body runs; the aspect marks the request and the handler returns the configured `401` ACR/max-age challenge. Unauthenticated calls use the normal authentication entry point. Evaluator failures fail closed without issuing a step-up challenge. In synchronous non-Servlet calls, the starter's `NonServletRequireStepUpAspect` uses `StepUpEvidenceEvaluator` and throws a transport-neutral authentication/denial exception; map that exception to the consuming transport's response. WebFlux `Mono`/`Flux` methods are handled by the separate reactive adapter below. As with other Spring proxy-based features, invoke the method through its Spring bean proxy; private, final, or self-invoked methods are not intercepted. The annotation protects the annotated method, not unrelated routes or other direct calls to the underlying operation.

The starter does not configure Keycloak or another identity provider. Configure its authentication flow and client to honor the requested ACR/max-age, validate claims from a trusted issuer, and ensure the client safely retries after step-up. The `@RequireStepUp` aspect is applied by Spring AOP to calls through the Spring bean proxy; it is not a request filter and cannot protect calls that bypass that proxy.

## Non-Servlet, WebFlux, WebSocket, TCP, gRPC, Kafka, and RabbitMQ step-up

The transport additions below are source-only in SDK `0.3.2-SNAPSHOT`; their Maven Central artifacts become usable after that release is published. Add only the adapters used by your application:

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.2")
    implementation("io.github.neephi:iam-risk-spring-webflux:0.3.2")
    implementation("io.github.neephi:iam-risk-spring-integration:0.3.2")
    implementation("io.github.neephi:iam-risk-grpc:0.3.2")
    implementation("io.github.neephi:iam-risk-kafka:0.3.2")
    implementation("io.github.neephi:iam-risk-rabbitmq:0.3.2")
}
```

These are optional modules; add only the transports your application uses. The security decision is still made by the application-provided `StepUpEvidenceEvaluator`. Verify assurance and freshness from an authenticated principal; never treat caller-supplied gRPC metadata, TCP payload fields, Kafka record headers, RabbitMQ message headers, or raw Reactor context values as proof of MFA.

### Transport-neutral guard

For synchronous non-HTTP code, use `StepUpGuard` at the operation boundary. The starter's non-Servlet `@RequireStepUp` aspect also uses this guard with the `SecurityContextHolder` when there is no Servlet request; configure `StepUpEvidenceEvaluator` consistently with the Servlet evaluator:

```java
import io.github.neephi.iamrisk.spring.StepUpContext;
import io.github.neephi.iamrisk.spring.StepUpEvidenceEvaluator;
import io.github.neephi.iamrisk.spring.StepUpGuard;
import org.springframework.context.annotation.Bean;

@Bean
StepUpEvidenceEvaluator stepUpEvidenceEvaluator() {
    return context -> context.authentication().getAuthorities().stream()
            .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA"));
}

void executeSensitiveCommand(Authentication verifiedAuthentication, StepUpGuard guard) {
    guard.requireSatisfied(
            verifiedAuthentication,
            "tcp-command",
            Map.of("operation", "confirm-transfer"));
    paymentService.confirmTransfer();
}
```

Replace the example authority check with one that validates your issuer's trusted high-assurance claim and freshness. `StepUpContext` contains only the supplied `Authentication`, a transport name, and explicitly supplied attributes; do not copy credentials, raw payloads, or untrusted metadata into those attributes.

### Reactive WebFlux routes and methods

Use the reactive manager for only the routes that require step-up and configure the reactive handler in the WebFlux security chain. The default reactive authentication resolver reads `ReactiveSecurityContextHolder` at subscription time:

```java
@Bean
SecurityWebFilterChain webFluxSecurityFilterChain(
        ServerHttpSecurity http,
        ReactiveStepUpAuthorizationManager stepUpManager,
        ReactiveStepUpAccessDeniedHandler stepUpDeniedHandler) {
    return http
            .authorizeExchange(authorize -> authorize
                    .pathMatchers(HttpMethod.POST, "/payments/confirm").access(stepUpManager)
                    .anyExchange().authenticated())
            .exceptionHandling(exceptions -> exceptions.accessDeniedHandler(stepUpDeniedHandler))
            .oauth2ResourceServer(resourceServer -> resourceServer.jwt(Customizer.withDefaults()))
            .build();
}
```

For a selected reactive service method, `@RequireStepUp` supports `Mono` and `Flux` return types. The method body is not invoked until subscription carries authenticated step-up evidence:

```java
@Service
public class ReactivePaymentService {

    @RequireStepUp
    public Mono<Receipt> confirmTransfer(Transfer transfer) {
        return paymentClient.confirm(transfer);
    }
}
```

The method aspect checks Reactor's security context for every subscription. The route manager marks only insufficient step-up as challengeable; the reactive handler returns `401` with ACR/max-age for that marker and `403` for ordinary denials. Missing authentication follows the configured authentication entry point. Evaluator errors fail closed. Keep method calls behind Spring proxies, and do not expect Servlet `RequestContextHolder` or thread-local state to carry across Reactor scheduling boundaries.

### Reactive WebSocket messages

Protect a reactive WebSocket handler with `ReactiveWebSocketStepUpHandler` from `iam-risk-spring-webflux`. The wrapper applies the consumer's policy to each inbound message in order and does not expose a selected message to the application handler until the configured evaluator accepts the session's verified authentication:

```java
@FunctionalInterface
interface PaymentMessageProcessor {
    Mono<Void> process(WebSocketSession session, WebSocketMessage message);
}

@Bean
WebSocketHandler protectedPaymentSocket(
        StepUpGuard stepUpGuard,
        ReactiveWebSocketAuthenticationResolver authenticationResolver,
        PaymentMessageProcessor paymentMessageProcessor) {
    WebSocketHandler paymentHandler = session -> session.receive()
            .concatMap(message -> paymentMessageProcessor.process(session, message))
            .then();

    return new ReactiveWebSocketStepUpHandler(
            paymentHandler,
            stepUpGuard,
            authenticationResolver,
            (session, message) -> true);
}
```

The example selects every inbound message for this handler. If only some operations need step-up, use separate handlers/endpoints or a policy based on safe, non-consuming message metadata; the policy must not consume or mutate a pooled message payload before the application handler reads it. WebFlux security should authenticate the HTTP handshake first. The default socket resolver reads the reactive Spring Security context; override it when your server's authenticated session context is exposed elsewhere, and never construct authentication from client-controlled headers or message content.

An established WebSocket cannot receive the HTTP `401` ACR/max-age challenge used during a handshake or ordinary route request. Missing identity, insufficient assurance, and policy-evaluation errors close the connection with status `1008` (policy violation) before the selected message reaches the handler. The client must complete step-up through the application's normal identity-provider flow and reconnect with fresh verified authentication. Ensure all protected message processing flows through the wrapped handler and keep side effects inside its guarded receive pipeline.

### Spring Integration TCP/message channels

Attach `StepUpChannelInterceptor` to the authenticated inbound channel before the protected service handler. The app supplies a resolver that returns the `Authentication` created by a trusted authentication layer:

```java
@Bean
StepUpChannelInterceptor stepUpChannelInterceptor(
        StepUpGuard guard,
        MessageAuthenticationResolver messageAuthenticationResolver) {
    return new StepUpChannelInterceptor(guard, messageAuthenticationResolver);
}

@Bean
MessageChannel protectedTcpCommands(StepUpChannelInterceptor interceptor) {
    DirectChannel channel = new DirectChannel();
    channel.addInterceptor(interceptor);
    return channel;
}
```

Connect the protected channel as the inbound/request channel of the TCP gateway. Implement `MessageAuthenticationResolver` from a verified connection/session identity or trusted security context; a username, tenant, assurance level, or token copied from an unverified message is not sufficient. A missing principal or insufficient evidence throws a Spring Security authentication/denial exception before the message reaches the handler. Map that error to your TCP protocol's response using its error channel or gateway error handling. An interceptor protects only channels to which it is attached; for executor-backed channels, propagate verified security context or call `StepUpGuard` inside the worker at the operation boundary.

### gRPC server methods

Attach `GrpcStepUpServerInterceptor` to the server and select protected RPCs using annotations on the service implementation. An authentication interceptor must validate credentials first and populate the SDK's gRPC context key before the step-up interceptor runs:

```java
import org.springframework.aop.support.AopUtils;

@Bean
ServerInterceptor grpcStepUpInterceptor(
        StepUpGuard guard,
        IamRiskProperties properties,
        PaymentGrpcService paymentService) {
    return new GrpcStepUpServerInterceptor(
            guard,
            GrpcAuthenticationResolver.fromContext(
                    GrpcStepUpServerInterceptor.AUTHENTICATION_CONTEXT_KEY),
            GrpcStepUpMethodPolicy.annotatedService(
                    PaymentGrpc.SERVICE_NAME, AopUtils.getTargetClass(paymentService)),
            properties);
}

Server server = ServerBuilder.forPort(port)
        .addService(paymentService)
        .intercept(grpcStepUpInterceptor)
        .build()
        .start();
```

Annotate the corresponding public service implementation method with `@RequireStepUp`. The interceptor resolves the fully qualified gRPC method name against the selected annotations before starting the service call. It installs the verified `Authentication` in `SecurityContextHolder` around service callbacks so a Spring-proxied annotated method sees the same principal. Missing authentication returns `UNAUTHENTICATED`; insufficient step-up returns `PERMISSION_DENIED` with `iam-step-up-acr` and `iam-step-up-max-age` trailers; hard denials return `PERMISSION_DENIED` without a step-up challenge. The client must inspect these trailers, perform the identity-provider flow, and retry. The SDK does not implement a gRPC client-side login flow or MFA.

Do not install an unauthenticated resolver or use caller-controlled metadata to populate the context key. Ensure your gRPC authentication interceptor runs before this interceptor and produces a trusted principal whose assurance evidence is verified by `StepUpEvidenceEvaluator`.

### Kafka listeners

Add the interceptor to the `ConcurrentKafkaListenerContainerFactory` used by the listener. The policy decides which records require the check. The resolver must return an `Authentication` created by a trusted mechanism; a Kafka record does not automatically carry the authenticated producer's identity or MFA state.

```java
@Bean
KafkaStepUpRecordInterceptor<String, PaymentCommand> paymentStepUpInterceptor(
        StepUpGuard guard,
        VerifiedCommandIdentityResolver identityResolver) {
    return new KafkaStepUpRecordInterceptor<>(
            guard,
            record -> identityResolver.resolve(record),
            record -> "payment.commands".equals(record.topic()));
}

@Bean
ConcurrentKafkaListenerContainerFactory<String, PaymentCommand> paymentListenerFactory(
        ConsumerFactory<String, PaymentCommand> consumerFactory,
        KafkaStepUpRecordInterceptor<String, PaymentCommand> stepUpInterceptor) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, PaymentCommand>();
    factory.setConsumerFactory(consumerFactory);
    factory.setRecordInterceptor(stepUpInterceptor);
    return factory;
}

@KafkaListener(topics = "payment.commands", containerFactory = "paymentListenerFactory")
public void handlePayment(PaymentCommand command) {
    paymentService.process(command);
}
```

`VerifiedCommandIdentityResolver` is application-owned: it must validate the command's trusted identity evidence and assurance claims rather than deserialize a Spring `Authentication` or trust plain headers. The adapter checks before the listener method runs and throws the SDK's authentication/step-up exception on failure. Configure the Spring Kafka error handler, acknowledgment, retry, and dead-letter policy deliberately; retries cannot make a user's MFA state become fresh. For interactive user actions, complete step-up before publishing the command or defer it to a workflow that can request step-up.

### RabbitMQ listeners

Add `RabbitStepUpAdvice` to the listener container factory's advice chain. As with Kafka, the resolver and policy are consumer-owned; the adapter does not treat message properties or headers as authentication evidence.

```java
@Bean
RabbitStepUpAdvice paymentRabbitStepUpAdvice(
        StepUpGuard guard,
        VerifiedCommandIdentityResolver identityResolver) {
    return new RabbitStepUpAdvice(
            guard,
            (message, channel) -> identityResolver.resolve(message),
            message -> "payment.commands".equals(message.getMessageProperties().getReceivedRoutingKey()));
}

@Bean
SimpleRabbitListenerContainerFactory paymentRabbitListenerFactory(
        ConnectionFactory connectionFactory,
        RabbitStepUpAdvice stepUpAdvice) {
    var factory = new SimpleRabbitListenerContainerFactory();
    factory.setConnectionFactory(connectionFactory);
    factory.setAdviceChain(stepUpAdvice);
    return factory;
}

@RabbitListener(queues = "payment.commands", containerFactory = "paymentRabbitListenerFactory")
public void handlePayment(PaymentCommand command) {
    paymentService.process(command);
}
```

The resolver must validate an identity assertion or use another trusted source; the broker's delivery metadata identifies routing, not necessarily the end user or their MFA assurance. A missing principal or insufficient evidence prevents listener execution. Configure requeue, retry, and dead-letter behavior so step-up failures do not create an infinite redelivery loop; RabbitMQ cannot interactively challenge a user either.

For both brokers, the adapters are enforcement hooks, not producer authentication, event collection, broker authorization, or automatic remediation. `StepUpGuard` and both adapters are source-only in `0.3.2-SNAPSHOT` until the corresponding signed Maven Central deployment is published. AI output remains advisory and cannot affect these checks.

## AI advisory integration

`iam-risk-ai` is a client library, not a Spring filter or auto-configured provider. Create a `RiskAdvisor` bean manually. `endpoint` must be the full OpenAI-compatible Chat Completions URL; for local Ollama, for example, use `http://localhost:11434/v1/chat/completions`.

```java
import io.github.neephi.iamrisk.ai.OpenAiCompatibleRiskAdvisor;
import io.github.neephi.iamrisk.core.RiskAdvisor;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RiskAdvisorConfiguration {

    @Bean
    RiskAdvisor riskAdvisor(
            @Value("${iam.risk.ai.endpoint}") URI endpoint,
            @Value("${iam.risk.ai.model}") String model,
            @Value("${iam.risk.ai.api-key:}") String apiKey,
            @Value("${iam.risk.ai.timeout:3s}") Duration timeout) {
        return new OpenAiCompatibleRiskAdvisor(endpoint, model, apiKey, timeout);
    }
}
```

Call it only from a separately authorized advisory/reporting workflow, never from `RiskAwareAuthorizationManager` or a security filter:

```java
import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskAdvisory;
import io.github.neephi.iamrisk.core.RiskAdvisor;
import io.github.neephi.iamrisk.core.RiskSignals;
import org.springframework.stereotype.Service;

@Service
public class RiskAdvisoryService {

    private final IamRiskDecisionAgent decisionAgent;
    private final RiskAdvisor advisor;

    public RiskAdvisoryService(IamRiskDecisionAgent decisionAgent, RiskAdvisor advisor) {
        this.decisionAgent = decisionAgent;
        this.advisor = advisor;
    }

    public RiskAdvisory explain(RiskSignals trustedSignals) {
        var deterministicDecision = decisionAgent.evaluate(trustedSignals);
        return advisor.advise(trustedSignals, deterministicDecision);
    }
}
```

The SDK uses a bounded HTTP timeout and response size and accepts only a two-string JSON advisory schema. It sends feature counts and deterministic findings, not access tokens or raw credentials. Treat returned text as untrusted display/advice; it cannot change the score, grant access, or perform a remediation. Keep the provider call off the authentication/authorization latency path and do not send telemetry to a hosted provider unless your data policy allows it.

## Integration checklist and boundaries

- Add `iam-risk-core` for deterministic feature evaluation; add the Spring starter to expose the authorization and transport-neutral step-up components.
- Add `iam-risk-spring-webflux`, `iam-risk-spring-integration`, or `iam-risk-grpc` only for the corresponding transport. These new artifacts are source-only in `0.3.2-SNAPSHOT` until their Central publication.
- Add `iam-risk-redis` plus Spring Data Redis only if Redis is the application's feature store. The Redis auto-configuration creates a `RedisVelocityStore`; the application still implements event ingestion and `RiskFeatureStore` mapping.
- Add `iam-risk-ai` only if advisory explanations are wanted. Define the `RiskAdvisor` bean yourself and invoke it outside the security chain.
- Keep JWT signature/issuer validation, tenant claims, verified MFA authorities, scope/role policy, feature freshness, and final enforcement under application control. Never derive tenant identity from an untrusted request parameter.
- The `0.3.1` remediation executor is explicit opt-in and does not execute automatically during authorization. The new transport APIs are planned for `0.3.2` and are not present in the published `0.3.1` artifacts.
- The SDK does not configure the identity provider, throttle its login endpoint, revoke sessions, rotate OAuth credentials, cancel MFA pushes, send alerts, or automatically hold a privilege change for human review.

</details>