package io.github.neephi.iamrisk.spring;

import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskRemediationExecutor;
import io.github.neephi.iamrisk.core.RiskRemediationHandler;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner;
import io.github.neephi.iamrisk.core.RiskSignalsProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@EnableConfigurationProperties(IamRiskProperties.class)
@EnableAspectJAutoProxy
@Import(ServletStepUpAutoConfiguration.class)
public class IamRiskAutoConfiguration {

    @Bean
    @ConditionalOnBean(RiskSignalsProvider.class)
    @ConditionalOnMissingBean
    IamRiskDecisionAgent iamRiskDecisionAgent(IamRiskProperties properties) {
        return new IamRiskDecisionAgent(properties.getStepUpThreshold());
    }

    @Bean
    @ConditionalOnMissingBean
    RiskRemediationPlanner riskRemediationPlanner() {
        return RiskRemediationPlanner.defaults();
    }

    @Bean
    @ConditionalOnMissingBean
    RiskRemediationExecutor riskRemediationExecutor(
            RiskRemediationPlanner planner,
            ObjectProvider<RiskRemediationHandler> handlers) {
        return new RiskRemediationExecutor(planner, handlers.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean
    StepUpEvidenceEvaluator stepUpEvidenceEvaluator(IamRiskProperties properties) {
        return context -> context.authentication().getAuthorities().stream()
                .anyMatch(authority -> properties.getMfaAuthority().equals(authority.getAuthority()));
    }

    @Bean
    @ConditionalOnMissingBean
    StepUpGuard stepUpGuard(StepUpEvidenceEvaluator evaluator) {
        return new StepUpGuard(evaluator);
    }

    @Bean
    @ConditionalOnMissingBean
    NonServletRequireStepUpAspect nonServletRequireStepUpAspect(StepUpGuard stepUpGuard) {
        return new NonServletRequireStepUpAspect(stepUpGuard);
    }
}