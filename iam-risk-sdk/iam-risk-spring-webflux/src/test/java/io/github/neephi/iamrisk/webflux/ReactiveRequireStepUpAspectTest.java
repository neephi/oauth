package io.github.neephi.iamrisk.webflux;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.neephi.iamrisk.spring.IamRiskAutoConfiguration;
import io.github.neephi.iamrisk.spring.RequireStepUp;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ReactiveRequireStepUpAspectTest {

    @Test
    void monoMethodIsNotInvokedBeforeSubscriptionAndRequiresStepUp() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestConfiguration.class)) {
            ReactiveOperations operations = context.getBean(ReactiveOperations.class);
            AtomicInteger invocations = context.getBean(AtomicInteger.class);
            Mono<String> result = operations.confirm();

            assertEquals(0, invocations.get());
            StepVerifier.create(result.contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication(false))))
                    .expectError(ReactiveStepUpRequiredException.class)
                    .verify();
            assertEquals(0, invocations.get());
        }
    }

    @Test
    void fluxMethodRunsAfterVerifiedAuthenticationAndPreservesElements() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestConfiguration.class)) {
            ReactiveOperations operations = context.getBean(ReactiveOperations.class);
            AtomicInteger invocations = context.getBean(AtomicInteger.class);
            Flux<String> result = operations.stream();

            assertEquals(0, invocations.get());
            StepVerifier.create(result.contextWrite(ReactiveSecurityContextHolder.withAuthentication(authentication(true))))
                    .expectNext("one", "two")
                    .verifyComplete();
            assertEquals(1, invocations.get());
        }
    }

    @Test
    void failsClosedWhenReactiveSecurityContextIsMissing() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestConfiguration.class)) {
            ReactiveOperations operations = context.getBean(ReactiveOperations.class);

            StepVerifier.create(operations.confirm())
                    .expectError(AuthenticationCredentialsNotFoundException.class)
                    .verify();
        }
    }

    private static UsernamePasswordAuthenticationToken authentication(boolean stepUp) {
        List<SimpleGrantedAuthority> authorities = stepUp
                ? List.of(new SimpleGrantedAuthority("AMR_MFA"))
                : List.of();
        return UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", authorities);
    }

    @Configuration(proxyBeanMethods = false)
    @Import({IamRiskAutoConfiguration.class, WebFluxStepUpAutoConfiguration.class})
    static class TestConfiguration {

        @Bean
        AtomicInteger invocations() {
            return new AtomicInteger();
        }

        @Bean
        ReactiveOperations reactiveOperations(AtomicInteger invocations) {
            return new ReactiveOperations(invocations);
        }
    }

    static class ReactiveOperations {

        private final AtomicInteger invocations;

        ReactiveOperations(AtomicInteger invocations) {
            this.invocations = invocations;
        }

        @RequireStepUp
        public Mono<String> confirm() {
            invocations.incrementAndGet();
            return Mono.just("confirmed");
        }

        @RequireStepUp
        public Flux<String> stream() {
            invocations.incrementAndGet();
            return Flux.just("one", "two");
        }
    }
}