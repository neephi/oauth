package io.github.neephi.iamrisk.webflux;

import org.springframework.security.core.Authentication;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

/** Resolves verified authentication for a WebSocket message from trusted server-side context. */
@FunctionalInterface
public interface ReactiveWebSocketAuthenticationResolver {

    Mono<Authentication> resolve(WebSocketSession session, ContextView contextView);
}