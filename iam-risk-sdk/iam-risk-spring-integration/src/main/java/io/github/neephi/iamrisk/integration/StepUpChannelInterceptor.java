package io.github.neephi.iamrisk.integration;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import java.util.Map;
import java.util.Objects;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.ChannelInterceptor;

/** Attach to a protected inbound channel, such as a Spring Integration TCP gateway channel. */
public final class StepUpChannelInterceptor implements ChannelInterceptor {

    private final StepUpGuard stepUpGuard;
    private final MessageAuthenticationResolver authenticationResolver;

    public StepUpChannelInterceptor(
            StepUpGuard stepUpGuard, MessageAuthenticationResolver authenticationResolver) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
        this.authenticationResolver = Objects.requireNonNull(authenticationResolver, "authenticationResolver");
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        Objects.requireNonNull(message, "message");
        stepUpGuard.requireSatisfied(
                authenticationResolver.resolve(message),
                "spring-integration",
                Map.of(
                        "messageId", String.valueOf(message.getHeaders().getId()),
                        "payloadType", message.getPayload().getClass().getName(),
                        "channelType", channel.getClass().getName()));
        return message;
    }
}