package io.github.neephi.iamrisk.webflux;

import org.springframework.security.core.Authentication;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

@FunctionalInterface
public interface ReactiveAuthenticationResolver {

    Mono<Authentication> resolve(ContextView contextView);
}