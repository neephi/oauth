# Kafka consumer step-up usage

`iam-risk-kafka` provides a Spring Kafka `RecordInterceptor` that checks selected records before a listener receives them. It is currently `0.3.2-SNAPSHOT` source and is not yet available from Maven Central. Use these coordinates only after that release is published.

## Dependencies

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.2")
    implementation("io.github.neephi:iam-risk-kafka:0.3.2")
    implementation("org.springframework.kafka:spring-kafka")
}
```

## Register the interceptor on the listener factory

The policy selects records. The resolver must return authentication obtained from a trusted source; the record's headers and payload are not authentication evidence.

```java
@Bean
KafkaStepUpRecordInterceptor<String, PaymentCommand> paymentStepUpInterceptor(
        StepUpGuard guard,
        VerifiedCommandIdentityResolver identityResolver) {
    return new KafkaStepUpRecordInterceptor<>(
            guard,
            identityResolver::resolve,
            record -> "payment.commands".equals(record.topic()));
}

@Bean
ConcurrentKafkaListenerContainerFactory<String, PaymentCommand> paymentListenerFactory(
        ConsumerFactory<String, PaymentCommand> consumerFactory,
        KafkaStepUpRecordInterceptor<String, PaymentCommand> interceptor) {
    var factory = new ConcurrentKafkaListenerContainerFactory<String, PaymentCommand>();
    factory.setConsumerFactory(consumerFactory);
    factory.setRecordInterceptor(interceptor);
    return factory;
}
```

Use that factory on the protected listener:

```java
@KafkaListener(topics = "payment.commands", containerFactory = "paymentListenerFactory")
public void handlePayment(PaymentCommand command) {
    paymentService.process(command);
}
```

The interceptor fails before listener invocation if a selected record has no qualifying verified authentication. Kafka does not automatically preserve a user's MFA state as trusted consumer identity. For interactive user actions, complete step-up before publishing the command or defer it to a workflow that can request step-up.

Configure the consumer error handler, acknowledgment, retry, pause, and dead-letter behavior deliberately. Redelivery cannot make the user's MFA state fresh and can otherwise create an infinite retry loop. Kafka Testcontainers integration coverage runs as part of the full SDK test suite when Docker is available.