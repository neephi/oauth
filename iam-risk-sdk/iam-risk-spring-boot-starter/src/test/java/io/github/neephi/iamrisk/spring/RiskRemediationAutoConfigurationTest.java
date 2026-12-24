package io.github.neephi.iamrisk.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskContext;
import io.github.neephi.iamrisk.core.RiskRemediationContext;
import io.github.neephi.iamrisk.core.RiskRemediationExecutor;
import io.github.neephi.iamrisk.core.RiskRemediationHandler;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Command;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Outcome;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Result;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Action;
import io.github.neephi.iamrisk.core.RiskSignals;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class RiskRemediationAutoConfigurationTest {

    @Test
    void wiresApplicationHandlersIntoExecutor() {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(TestConfiguration.class)) {
            var decision = new IamRiskDecisionAgent().evaluate(
                    new RiskSignals(10, 5, false, false, false, 0, false, 0, 0, 0, 0));

            List<RiskRemediationExecutor.Execution> results = context.getBean(RiskRemediationExecutor.class)
                    .execute(new RiskRemediationContext(
                            "evt-1", new RiskContext("tenant-a", "subject-a"), "source-hmac", null, null), decision);

            assertEquals(1, results.size());
            assertEquals(RiskRemediationExecutor.Status.APPLIED, results.getFirst().status());
            assertEquals("source-throttled", results.getFirst().reasonCode());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import(IamRiskAutoConfiguration.class)
    static class TestConfiguration {

        @Bean
        RiskRemediationHandler sourceThrottlingHandler() {
            return new RiskRemediationHandler() {
                @Override
                public Action action() {
                    return Action.BLOCK_SOURCE_ON_PROTECTED_APIS_WITHOUT_ACCOUNT_LOCKOUT;
                }

                @Override
                public Outcome handle(Command command) {
                    return new Outcome(Result.APPLIED, "source-throttled");
                }
            };
        }
    }
}