package io.github.neephi.iamrisk.rabbitmq;

import com.rabbitmq.client.Channel;
import io.github.neephi.iamrisk.spring.StepUpGuard;
import java.util.Map;
import java.util.Objects;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.amqp.core.Message;

/** Advice for a Rabbit listener container; checks selected deliveries before invoking the listener. */
public final class RabbitStepUpAdvice implements MethodInterceptor {

    private final StepUpGuard stepUpGuard;
    private final RabbitAuthenticationResolver authenticationResolver;
    private final RabbitStepUpPolicy stepUpPolicy;

    public RabbitStepUpAdvice(
            StepUpGuard stepUpGuard,
            RabbitAuthenticationResolver authenticationResolver,
            RabbitStepUpPolicy stepUpPolicy) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
        this.authenticationResolver = Objects.requireNonNull(authenticationResolver, "authenticationResolver");
        this.stepUpPolicy = Objects.requireNonNull(stepUpPolicy, "stepUpPolicy");
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Objects.requireNonNull(invocation, "invocation");
        Object[] arguments = invocation.getArguments();
        Message message = findMessage(arguments);
        if (message == null) {
            throw new IllegalStateException("RabbitStepUpAdvice must be attached to a Rabbit message listener");
        }
        if (!stepUpPolicy.requiresStepUp(message)) {
            return invocation.proceed();
        }

        Channel channel = findChannel(arguments);
        var properties = message.getMessageProperties();
        stepUpGuard.requireSatisfied(
                authenticationResolver.resolve(message, channel),
                "rabbitmq",
                Map.of(
                        "exchange", Objects.toString(properties.getReceivedExchange(), ""),
                        "routingKey", Objects.toString(properties.getReceivedRoutingKey(), ""),
                        "redelivered", Boolean.TRUE.equals(properties.getRedelivered())));
        return invocation.proceed();
    }

    private static Message findMessage(Object[] arguments) {
        for (Object argument : arguments) {
            if (argument instanceof Message message) {
                return message;
            }
        }
        return null;
    }

    private static Channel findChannel(Object[] arguments) {
        for (Object argument : arguments) {
            if (argument instanceof Channel channel) {
                return channel;
            }
        }
        return null;
    }
}