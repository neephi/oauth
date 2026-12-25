package io.github.neephi.iamrisk.webflux;

import io.github.neephi.iamrisk.spring.IamRiskProperties;
import io.github.neephi.iamrisk.spring.StepUpAuthorizationManager;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Emits a reactive HTTP ACR/max-age challenge only for explicitly marked step-up denials. */
public final class ReactiveStepUpAccessDeniedHandler implements ServerAccessDeniedHandler {

    private final String requiredAcr;
    private final long maxAgeSeconds;

    public ReactiveStepUpAccessDeniedHandler(IamRiskProperties properties) {
        Objects.requireNonNull(properties, "properties");
        this.requiredAcr = properties.getStepUpAcr();
        this.maxAgeSeconds = properties.getStepUpMaxAge().toSeconds();
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, AccessDeniedException denied) {
        if (denied instanceof ReactiveStepUpRequiredException
                || Boolean.TRUE.equals(exchange.getAttribute(StepUpAuthorizationManager.REQUEST_ATTRIBUTE))) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            exchange.getResponse().getHeaders().set(
                    HttpHeaders.WWW_AUTHENTICATE,
                    "Bearer error=\"insufficient_user_authentication\", acr_values=\""
                            + requiredAcr + "\", max_age=\"" + maxAgeSeconds + "\"");
            exchange.getResponse().getHeaders().setCacheControl("no-store");
        } else {
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
        }
        return exchange.getResponse().setComplete();
    }
}