package io.github.neephi.iamrisk.webflux;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import io.github.neephi.iamrisk.spring.StepUpAuthorizationManager;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.ReactiveAuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.server.authorization.AuthorizationContext;
import reactor.core.publisher.Mono;

/** Reactive route-level step-up authorization; attach it to selected WebFlux matchers. */
public final class ReactiveStepUpAuthorizationManager
        implements ReactiveAuthorizationManager<AuthorizationContext> {

    private final StepUpGuard stepUpGuard;

    public ReactiveStepUpAuthorizationManager(StepUpGuard stepUpGuard) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
    }

    @Override
    public Mono<AuthorizationResult> authorize(
            Mono<Authentication> authentication, AuthorizationContext context) {
        return authentication
                .map(current -> authorize(current, context))
                .map(decision -> (AuthorizationResult) decision)
                .defaultIfEmpty(new AuthorizationDecision(false));
    }

    private AuthorizationDecision authorize(Authentication authentication, AuthorizationContext context) {
        String path = context.getExchange().getRequest().getPath().value();
        try {
            stepUpGuard.requireSatisfied(authentication, "webflux-route", Map.of("path", path));
            return new AuthorizationDecision(true);
        } catch (StepUpRequiredException exception) {
            context.getExchange().getAttributes().put(StepUpAuthorizationManager.REQUEST_ATTRIBUTE, Boolean.TRUE);
        } catch (AuthenticationCredentialsNotFoundException | AccessDeniedException exception) {
            return new AuthorizationDecision(false);
        }
        return new AuthorizationDecision(false);
    }
}