# WebFlux and reactive WebSocket usage

`iam-risk-spring-webflux` adds reactive route authorization, `@RequireStepUp` support for `Mono`/`Flux` methods, and guards for selected inbound reactive WebSocket messages. It is currently `0.3.2-SNAPSHOT` source and cannot yet be resolved from Maven Central. Use these coordinates only after `0.3.2` is published.

## Dependencies

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.2")
    implementation("io.github.neephi:iam-risk-spring-webflux:0.3.2")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
}
```

The adapter auto-configures a reactive authentication resolver that reads the Spring Security Reactor context. The application still configures JWT authentication and an evaluator based on verified assurance claims and freshness.

## Protect a reactive route

Attach the `ReactiveStepUpAuthorizationManager` only to the route that needs stronger authentication, and configure its handler in the same WebFlux security chain:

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
            .exceptionHandling(exceptions ->
                    exceptions.accessDeniedHandler(stepUpDeniedHandler))
            .oauth2ResourceServer(resourceServer ->
                    resourceServer.jwt(Customizer.withDefaults()))
            .build();
}
```

An insufficient-assurance denial is marked and returned as a `401` ACR/max-age challenge. Other denials remain `403`; missing authentication follows the configured entry point. Evaluator errors fail closed.

## Protect a `Mono` or `Flux` service method

```java
@Service
public class ReactivePaymentService {

    @RequireStepUp
    public Mono<Receipt> confirmTransfer(Transfer transfer) {
        return paymentClient.confirm(transfer);
    }
}
```

The aspect checks the Reactor security context at subscription time; the method's work is not started until the check succeeds. Calls must pass through the Spring bean proxy. Do not rely on Servlet request holders or thread-local state across Reactor scheduler changes.

## Guard inbound WebSocket messages

Wrap the application handler. This example guards every inbound message for this endpoint:

```java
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

For selective enforcement, use a policy based on safe message metadata; do not consume or mutate a pooled payload to decide policy. Authenticate the handshake first. The default socket resolver reads the reactive security context; a custom resolver must still return server-verified authentication.

An established WebSocket cannot receive a new HTTP step-up challenge mid-connection. Missing authentication, insufficient evidence, and policy-evaluation errors close the connection with status `1008` before the selected message reaches the protected handler. The client must complete the normal identity-provider step-up flow and reconnect with fresh verified authentication. Ensure every protected message path uses the wrapped handler.