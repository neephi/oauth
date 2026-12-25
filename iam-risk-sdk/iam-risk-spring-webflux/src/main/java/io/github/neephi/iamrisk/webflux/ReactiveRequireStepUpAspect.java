package io.github.neephi.iamrisk.webflux;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import java.util.Map;
import java.util.Objects;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.reactivestreams.Publisher;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.context.ContextView;

@Aspect
public final class ReactiveRequireStepUpAspect {

    private final StepUpGuard stepUpGuard;
    private final ReactiveAuthenticationResolver authenticationResolver;

    public ReactiveRequireStepUpAspect(
            StepUpGuard stepUpGuard, ReactiveAuthenticationResolver authenticationResolver) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
        this.authenticationResolver = Objects.requireNonNull(authenticationResolver, "authenticationResolver");
    }

    @Around("@annotation(io.github.neephi.iamrisk.spring.RequireStepUp)")
    public Object requireStepUp(ProceedingJoinPoint joinPoint) throws Throwable {
        Class<?> returnType = ((MethodSignature) joinPoint.getSignature()).getMethod().getReturnType();
        if (!Publisher.class.isAssignableFrom(returnType)) {
            return joinPoint.proceed();
        }

        String method = ((MethodSignature) joinPoint.getSignature()).getMethod().toGenericString();
        if (Mono.class.isAssignableFrom(returnType)) {
            return Mono.deferContextual(contextView -> authentication(contextView)
                    .flatMap(authentication -> {
                        enforce(authentication, method);
                        return proceedAsMono(joinPoint);
                    }));
        }

        return Flux.deferContextual(contextView -> authentication(contextView)
                .flatMapMany(authentication -> {
                    enforce(authentication, method);
                    return proceedAsFlux(joinPoint);
                }));
    }

    private Mono<Authentication> authentication(ContextView contextView) {
        return Objects.requireNonNull(authenticationResolver.resolve(contextView), "resolved authentication publisher")
                .switchIfEmpty(Mono.error(new AuthenticationCredentialsNotFoundException(
                        "Authentication is required for a step-up-protected reactive operation")));
    }

    private void enforce(Authentication authentication, String method) {
        try {
            stepUpGuard.requireSatisfied(authentication, "webflux", Map.of("method", method));
        } catch (io.github.neephi.iamrisk.spring.StepUpRequiredException exception) {
            throw new ReactiveStepUpRequiredException();
        }
    }

    private static <T> Mono<T> proceedAsMono(ProceedingJoinPoint joinPoint) {
        try {
            Object result = joinPoint.proceed();
            if (result instanceof Publisher<?> publisher) {
                @SuppressWarnings("unchecked")
                Publisher<T> typedPublisher = (Publisher<T>) publisher;
                return Mono.from(typedPublisher);
            }
            return Mono.error(new IllegalStateException("A @RequireStepUp reactive method must return a Publisher"));
        } catch (Throwable exception) {
            return Mono.error(exception);
        }
    }

    private static <T> Flux<T> proceedAsFlux(ProceedingJoinPoint joinPoint) {
        try {
            Object result = joinPoint.proceed();
            if (result instanceof Publisher<?> publisher) {
                @SuppressWarnings("unchecked")
                Publisher<T> typedPublisher = (Publisher<T>) publisher;
                return Flux.from(typedPublisher);
            }
            return Flux.error(new IllegalStateException("A @RequireStepUp reactive method must return a Publisher"));
        } catch (Throwable exception) {
            return Flux.error(exception);
        }
    }
}