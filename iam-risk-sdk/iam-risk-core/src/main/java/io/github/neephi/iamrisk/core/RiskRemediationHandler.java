package io.github.neephi.iamrisk.core;

import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Action;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Remediation;
import java.util.Objects;

/**
 * Application-provided implementation of one deterministic remediation action.
 * Handlers should enforce application controls only; identity-provider administration
 * and human approval remain outside the SDK.
 */
public interface RiskRemediationHandler {

    Action action();

    Outcome handle(Command command);

    record Command(RiskRemediationContext context, Remediation remediation) {
        public Command {
            Objects.requireNonNull(context, "context");
            Objects.requireNonNull(remediation, "remediation");
        }
    }

    record Outcome(Result result, String reasonCode) {
        public Outcome {
            Objects.requireNonNull(result, "result");
            if (reasonCode == null || !reasonCode.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
                throw new IllegalArgumentException("reasonCode must be a short lowercase code");
            }
        }
    }

    enum Result {
        APPLIED,
        APPROVAL_REQUIRED,
        NOT_APPLICABLE
    }
}