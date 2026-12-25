package io.github.neephi.iamrisk.integration;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.integration.channel.DirectChannel;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class StepUpChannelInterceptorTest {

    @Test
    void permitsInboundMessageWhenResolvedAuthenticationMeetsPolicy() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));
        StepUpChannelInterceptor interceptor = new StepUpChannelInterceptor(
                new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA"))),
                message -> authentication);
        var message = MessageBuilder.withPayload("command").build();

        assertSame(message, interceptor.preSend(message, new DirectChannel()));
    }

    @Test
    void rejectsMessageBeforeChannelProcessingWhenStepUpIsMissing() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", List.of());
        StepUpChannelInterceptor interceptor = new StepUpChannelInterceptor(
                new StepUpGuard(context -> false),
                message -> authentication);

        assertThrows(
                StepUpRequiredException.class,
                () -> interceptor.preSend(MessageBuilder.withPayload("command").build(), new DirectChannel()));
    }
}