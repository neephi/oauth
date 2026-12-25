package io.github.neephi.iamrisk.spring;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class StepUpGuardTest {

    private final StepUpGuard guard = new StepUpGuard(
            context -> context.authentication().getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA")));

    @Test
    void allowsVerifiedStepUpEvidenceForAnyNamedTransport() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));

        assertDoesNotThrow(() -> guard.requireSatisfied(authentication, "tcp", Map.of("operation", "transfer")));
    }

    @Test
    void deniesMissingStepUpEvidence() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", List.of());

        assertThrows(
                StepUpRequiredException.class,
                () -> guard.requireSatisfied(authentication, "tcp", Map.of()));
    }

    @Test
    void rejectsMissingAuthentication() {
        assertThrows(
                AuthenticationCredentialsNotFoundException.class,
                () -> guard.requireSatisfied(null, "grpc", Map.of()));
    }

    @Test
    void failsClosedWhenEvidenceEvaluationThrows() {
        StepUpGuard failingGuard = new StepUpGuard(context -> {
            throw new IllegalStateException("identity evidence service unavailable");
        });
        var authentication = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", List.of());

        assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> failingGuard.requireSatisfied(authentication, "grpc", Map.of()));
    }
}