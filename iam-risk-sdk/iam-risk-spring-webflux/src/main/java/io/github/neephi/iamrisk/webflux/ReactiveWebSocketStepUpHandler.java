package io.github.neephi.iamrisk.webflux;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.reactivestreams.Publisher;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.reactive.socket.CloseStatus;
import org.springframework.web.reactive.socket.HandshakeInfo;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

/** Guards selected inbound WebSocket messages before they reach the application handler. */
public final class ReactiveWebSocketStepUpHandler implements WebSocketHandler {

    private final WebSocketHandler delegate;
    private final StepUpGuard stepUpGuard;
    private final ReactiveWebSocketAuthenticationResolver authenticationResolver;
    private final ReactiveWebSocketStepUpPolicy stepUpPolicy;

    public ReactiveWebSocketStepUpHandler(
            WebSocketHandler delegate,
            StepUpGuard stepUpGuard,
            ReactiveWebSocketAuthenticationResolver authenticationResolver,
            ReactiveWebSocketStepUpPolicy stepUpPolicy) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
        this.authenticationResolver = Objects.requireNonNull(authenticationResolver, "authenticationResolver");
        this.stepUpPolicy = Objects.requireNonNull(stepUpPolicy, "stepUpPolicy");
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        GuardedWebSocketSession guardedSession = new GuardedWebSocketSession(
                Objects.requireNonNull(session, "session"));
        return delegate.handle(guardedSession).onErrorResume(guardedSession::closeAfterDenial);
    }

    private final class GuardedWebSocketSession implements WebSocketSession {

        private final WebSocketSession delegateSession;
        private final AtomicBoolean closeStarted = new AtomicBoolean();

        private GuardedWebSocketSession(WebSocketSession delegateSession) {
            this.delegateSession = delegateSession;
        }

        @Override
        public String getId() {
            return delegateSession.getId();
        }

        @Override
        public HandshakeInfo getHandshakeInfo() {
            return delegateSession.getHandshakeInfo();
        }

        @Override
        public DataBufferFactory bufferFactory() {
            return delegateSession.bufferFactory();
        }

        @Override
        public Map<String, Object> getAttributes() {
            return delegateSession.getAttributes();
        }

        @Override
        public Flux<WebSocketMessage> receive() {
            return Flux.deferContextual(contextView -> delegateSession.receive()
                    .concatMap(message -> authorize(message, contextView).thenReturn(message)));
        }

        @Override
        public Mono<Void> send(Publisher<WebSocketMessage> messages) {
            return delegateSession.send(messages);
        }

        @Override
        public boolean isOpen() {
            return delegateSession.isOpen();
        }

        @Override
        public Mono<Void> close() {
            return delegateSession.close();
        }

        @Override
        public Mono<Void> close(CloseStatus status) {
            return delegateSession.close(status);
        }

        @Override
        public Mono<CloseStatus> closeStatus() {
            return delegateSession.closeStatus();
        }

        @Override
        public WebSocketMessage textMessage(String payload) {
            return delegateSession.textMessage(payload);
        }

        @Override
        public WebSocketMessage binaryMessage(Function<DataBufferFactory, DataBuffer> payloadFactory) {
            return delegateSession.binaryMessage(payloadFactory);
        }

        @Override
        public WebSocketMessage pingMessage(Function<DataBufferFactory, DataBuffer> payloadFactory) {
            return delegateSession.pingMessage(payloadFactory);
        }

        @Override
        public WebSocketMessage pongMessage(Function<DataBufferFactory, DataBuffer> payloadFactory) {
            return delegateSession.pongMessage(payloadFactory);
        }

        private Mono<Void> authorize(WebSocketMessage message, ContextView contextView) {
            boolean required;
            try {
                required = stepUpPolicy.requiresStepUp(delegateSession, message);
            } catch (RuntimeException exception) {
                return closeBeforeFail(new AccessDeniedException(
                        "Unable to evaluate reactive WebSocket step-up policy", exception));
            }
            if (!required) {
                return Mono.empty();
            }

            return Mono.defer(() -> Objects.requireNonNull(
                            authenticationResolver.resolve(delegateSession, contextView),
                            "resolved authentication publisher"))
                    .switchIfEmpty(Mono.error(new AuthenticationCredentialsNotFoundException(
                            "Authentication is required for a step-up-protected WebSocket message")))
                    .doOnNext(authentication -> enforce(authentication, delegateSession.getId()))
                    .then()
                    .onErrorMap(StepUpRequiredException.class, ignored -> new ReactiveStepUpRequiredException())
                    .onErrorResume(this::closeBeforeFail);
        }

        private void enforce(Authentication authentication, String sessionId) {
            stepUpGuard.requireSatisfied(
                    authentication,
                    "websocket",
                    Map.of("sessionId", Objects.toString(sessionId, "")));
        }

        private Mono<Void> closeBeforeFail(Throwable failure) {
            if (!isSecurityDenial(failure)) {
                return Mono.error(failure);
            }
            return requestPolicyViolationClose().then(Mono.error(failure));
        }

        private Mono<Void> closeAfterDenial(Throwable failure) {
            if (!isSecurityDenial(failure)) {
                return Mono.error(failure);
            }
            return requestPolicyViolationClose();
        }

        private Mono<Void> requestPolicyViolationClose() {
            if (!closeStarted.compareAndSet(false, true)) {
                return Mono.empty();
            }
            return delegateSession.close(CloseStatus.POLICY_VIOLATION).onErrorResume(ignored -> Mono.empty());
        }

        private boolean isSecurityDenial(Throwable failure) {
            return failure instanceof AuthenticationException || failure instanceof AccessDeniedException;
        }
    }
}