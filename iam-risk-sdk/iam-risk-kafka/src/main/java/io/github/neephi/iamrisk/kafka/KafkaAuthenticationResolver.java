package io.github.neephi.iamrisk.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.security.core.Authentication;

/** Resolves authentication from a trusted source; record headers are not trusted by default. */
@FunctionalInterface
public interface KafkaAuthenticationResolver {

    Authentication resolve(ConsumerRecord<?, ?> record);
}