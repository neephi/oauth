package io.github.neephi.iamrisk.kafka;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import java.util.List;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class KafkaStepUpRecordInterceptorTest {

    private final ConsumerRecord<String, String> record = new ConsumerRecord<>("payments", 2, 17L, "key", "payload");
    @SuppressWarnings("unchecked")
    private final Consumer<String, String> consumer = mock(Consumer.class);

    @Test
    void allowsProtectedRecordWhenResolvedAuthenticationHasRequiredEvidence() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));
        var interceptor = new KafkaStepUpRecordInterceptor<String, String>(
                new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA"))),
                ignored -> authentication,
                ignored -> true);

        assertSame(record, interceptor.intercept(record, consumer));
    }

    @Test
    void rejectsProtectedRecordBeforeListenerWhenStepUpIsMissing() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", List.of());
        var interceptor = new KafkaStepUpRecordInterceptor<String, String>(
                new StepUpGuard(context -> false),
                ignored -> authentication,
                ignored -> true);

        assertThrows(StepUpRequiredException.class, () -> interceptor.intercept(record, consumer));
    }

    @Test
    void failsClosedWhenProtectedRecordHasNoVerifiedAuthentication() {
        var interceptor = new KafkaStepUpRecordInterceptor<String, String>(
                new StepUpGuard(context -> true),
                ignored -> null,
                ignored -> true);

        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> interceptor.intercept(record, consumer));
    }

    @Test
    void leavesUnprotectedRecordAloneWithoutResolvingAuthentication() {
        KafkaAuthenticationResolver resolver = mock(KafkaAuthenticationResolver.class);
        var interceptor = new KafkaStepUpRecordInterceptor<String, String>(
                new StepUpGuard(context -> false), resolver, ignored -> false);

        assertSame(record, interceptor.intercept(record, consumer));

        verify(resolver, never()).resolve(record);
    }
}