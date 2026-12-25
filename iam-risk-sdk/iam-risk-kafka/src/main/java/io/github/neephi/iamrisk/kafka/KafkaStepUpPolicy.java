package io.github.neephi.iamrisk.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;

/** Selects records whose consumer-side operation requires step-up evidence. */
@FunctionalInterface
public interface KafkaStepUpPolicy {

    boolean requiresStepUp(ConsumerRecord<?, ?> record);
}