package io.github.neephi.iamrisk.core;

import io.github.neephi.iamrisk.core.RiskRemediationHandler.Command;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Outcome;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Result;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Action;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Remediation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Executes explicitly registered application-level remediation handlers for a risk decision. */
public final class RiskRemediationExecutor {

    private final RiskRemediationPlanner planner;
    private final Map<Action, RiskRemediationHandler> handlers;

    public RiskRemediationExecutor(List<RiskRemediationHandler> handlers) {
        this(RiskRemediationPlanner.defaults(), handlers);
    }

    public RiskRemediationExecutor(
            RiskRemediationPlanner planner,
            List<RiskRemediationHandler> handlers) {
        this.planner = Objects.requireNonNull(planner, "planner");
        EnumMap<Action, RiskRemediationHandler> byAction = new EnumMap<>(Action.class);
        for (RiskRemediationHandler handler : Objects.requireNonNull(handlers, "handlers")) {
            Objects.requireNonNull(handler, "handler");
            Action action = Objects.requireNonNull(handler.action(), "handler action");
            if (byAction.putIfAbsent(action, handler) != null) {
                throw new IllegalArgumentException("Multiple remediation handlers registered for " + action);
            }
        }
        this.handlers = Collections.unmodifiableMap(byAction);
    }

    /**
     * Executes only registered handlers for findings in the deterministic decision.
     * Handlers should use the context's {@code eventId} for idempotency if this method may be retried.
     */
    public List<Execution> execute(RiskRemediationContext context, RiskDecision decision) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(decision, "decision");

        List<Execution> executions = new ArrayList<>();
        for (Remediation remediation : planner.plan(decision)) {
            RiskRemediationHandler handler = handlers.get(remediation.action());
            if (handler == null) {
                executions.add(new Execution(remediation, Status.NOT_CONFIGURED, "handler-not-registered"));
                continue;
            }

            try {
                Outcome outcome = Objects.requireNonNull(
                        handler.handle(new Command(context, remediation)), "handler outcome");
                executions.add(new Execution(remediation, Status.from(outcome.result()), outcome.reasonCode()));
            } catch (RuntimeException exception) {
                executions.add(new Execution(remediation, Status.FAILED, "handler-failed"));
            }
        }
        return List.copyOf(executions);
    }

    public record Execution(Remediation remediation, Status status, String reasonCode) {
        public Execution {
            Objects.requireNonNull(remediation, "remediation");
            Objects.requireNonNull(status, "status");
            if (reasonCode == null || !reasonCode.matches("[a-z0-9][a-z0-9._-]{0,63}")) {
                throw new IllegalArgumentException("reasonCode must be a short lowercase code");
            }
        }
    }

    public enum Status {
        APPLIED,
        APPROVAL_REQUIRED,
        NOT_APPLICABLE,
        NOT_CONFIGURED,
        FAILED;

        private static Status from(Result result) {
            return switch (result) {
                case APPLIED -> APPLIED;
                case APPROVAL_REQUIRED -> APPROVAL_REQUIRED;
                case NOT_APPLICABLE -> NOT_APPLICABLE;
            };
        }
    }
}