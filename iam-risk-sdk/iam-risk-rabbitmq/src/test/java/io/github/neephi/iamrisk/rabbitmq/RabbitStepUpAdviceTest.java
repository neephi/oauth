package io.github.neephi.iamrisk.rabbitmq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rabbitmq.client.Channel;
import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class RabbitStepUpAdviceTest {

    private final MessageProperties properties = new MessageProperties();
    private final Message message = new Message("command".getBytes(StandardCharsets.UTF_8), properties);
    private final Channel channel = mock(Channel.class);
    private final MethodInvocation invocation = mock(MethodInvocation.class);

    @Test
    void proceedsWhenProtectedMessageHasRequiredEvidence() throws Throwable {
        properties.setReceivedExchange("commands");
        properties.setReceivedRoutingKey("payments.confirm");
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));
        var advice = new RabbitStepUpAdvice(
                new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA"))),
                (ignoredMessage, ignoredChannel) -> authentication,
                ignoredMessage -> true);
        when(invocation.getArguments()).thenReturn(new Object[] {message, channel});
        when(invocation.proceed()).thenReturn("processed");

        assertEquals("processed", advice.invoke(invocation));

        verify(invocation).proceed();
    }

    @Test
    void rejectsProtectedMessageBeforeListenerWhenStepUpIsMissing() throws Throwable {
        var authentication = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", List.of());
        var advice = new RabbitStepUpAdvice(
                new StepUpGuard(context -> false),
                (ignoredMessage, ignoredChannel) -> authentication,
                ignoredMessage -> true);
        when(invocation.getArguments()).thenReturn(new Object[] {message, channel});

        assertThrows(StepUpRequiredException.class, () -> advice.invoke(invocation));

        verify(invocation, never()).proceed();
    }

    @Test
    void failsClosedWhenProtectedMessageHasNoVerifiedAuthentication() throws Throwable {
        var advice = new RabbitStepUpAdvice(new StepUpGuard(context -> true), (ignoredMessage, ignoredChannel) -> null, ignoredMessage -> true);
        when(invocation.getArguments()).thenReturn(new Object[] {message, channel});

        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> advice.invoke(invocation));

        verify(invocation, never()).proceed();
    }

    @Test
    void doesNotResolveAuthenticationForUnprotectedMessage() throws Throwable {
        RabbitAuthenticationResolver resolver = mock(RabbitAuthenticationResolver.class);
        var advice = new RabbitStepUpAdvice(new StepUpGuard(context -> false), resolver, ignoredMessage -> false);
        when(invocation.getArguments()).thenReturn(new Object[] {message, channel});
        when(invocation.proceed()).thenReturn("processed");

        assertEquals("processed", advice.invoke(invocation));

        verify(resolver, never()).resolve(message, channel);
    }

    @Test
    void rejectsAdviceInvocationWithoutAnAmqpMessage() {
        var advice = new RabbitStepUpAdvice(new StepUpGuard(context -> true), (ignoredMessage, ignoredChannel) -> null, ignoredMessage -> true);
        when(invocation.getArguments()).thenReturn(new Object[] {"not a broker message"});

        assertThrows(IllegalStateException.class, () -> advice.invoke(invocation));
    }
}