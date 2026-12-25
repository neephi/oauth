package io.github.neephi.iamrisk.spring;

import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskSignalsProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
class ServletStepUpAutoConfiguration {

    @Bean
    @ConditionalOnBean({RiskSignalsProvider.class, RiskContextResolver.class, IamRiskDecisionAgent.class})
    @ConditionalOnMissingBean
    RiskAwareAuthorizationManager riskAwareAuthorizationManager(
            RiskSignalsProvider signalsProvider,
            RiskContextResolver contextResolver,
            IamRiskDecisionAgent decisionAgent,
            IamRiskProperties properties) {
        return new RiskAwareAuthorizationManager(
                signalsProvider, contextResolver, decisionAgent, properties.getMfaAuthority());
    }

    @Bean
    @ConditionalOnClass(AuthorizationManager.class)
    @ConditionalOnMissingBean
    StepUpAuthenticationEvaluator stepUpAuthenticationEvaluator(IamRiskProperties properties) {
        return (authentication, request) -> authentication.getAuthorities().stream()
                .anyMatch(authority -> properties.getMfaAuthority().equals(authority.getAuthority()));
    }

    @Bean
    @ConditionalOnClass(AuthorizationManager.class)
    @ConditionalOnMissingBean
    StepUpAuthorizationManager stepUpAuthorizationManager(StepUpAuthenticationEvaluator evaluator) {
        return new StepUpAuthorizationManager(evaluator);
    }

    @Bean
    @ConditionalOnClass(name = "org.aspectj.lang.annotation.Aspect")
    @ConditionalOnMissingBean
    RequireStepUpAspect requireStepUpAspect(StepUpAuthenticationEvaluator evaluator) {
        return new RequireStepUpAspect(evaluator);
    }

    @Bean
    @ConditionalOnMissingBean
    StepUpAccessDeniedHandler stepUpAccessDeniedHandler(IamRiskProperties properties) {
        return new StepUpAccessDeniedHandler(properties);
    }
}