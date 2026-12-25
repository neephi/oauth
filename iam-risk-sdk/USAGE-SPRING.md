# Spring Boot and Spring Security usage

This guide covers the published `iam-risk-spring-boot-starter:0.3.1`. It exports security components but does not silently apply them to every route. The consuming application owns JWT validation, tenant resolution, signal collection, and route policy.

## Dependencies and configuration

Manage Spring dependency versions with your Spring Boot plugin or BOM, and add the resource-server dependency used by your application:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.1")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
}
```

```yaml
iam:
  risk:
    step-up-threshold: 0.75
    mfa-authority: AMR_MFA
    step-up-acr: gold
    step-up-max-age: 5m

spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: ${IAM_ISSUER_URI}
```

## Provide trusted context and signals

Implement the extension points using verified authentication and an application-owned feature store. Do not populate them from untrusted request fields.

```java
@Bean
RiskContextResolver riskContextResolver() {
    return (authentication, request) -> {
        if (!(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new IllegalStateException("Expected an authenticated JWT principal");
        }
        return new RiskContext(jwt.getClaimAsString("tenant_id"), jwt.getSubject());
    };
}

@Bean
RiskSignalsProvider riskSignalsProvider(RiskFeatureStore featureStore) {
    return featureStore::load;
}
```

`RiskFeatureStore` above is an application interface; implement it against trusted telemetry or another feature store. The SDK auto-configuration supplies `IamRiskDecisionAgent` and `RiskAwareAuthorizationManager` once it finds the required context and signal providers.

## Attach risk-aware authorization to selected routes

Compose the SDK manager with the application's existing scope/role checks in the `SecurityFilterChain`:

```java
@Bean
SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        RiskAwareAuthorizationManager riskManager) throws Exception {
    return http
            .authorizeHttpRequests(authorize -> authorize
                    .requestMatchers("/api/sensitive/**").access(
                            AuthorizationManagers.allOf(
                                    AuthorityAuthorizationManager.hasAuthority("SCOPE_sensitive"),
                                    riskManager))
                    .anyRequest().authenticated())
            .oauth2ResourceServer(resourceServer ->
                    resourceServer.jwt(Customizer.withDefaults()))
            .build();
}
```

When a decision reaches the configured threshold, the manager allows the request only if the authenticated principal already has the configured MFA authority (`AMR_MFA` by default). Your authentication converter must map that authority only from verified and sufficiently fresh assurance evidence. Provider or context failures deny access. This risk manager returns an authorization decision; it does not itself create an interactive step-up challenge.

## Route-level and manual step-up

Attach `StepUpAuthorizationManager` to a route that always requires stronger authentication, independent of the risk score. Configure `StepUpAccessDeniedHandler` on the same chain:

```java
@Bean
SecurityFilterChain paymentSecurity(
        HttpSecurity http,
        StepUpAuthorizationManager stepUpManager,
        StepUpAccessDeniedHandler stepUpHandler) throws Exception {
    return http
            .authorizeHttpRequests(authorize -> authorize
                    .requestMatchers("/api/payments/confirm/**").access(stepUpManager)
                    .anyRequest().authenticated())
            .exceptionHandling(exceptions -> exceptions.accessDeniedHandler(stepUpHandler))
            .oauth2ResourceServer(resourceServer ->
                    resourceServer.jwt(Customizer.withDefaults()))
            .build();
}
```

An authenticated request without sufficient evidence is marked for step-up and receives a `401` challenge with configured `acr_values` and `max_age`. The client must start an identity-provider flow requesting those values, then retry with a newly issued token. The SDK does not configure Keycloak or perform MFA itself.

For JWTs, replace the default evaluator with one that verifies the issuer's assurance claim and authentication freshness. Do not trust an `AMR_MFA` authority unless your authentication layer derived it from validated token evidence.

## Method-level step-up

Protect one public method on a Spring-managed bean with `@RequireStepUp`:

```java
@Service
public class PaymentService {

    @RequireStepUp
    public PaymentReceipt confirmTransfer(Transfer transfer) {
        return paymentGateway.submit(transfer);
    }
}
```

The method must be invoked through its Spring proxy; private/final methods and same-bean self-invocation bypass Spring AOP. For Servlet requests, configure the step-up access-denied handler so the aspect's request marker becomes the ACR/max-age challenge. Unauthenticated requests use the regular entry point; evaluator failures fail closed without claiming that more authentication can fix the error.

## Explicit remediation handler registration

The starter auto-configures the `RiskRemediationPlanner` and `RiskRemediationExecutor` and collects application-provided `RiskRemediationHandler` beans. Call the executor from a trusted workflow explicitly; it is not part of the authorization manager or filter chain. See the [core remediation guide](USAGE-CORE.md#use-the-remediation-plan) for a handler and invocation example.

## Other transports

Synchronous non-Servlet, WebFlux, WebSocket, TCP, gRPC, Kafka, and RabbitMQ step-up additions are source-only in `0.3.2-SNAPSHOT`. Use the guides for [WebFlux](USAGE-WEBFLUX.md), [TCP](USAGE-TCP.md), [gRPC](USAGE-GRPC.md), [Kafka](USAGE-KAFKA.md), and [RabbitMQ](USAGE-RABBITMQ.md) after the matching release is published.