# RabbitMQ listener step-up usage

`iam-risk-rabbitmq` provides Spring AOP advice for selected Rabbit listener deliveries. It is currently `0.3.2-SNAPSHOT` source and is not yet available from Maven Central. Use these coordinates only after that release is published.

## Dependencies

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.2")
    implementation("io.github.neephi:iam-risk-rabbitmq:0.3.2")
    implementation("org.springframework.boot:spring-boot-starter-amqp")
}
```

## Add advice to the listener container factory

The resolver and selection policy belong to the consumer application. Broker routing metadata identifies delivery details; it does not prove a user's identity or MFA state.

```java
@Bean
RabbitStepUpAdvice paymentRabbitStepUpAdvice(
        StepUpGuard guard,
        VerifiedCommandIdentityResolver identityResolver) {
    return new RabbitStepUpAdvice(
            guard,
            (message, channel) -> identityResolver.resolve(message),
            message -> "payment.commands".equals(
                    message.getMessageProperties().getReceivedRoutingKey()));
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
```

```java
@RabbitListener(queues = "payment.commands", containerFactory = "paymentRabbitListenerFactory")
public void handlePayment(PaymentCommand command) {
    paymentService.process(command);
}
```

For selected deliveries, the advice checks trusted authentication before the listener method runs. A missing principal, insufficient assurance, or evidence-evaluation failure prevents listener invocation. Validate identity assertions or resolve authentication from trusted application context; do not deserialize a Spring `Authentication` or trust plain message headers.

Configure acknowledgment, requeue, retry, and dead-letter behavior to avoid infinite redelivery. A background consumer cannot interactively challenge a user; complete step-up before publishing a command or defer it to a workflow that can request it. RabbitMQ Testcontainers integration coverage runs with the full SDK test suite when Docker is available.