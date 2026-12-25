package io.github.neephi.iamrisk.webflux;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.neephi.iamrisk.spring.IamRiskProperties;
import io.github.neephi.iamrisk.spring.StepUpAuthorizationManager;
import io.github.neephi.iamrisk.spring.StepUpGuard;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.server.authorization.AuthorizationContext;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ReactiveStepUpAuthorizationManagerTest {

    @Test
    void routeManagerMarksOnlyInsufficientStepUpAsChallengeable() {
        StepUpGuard guard = new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA")));
        ReactiveStepUpAuthorizationManager manager = new ReactiveStepUpAuthorizationManager(guard);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/payments/confirm").build());
        AuthorizationContext authorizationContext = new AuthorizationContext(exchange);
        var noMfa = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", java.util.List.of());

        StepVerifier.create(manager.authorize(Mono.just(noMfa), authorizationContext))
                .assertNext(decision -> assertFalse(decision.isGranted()))
                .verifyComplete();

        assertEquals(Boolean.TRUE, exchange.getAttribute(StepUpAuthorizationManager.REQUEST_ATTRIBUTE));
    }

    @Test
    void routeManagerAllowsEvidenceAndDoesNotMarkChallenge() {
        StepUpGuard guard = new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA")));
        ReactiveStepUpAuthorizationManager manager = new ReactiveStepUpAuthorizationManager(guard);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/payments/confirm").build());
        var mfa = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", java.util.List.of(new SimpleGrantedAuthority("AMR_MFA")));

        StepVerifier.create(manager.authorize(Mono.just(mfa), new AuthorizationContext(exchange)))
                .assertNext(decision -> assertTrue(decision.isGranted()))
                .verifyComplete();

        assertNull(exchange.getAttribute(StepUpAuthorizationManager.REQUEST_ATTRIBUTE));
    }

    @Test
    void reactiveDeniedHandlerChallengesOnlyMarkedStepUpDenials() {
        ReactiveStepUpAccessDeniedHandler handler = new ReactiveStepUpAccessDeniedHandler(new IamRiskProperties());
        MockServerWebExchange stepUpExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/payments/confirm").build());
        stepUpExchange.getAttributes().put(StepUpAuthorizationManager.REQUEST_ATTRIBUTE, Boolean.TRUE);
        handler.handle(stepUpExchange, new AccessDeniedException("step-up required")).block();

        assertEquals(HttpStatus.UNAUTHORIZED, stepUpExchange.getResponse().getStatusCode());
        assertTrue(stepUpExchange.getResponse().getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)
                .contains("acr_values=\"gold\""));
        assertEquals("no-store", stepUpExchange.getResponse().getHeaders().getCacheControl());

        MockServerWebExchange methodStepUpExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/payments/confirm").build());
        handler.handle(methodStepUpExchange, new ReactiveStepUpRequiredException()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, methodStepUpExchange.getResponse().getStatusCode());

        MockServerWebExchange deniedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/admin").build());
        handler.handle(deniedExchange, new AccessDeniedException("forbidden")).block();
        assertEquals(HttpStatus.FORBIDDEN, deniedExchange.getResponse().getStatusCode());
    }
}