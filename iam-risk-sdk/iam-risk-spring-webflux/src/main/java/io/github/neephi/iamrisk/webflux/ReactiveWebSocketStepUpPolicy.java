package io.github.neephi.iamrisk.webflux;

import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;

/**
 * Selects inbound WebSocket messages that require verified step-up evidence. Implementations must not
 * consume or mutate a message payload because the application handler still needs to read it.
 */
@FunctionalInterface
public interface ReactiveWebSocketStepUpPolicy {

    boolean requiresStepUp(WebSocketSession session, WebSocketMessage message);
}