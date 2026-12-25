# TCP and Spring Integration usage

`iam-risk-spring-integration` provides a `ChannelInterceptor` for explicitly protected Spring Integration channels, including inbound channels behind TCP gateways. The module and transport-neutral `StepUpGuard` are currently `0.3.2-SNAPSHOT` source; use the `0.3.2` dependency only after that release is published.

## Dependencies

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.2")
    implementation("io.github.neephi:iam-risk-spring-integration:0.3.2")
    implementation("org.springframework.integration:spring-integration-ip")
}
```

## Guard a protected inbound channel

Attach the interceptor to the inbound/request channel before the protected handler. Resolve authentication from a trusted connection/session context, not from unverified message payload fields or headers.

`VerifiedConnectionRegistry` is an application-owned component. It must associate the message with the identity established during a trusted connection-authentication step; it must not treat a client-supplied header as proof of identity.

```java
@Bean
MessageAuthenticationResolver tcpAuthenticationResolver(VerifiedConnectionRegistry registry) {
    return registry::resolveVerifiedAuthentication;
}

@Bean
StepUpChannelInterceptor tcpStepUpInterceptor(
        StepUpGuard guard,
        MessageAuthenticationResolver authenticationResolver) {
    return new StepUpChannelInterceptor(guard, authenticationResolver);
}

@Bean
MessageChannel protectedTcpCommands(StepUpChannelInterceptor interceptor) {
    DirectChannel channel = new DirectChannel();
    channel.addInterceptor(interceptor);
    return channel;
}
```

Connect this channel as the inbound/request channel of the TCP gateway. The resolver must return the `Authentication` established by a trusted authentication layer. Missing identity, insufficient assurance, or evaluator failure prevents the message from reaching the channel handler; map those exceptions to the protocol response and configure gateway error handling deliberately.

The interceptor protects only the channel to which it is attached. For executor-backed channels, propagate the verified security context safely or enforce again at the actual sensitive operation boundary.

## Guard non-Spring synchronous TCP code

Use `StepUpGuard` immediately before the sensitive operation after resolving verified authentication:

```java
stepUpGuard.requireSatisfied(
        verifiedAuthentication,
        "tcp-command",
        Map.of("operation", "confirm-transfer"));
paymentService.confirmTransfer(command);
```

Implement `StepUpEvidenceEvaluator` to validate the identity provider's trusted high-assurance claim and freshness. Do not copy credentials, raw payloads, or untrusted metadata into `StepUpContext` attributes. This SDK does not implement a TCP authentication protocol or a universal TCP challenge format; the application maps failures to its own protocol.