package io.github.neephi.iamrisk.rabbitmq;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.security.core.Authentication;

/** Resolves verified authentication for a delivered message; message headers are not trusted by default. */
@FunctionalInterface
public interface RabbitAuthenticationResolver {

    /** The channel may be {@code null} when the listener container does not expose it. */
    Authentication resolve(Message message, Channel channel);
}