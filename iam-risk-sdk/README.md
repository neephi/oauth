# Reusable IAM Risk SDK

The IAM Risk SDK is a set of optional Java libraries for adding deterministic risk evaluation, Spring Security authorization and step-up, Redis velocity storage, and AI advisory text to an application. It is licensed under Apache-2.0; see [LICENSE](LICENSE).

For complete, copyable consumer walkthroughs, see [USAGE.md](USAGE.md) for both plain Java and Spring Boot/Spring Security integration.

## Modules

| Artifact | Purpose | Runtime dependencies |
| --- | --- | --- |
| `iam-risk-core` | Java-only risk signals, deterministic evaluation for five threat patterns, versioned findings, remediation planning, and explicitly invoked application handlers. | Java 25 only |
| `iam-risk-spring-boot-starter` | Spring Boot auto-configuration, risk-aware authorization, and route- or method-level step-up with an ACR/max-age challenge handler. | Spring Boot, Spring Security, and Spring AOP |
| `iam-risk-redis` | Tenant-scoped velocity keys, HMAC identifier pseudonymization, idempotency, and sliding-window Lua scripts. | Spring Data Redis |
| `iam-risk-ai` | Optional OpenAI-compatible chat-completions client that returns validated, bounded advisory text. | Jackson and Java HTTP client |

AI output is informational only. It never makes allow/deny decisions, changes the deterministic risk score, or mutates roles, policies, groups, sessions, or credentials. Applications remain responsible for event collection, tenant resolution, authentication-evidence validation, identity-provider flows, and final policy enforcement.

## Maven Central dependencies

The SDK `0.3.1` release is being prepared for Maven Central. Its artifacts become publicly available after the signed Central Portal deployment is manually published; until then, `0.3.0` remains the latest public release. The group ID is `io.github.neephi`. Maven consumers use Maven Central by default; Gradle consumers should add `mavenCentral()`:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-core:0.3.1")
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.1")
    // Optional integrations; add only the modules you use.
    implementation("io.github.neephi:iam-risk-redis:0.3.1")
    implementation("io.github.neephi:iam-risk-ai:0.3.1")
}
```

For Maven, add the same coordinates as dependencies in `pom.xml`; Maven Central is already a default repository. The SDK requires Java 25. The `0.3.1` API uses Java packages under `io.github.neephi.iamrisk.*` and includes route- and method-level step-up plus explicit remediation handlers. See [USAGE.md](USAGE.md) for copyable Java and Spring examples. This guide is for consuming the artifacts; it does not describe the SDK release process.

## Plain Java usage

Only the core artifact is needed for deterministic plain Java use:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-core:0.3.1")
}
```

```java
import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskDecision;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner;
import io.github.neephi.iamrisk.core.RiskSignals;
import java.util.List;

RiskSignals signals = new RiskSignals(
        12, 6, false, false, false, 0, false, 0, 0, 0, 0);
RiskDecision decision = new IamRiskDecisionAgent().evaluate(signals);
List<RiskRemediationPlanner.Remediation> plan = RiskRemediationPlanner.defaults().plan(decision);
```

The Java agent detects credential stuffing, impossible travel/new network plus device, OAuth exchange bursts/unusual scopes, privileged-action or sensitive-grant velocity, and repeated denied MFA pushes. The returned plan describes deterministic controls; the application must implement and enforce those controls for its own endpoints and identity provider.

| Threat signal | Deterministic result | Expected application response |
| --- | --- | --- |
| 10 failed logins across 5 accounts from one source in 5 minutes | Credential-stuffing finding, score `0.92`. | Consider source-scoped throttling; do not lock victim accounts. |
| Impossible travel, or new ASN plus new device | Session finding, score `0.96` or `0.78`. | Require step-up and review the session. |
| 50 token exchanges in 5 minutes or unusual scopes | NHI finding, score `0.78`–`0.97`. | Consider workload throttling and owner alerting. |
| 3 privileged actions in 5 minutes or any sensitive grant | Privilege finding, score `0.95`. | Hold the change for human review. |
| 5 MFA pushes and 3 denials in 15 minutes | MFA-fatigue finding, score `0.95`. | Stop pushes and require an alternate factor. |

These are recommendations in a deterministic plan, not automatic IAM changes. See [USAGE.md](USAGE.md#threat-signals-and-expected-behavior) for full cutoffs and details on what the published authorization manager enforces.

In SDK `0.3.1`, `RiskRemediationExecutor` can explicitly invoke application-provided handlers for planned actions. It is not called by the authorization manager or security filter chain; see the [remediation handler example](USAGE.md#opt-in-remediation-handlers) and invoke it only from a trusted application workflow.

## Spring Boot and Spring Security

Add the starter and provide both application-specific extension beans. The starter intentionally does not guess the tenant from request parameters or derive telemetry itself:

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.1")
}
```

```yaml
iam:
  risk:
    step-up-threshold: 0.75
    mfa-authority: AMR_MFA
    step-up-acr: gold
    step-up-max-age: 5m
```

Implement `RiskContextResolver` using verified authentication claims to resolve the tenant and subject, and implement `RiskSignalsProvider` using trusted event/feature data. Then apply the auto-configured `RiskAwareAuthorizationManager` to the sensitive routes in the consuming `SecurityFilterChain`. The manager denies unauthenticated requests, requests requiring step-up without the configured MFA authority, and requests when context resolution or signal retrieval fails. It does not itself redirect to an identity provider for interactive MFA.

## Route- and method-level step-up

`StepUpAuthorizationManager` can be attached to a selected route; `StepUpAccessDeniedHandler` turns an authenticated insufficient-assurance denial into a `401` ACR/max-age challenge. Add the matcher to the same `SecurityFilterChain` that performs JWT authentication and existing scope/role checks; see the [complete Spring example](USAGE.md#spring-boot-and-spring-security-consumer).

For a single operation in a Spring bean, use the method-level `@RequireStepUp` annotation instead of adding a route matcher:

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

The auto-configured aspect uses the same `StepUpAuthenticationEvaluator` and request marker as the route manager. Configure `StepUpAccessDeniedHandler` on the `SecurityFilterChain`; an authenticated call that fails the evaluator is denied before the method body runs and receives the configured ACR/max-age challenge. Unauthenticated calls use the normal authentication entry point, while evaluator failures and calls without an HTTP request context fail closed without a step-up challenge. The annotated method must be invoked through its Spring bean proxy; private, final, or self-invoked methods are not intercepted. See [USAGE.md](USAGE.md#method-level-step-up) for the full details and limitations.

### Consumer integration flow

This diagram uses the sample application's endpoints to show how the SDK pieces fit into a consuming Spring application. The SDK supplies the risk core, Spring authorization/step-up components, Redis adapter, and optional AI adapter; the consumer still owns Keycloak/resource-server setup, trusted event ingestion, tenant and signal wiring, route policy, and monitoring.

```mermaid
flowchart TD
  subgraph INGEST["1. Consumer-owned trusted telemetry ingestion"]
    Collector["Trusted event collector"] --> Events["Sample: POST /api/risk/events"]
    Events --> JWT["Consumer Spring Security validates Keycloak JWT"]
    JWT --> Role{"Required telemetry-writer authority?"}
    Role -- No --> Reject["403 rejected"]
    Role -- Yes --> EventService["Consumer event service\nResolve tenant from verified claims"]
    EventService --> Strategy["Consumer event-to-feature mapping"]
    Strategy --> RedisStore["iam-risk-redis\nRedisVelocityStore + Lua"]
    RedisStore --> Redis[("Redis feature store")]
  end

  subgraph ENFORCE["2. Consumer-configured protected route"]
    Caller["Client request"] --> ResourceServer["Consumer resource server\nValidate JWT"]
    ResourceServer --> FilterChain["Consumer SecurityFilterChain\nSelect protected route"]
    FilterChain --> RiskManager["iam-risk-spring-boot-starter\nRiskAwareAuthorizationManager"]
    RiskManager --> Context["Consumer RiskContextResolver"]
    Context --> Signals["Consumer RiskSignalsProvider"]
    Signals --> Redis
    Signals --> Core["iam-risk-core\nDeterministic decision"]
    Core --> NeedsStepUp{"Step-up required?"}
    NeedsStepUp -- No --> Allow["Allow request"]
    NeedsStepUp -- Yes --> HasMfa{"Configured MFA authority present?"}
    HasMfa -- Yes --> Allow
    HasMfa -- No --> Deny["Deny request"]
    Context -. "Context or feature-provider failure" .-> Deny
  end

  subgraph ADVISORY["3. Optional, separate AI advice"]
    AdvisoryRequest["Consumer advisory workflow"] --> Features["Trusted aggregate signals\n+ deterministic findings"]
    Features --> AI["Optional iam-risk-ai\nRiskAdvisor"]
    AI --> Advice["Validated advisory text"]
    Advice -. "Never grants access or executes actions" .-> Boundary["Consumer deterministic policy remains authoritative"]
  end

  subgraph STEPUP["4. Explicit step-up options"]
    Route["Selected route"] --> RouteManager["StepUpAuthorizationManager"]
    Method["Call Spring bean through proxy"] --> Aspect["@RequireStepUp\nRequireStepUpAspect"]
    RouteManager --> Evaluator
    Aspect --> Evaluator
    Evaluator -- Insufficient --> Challenge["Request marker + configured\nStepUpAccessDeniedHandler challenge"]
    Challenge --> ClientAuth["Client completes stronger authentication\nwith its identity provider"]
    ClientAuth --> Retry["Retry with fresh token"]
    Retry --> ResourceServer
  end
```

The endpoint names and event service above describe this repository's sample, not auto-created SDK endpoints. Redis and AI are optional and are not called by `@RequireStepUp`; the method annotation evaluates the consumer-configured authentication evidence. AI output remains advisory and cannot affect the authorization outcome.

### Method-level annotation lifecycle

The sequence below describes an annotated method call in a consuming Spring application. The SDK aspect runs before the method body, using the consumer-provided `StepUpAuthenticationEvaluator`; the consuming application's access-denied handler returns the configured challenge when the request has been marked for step-up.

```mermaid
sequenceDiagram
  autonumber
  actor Client
  participant IdP as Consumer identity provider
  participant Filter as Consumer Spring Security filter chain
  participant Controller as Consumer controller
  participant Proxy as Spring bean proxy
  participant Aspect as SDK RequireStepUpAspect
  participant Context as SecurityContextHolder / request context
  participant Evaluator as Consumer StepUpAuthenticationEvaluator
  participant Method as @RequireStepUp method
  participant Handler as Consumer entry point / StepUpAccessDeniedHandler

  Client->>IdP: Authenticate and obtain access token
  IdP-->>Client: JWT with current assurance evidence
  Client->>Filter: Request with Bearer JWT
  Filter->>Filter: Validate JWT and establish Authentication
  Filter->>Controller: Continue authenticated request
  Controller->>Proxy: Invoke annotated Spring bean method
  Proxy->>Aspect: Intercept method call
  Aspect->>Context: Read Authentication and HTTP request

  alt Missing or unauthenticated principal
    Aspect-->>Handler: Throw authentication exception
    Handler-->>Client: Normal authentication failure response
  else Authenticated principal
    Aspect->>Evaluator: isSatisfied(authentication, request)
    alt No servlet request context or evaluator failure
      Aspect-->>Handler: Fail closed without marking step-up
      Handler-->>Client: Denied without an ACR step-up challenge
    else Evaluator accepts required evidence
      Aspect->>Method: proceed()
      Method-->>Aspect: Return operation result
      Aspect-->>Proxy: Return result
      Proxy-->>Controller: Return operation result
      Controller-->>Client: Success
    else Step-up evidence is insufficient
      Aspect->>Context: Set step-up-required request marker
      Aspect-->>Handler: Throw AccessDeniedException
      Handler-->>Client: 401 challenge with configured ACR and max-age
      Client->>IdP: Complete stronger authentication as requested
      IdP-->>Client: Issue fresh high-assurance JWT
      Client->>Filter: Retry request with new JWT
      Filter->>Filter: Validate JWT and establish updated Authentication
      Filter->>Controller: Continue authenticated request
      Controller->>Proxy: Invoke the annotated method again
      Proxy->>Aspect: Intercept again
      Aspect->>Evaluator: Re-check authentication evidence
      Evaluator-->>Aspect: Satisfied
      Aspect->>Method: proceed()
      Method-->>Aspect: Return operation result
      Aspect-->>Proxy: Return result
      Proxy-->>Controller: Return operation result
      Controller-->>Client: Operation completes successfully
    end
  end
```

The annotation does not itself start an identity-provider flow; the client handles the challenge and retries. The method must be reached through its Spring bean proxy, so private/final methods and self-invocation are not intercepted. Redis and AI are not consulted by this method-level check.

For production, override `StepUpAuthenticationEvaluator` to validate the issuer-specific high-assurance claim and freshness (for example, `acr=gold` plus a recent `auth_time`). Mapping an MFA authority is safe only when the authentication converter derives it from verified, sufficiently fresh evidence. Configure the expected challenge values under `iam.risk.step-up-acr` and `iam.risk.step-up-max-age`. The starter does not redirect browsers, authenticate factors, or configure Keycloak/another identity provider for you.

See [USAGE.md](USAGE.md#manual-step-up) for the combined filter-chain, freshness evaluator, configuration, route, and method examples.

## Optional Redis velocity store

Add `iam-risk-redis` and configure a unique secret of at least 32 UTF-8 bytes through protected configuration:

```yaml
iam:
  risk:
    redis:
      hmac-secret: ${IAM_RISK_REDIS_HMAC_SECRET}
```

Provide a Spring Boot `StringRedisTemplate` connection. The auto-configuration then exposes `RedisVelocityStore`; use `recordEvent` for atomic idempotent sliding-window updates and `countWindow` to query a window. Event, tenant, subject, metric, and member values are HMACed before becoming Redis key/member material. The per-tenant Redis Cluster hash tag keeps script keys in the same slot. Plan HMAC key rotation because it changes key names. Set a deduplication TTL covering expected retries and a sorted-set TTL appropriate for the feature window.

## Optional AI advisory

Add `iam-risk-ai`, configure the endpoint, model, optional API key, and timeout in application-owned configuration, then instantiate `OpenAiCompatibleRiskAdvisor`. The endpoint must be an absolute HTTP(S) URL; use HTTPS for remote providers. The client sends aggregate signals and deterministic findings only, enforces a bounded HTTP timeout and response size, and rejects outputs that do not match the two-string advisory schema. Do not send access tokens, raw credentials, or unnecessary personal data. Treat returned text as untrusted display/advisory content; never parse it into IAM operations or authorization decisions.

## Boundaries and verification

- Keycloak/OIDC JWT verification, telemetry ingestion, signal quality, tenant mapping, audit storage, identity-provider flow setup, and provider credentials remain the consuming application's responsibility.
- Redis is optional; the core and Spring modules do not require it.
- The Spring starter exports an authorization manager but does not silently apply it to every route; route configuration must be explicit.
- Tests use local HTTP stubs and unit-level checks. Redis server behavior should additionally be verified with the consumer's supported Redis/Testcontainers environment.