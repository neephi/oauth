package io.github.neephi.iamrisk.webflux;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ReactiveWebSocketStepUpHandlerTest {

    @Test
    void passesProtectedMessageToHandlerWhenStepUpEvidenceIsSatisfied() {
        WebSocketMessage message = mock(WebSocketMessage.class);
        WebSocketSession session = sessionWithMessages(message);
        AtomicInteger processed = new AtomicInteger();
        ReactiveWebSocketStepUpHandler handler = handler(
                (ignoredSession, ignoredContext) -> Mono.just(authentication(true)),
                (ignoredSession, candidate) -> candidate == message,
                processed);

        StepVerifier.create(handler.handle(session)).verifyComplete();

        assertEquals(1, processed.get());
        verify(session, never()).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void rejectsProtectedMessageBeforeHandlerAndClosesWhenStepUpIsInsufficient() {
        WebSocketMessage message = mock(WebSocketMessage.class);
        WebSocketSession session = sessionWithMessages(message);
        AtomicInteger processed = new AtomicInteger();
        ReactiveWebSocketStepUpHandler handler = handler(
                (ignoredSession, ignoredContext) -> Mono.just(authentication(false)),
                (ignoredSession, candidate) -> candidate == message,
                processed);

        StepVerifier.create(handler.handle(session)).verifyComplete();

        assertEquals(0, processed.get());
        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void closesWhenProtectedMessageHasNoVerifiedAuthentication() {
        WebSocketMessage message = mock(WebSocketMessage.class);
        WebSocketSession session = sessionWithMessages(message);
        AtomicInteger processed = new AtomicInteger();
        ReactiveWebSocketStepUpHandler handler = handler(
                (ignoredSession, ignoredContext) -> Mono.empty(),
                (ignoredSession, candidate) -> candidate == message,
                processed);

        StepVerifier.create(handler.handle(session)).verifyComplete();

        assertEquals(0, processed.get());
        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void doesNotResolveAuthenticationForUnprotectedMessage() {
        WebSocketMessage message = mock(WebSocketMessage.class);
        WebSocketSession session = sessionWithMessages(message);
        AtomicInteger processed = new AtomicInteger();
        AtomicInteger resolutions = new AtomicInteger();
        ReactiveWebSocketStepUpHandler handler = handler(
                (ignoredSession, ignoredContext) -> {
                    resolutions.incrementAndGet();
                    return Mono.empty();
                },
                (ignoredSession, ignoredMessage) -> false,
                processed);

        StepVerifier.create(handler.handle(session)).verifyComplete();

        assertEquals(1, processed.get());
        assertEquals(0, resolutions.get());
        verify(session, never()).close(CloseStatus.POLICY_VIOLATION);
    }

    @Test
    void closesWhenWebSocketPolicyEvaluationFails() {
        WebSocketMessage message = mock(WebSocketMessage.class);
        WebSocketSession session = sessionWithMessages(message);
        AtomicInteger processed = new AtomicInteger();
        ReactiveWebSocketStepUpHandler handler = handler(
                (ignoredSession, ignoredContext) -> Mono.just(authentication(true)),
                (ignoredSession, ignoredMessage) -> {
                    throw new IllegalStateException("policy unavailable");
                },
                processed);

        StepVerifier.create(handler.handle(session)).verifyComplete();

        assertEquals(0, processed.get());
        verify(session).close(CloseStatus.POLICY_VIOLATION);
    }

    private static ReactiveWebSocketStepUpHandler handler(
            ReactiveWebSocketAuthenticationResolver authenticationResolver,
            ReactiveWebSocketStepUpPolicy stepUpPolicy,
            AtomicInteger processed) {
        WebSocketHandler delegate = guardedSession -> guardedSession.receive()
                .doOnNext(ignoredMessage -> processed.incrementAndGet())
                .then();
        return new ReactiveWebSocketStepUpHandler(
                delegate,
                new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA"))),
                authenticationResolver,
                stepUpPolicy);
    }

    private static WebSocketSession sessionWithMessages(WebSocketMessage... messages) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn("test-session");
        when(session.receive()).thenReturn(Flux.fromArray(messages));
        when(session.close(CloseStatus.POLICY_VIOLATION)).thenReturn(Mono.empty());
        return session;
    }

    private static UsernamePasswordAuthenticationToken authentication(boolean stepUp) {
        List<SimpleGrantedAuthority> authorities = stepUp
                ? List.of(new SimpleGrantedAuthority("AMR_MFA"))
                : List.of();
        return UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", authorities);
    }
}