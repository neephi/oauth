package io.github.neephi.iamrisk.kafka;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import java.util.Map;
import java.util.Objects;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.listener.RecordInterceptor;

/** Applies the consuming application's step-up policy before a Kafka listener receives a record. */
public final class KafkaStepUpRecordInterceptor<K, V> implements RecordInterceptor<K, V> {

    private final StepUpGuard stepUpGuard;
    private final KafkaAuthenticationResolver authenticationResolver;
    private final KafkaStepUpPolicy stepUpPolicy;

    public KafkaStepUpRecordInterceptor(
            StepUpGuard stepUpGuard,
            KafkaAuthenticationResolver authenticationResolver,
            KafkaStepUpPolicy stepUpPolicy) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
        this.authenticationResolver = Objects.requireNonNull(authenticationResolver, "authenticationResolver");
        this.stepUpPolicy = Objects.requireNonNull(stepUpPolicy, "stepUpPolicy");
    }

    @Override
    public ConsumerRecord<K, V> intercept(ConsumerRecord<K, V> record, Consumer<K, V> consumer) {
        Objects.requireNonNull(record, "record");
        if (!stepUpPolicy.requiresStepUp(record)) {
            return record;
        }

        stepUpGuard.requireSatisfied(
                authenticationResolver.resolve(record),
                "kafka",
                Map.of(
                        "topic", record.topic(),
                        "partition", record.partition(),
                        "offset", record.offset()));
        return record;
    }
}