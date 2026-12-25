package io.github.neephi.iamrisk.webflux;

import io.github.neephi.iamrisk.spring.StepUpGuard;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;

@AutoConfiguration
@ConditionalOnClass(ReactiveSecurityContextHolder.class)
@EnableAspectJAutoProxy
public class WebFluxStepUpAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ReactiveAuthenticationResolver reactiveAuthenticationResolver() {
        return contextView -> ReactiveSecurityContextHolder.getContext()
                .map(securityContext -> securityContext.getAuthentication());
    }

    @Bean
    @ConditionalOnMissingBean
    ReactiveWebSocketAuthenticationResolver reactiveWebSocketAuthenticationResolver(
            ReactiveAuthenticationResolver authenticationResolver) {
        return (session, contextView) -> authenticationResolver.resolve(contextView);
    }

    @Bean
    @ConditionalOnMissingBean
    ReactiveRequireStepUpAspect reactiveRequireStepUpAspect(
            StepUpGuard stepUpGuard, ReactiveAuthenticationResolver authenticationResolver) {
        return new ReactiveRequireStepUpAspect(stepUpGuard, authenticationResolver);
    }

    @Bean
    @ConditionalOnMissingBean
    ReactiveStepUpAuthorizationManager reactiveStepUpAuthorizationManager(StepUpGuard stepUpGuard) {
        return new ReactiveStepUpAuthorizationManager(stepUpGuard);
    }

    @Bean
    @ConditionalOnMissingBean
    ReactiveStepUpAccessDeniedHandler reactiveStepUpAccessDeniedHandler(
            io.github.neephi.iamrisk.spring.IamRiskProperties properties) {
        return new ReactiveStepUpAccessDeniedHandler(properties);
    }
}