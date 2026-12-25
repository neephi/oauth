package io.github.neephi.iamrisk.rabbitmq;

import org.springframework.amqp.core.Message;

/** Selects delivered RabbitMQ messages whose listener operation requires step-up evidence. */
@FunctionalInterface
public interface RabbitStepUpPolicy {

    boolean requiresStepUp(Message message);
}