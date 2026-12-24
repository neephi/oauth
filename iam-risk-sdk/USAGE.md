# IAM Risk SDK Usage Examples

This guide documents SDK `0.3.1` for Maven Central consumers, using the `io.github.neephi.iamrisk.*` Java packages and Java 25. The `0.3.1` deployment must be manually published from Central Portal staging before these coordinates resolve publicly; until then, use `0.3.0` and omit the new remediation executor/handler API. Maven Central is the only artifact repository used below; Maven has it configured by default and Gradle consumers should call `mavenCentral()`.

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

Use `@RequireStepUp` on a public method of a Spring-managed bean when only one operation needs stronger authentication, rather than applying a step-up manager to every route handled by a controller. The auto-configured aspect evaluates the current `Authentication` with the same `StepUpAuthenticationEvaluator` used by `StepUpAuthorizationManager`:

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

Make sure the `SecurityFilterChain` configures `StepUpAccessDeniedHandler` as shown above. If an authenticated request does not meet the evaluator, the aspect marks the current request and denies the method call before the method body runs; the handler returns the configured `401` ACR/max-age challenge. Unauthenticated calls use the normal authentication entry point. Evaluator errors, or calls without an HTTP request context, fail closed without issuing a step-up challenge. As with other Spring proxy-based features, invoke the method through its Spring bean proxy; private, final, or self-invoked methods are not intercepted. The annotation protects the annotated method, not unrelated routes or other direct calls to the underlying operation.

The starter does not configure Keycloak or another identity provider. Configure its authentication flow and client to honor the requested ACR/max-age, validate claims from a trusted issuer, and ensure the client safely retries after step-up. The `@RequireStepUp` aspect is applied by Spring AOP to calls through the Spring bean proxy; it is not a request filter and cannot protect calls that bypass that proxy.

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

- Add `iam-risk-core` for deterministic feature evaluation; add the Spring starter to expose the authorization and step-up components.
- Add `iam-risk-redis` plus Spring Data Redis only if Redis is the application's feature store. The Redis auto-configuration creates a `RedisVelocityStore`; the application still implements event ingestion and `RiskFeatureStore` mapping.
- Add `iam-risk-ai` only if advisory explanations are wanted. Define the `RiskAdvisor` bean yourself and invoke it outside the security chain.
- Keep JWT signature/issuer validation, tenant claims, verified MFA authorities, scope/role policy, feature freshness, and final enforcement under application control. Never derive tenant identity from an untrusted request parameter.
- The `0.3.1` remediation executor is explicit opt-in and does not execute automatically during authorization. Until its Central deployment is manually published, use `0.3.0` and omit the executor/handler API.
- The SDK does not configure the identity provider, throttle its login endpoint, revoke sessions, rotate OAuth credentials, cancel MFA pushes, send alerts, or automatically hold a privilege change for human review.