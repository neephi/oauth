package io.github.neephi.iamrisk.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.neephi.iamrisk.core.RiskDecision.Finding;
import io.github.neephi.iamrisk.core.RiskDecision.Recommendation;
import io.github.neephi.iamrisk.core.RiskDecision.Threat;
import io.github.neephi.iamrisk.core.RiskRemediationExecutor.Status;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Command;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Outcome;
import io.github.neephi.iamrisk.core.RiskRemediationHandler.Result;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Action;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RiskRemediationExecutorTest {

    @Test
    void executesRegisteredHandlersForAllFiveDeterministicThreatActions() {
        List<Command> commands = new ArrayList<>();
        List<RiskRemediationHandler> handlers = List.of(
                handler(Action.BLOCK_SOURCE_ON_PROTECTED_APIS_WITHOUT_ACCOUNT_LOCKOUT,
                        Result.APPLIED, "source-limited", commands),
                handler(Action.REQUIRE_MFA_FOR_SUSPICIOUS_SESSION,
                        Result.APPLIED, "step-up-required", commands),
                handler(Action.DENY_RUNAWAY_WORKLOAD_REQUESTS,
                        Result.APPLIED, "workload-throttled", commands),
                handler(Action.DENY_PRIVILEGED_REQUEST_PENDING_HUMAN_REVIEW,
                        Result.APPROVAL_REQUIRED, "owner-review-required", commands),
                handler(Action.REQUIRE_ALTERNATE_FACTOR,
                        Result.NOT_APPLICABLE, "no-interactive-factor", commands));
        RiskRemediationContext context = new RiskRemediationContext(
                "evt-123", new RiskContext("tenant-a", "subject-a"), "src-hmac-1", "client-a", "grant-a");

        List<RiskRemediationExecutor.Execution> results = new RiskRemediationExecutor(handlers)
                .execute(context, decisionWithAllThreats());

        assertEquals(List.of(Status.APPLIED, Status.APPLIED, Status.APPLIED,
                        Status.APPROVAL_REQUIRED, Status.NOT_APPLICABLE),
                results.stream().map(RiskRemediationExecutor.Execution::status).toList());
        assertEquals(5, commands.size());
        assertTrue(commands.stream().allMatch(command -> command.context().equals(context)));
        assertEquals(List.of(Action.BLOCK_SOURCE_ON_PROTECTED_APIS_WITHOUT_ACCOUNT_LOCKOUT,
                        Action.REQUIRE_MFA_FOR_SUSPICIOUS_SESSION,
                        Action.DENY_RUNAWAY_WORKLOAD_REQUESTS,
                        Action.DENY_PRIVILEGED_REQUEST_PENDING_HUMAN_REVIEW,
                        Action.REQUIRE_ALTERNATE_FACTOR),
                results.stream().map(result -> result.remediation().action()).toList());
    }

    @Test
    void reportsUnconfiguredActionsAndReturnsNoActionsForAnEmptyDecision() {
        RiskRemediationExecutor executor = new RiskRemediationExecutor(List.of());

        List<RiskRemediationExecutor.Execution> results = executor.execute(
                remediationContext(), decision(Threat.CREDENTIAL_STUFFING));

        assertEquals(Status.NOT_CONFIGURED, results.getFirst().status());
        assertEquals("handler-not-registered", results.getFirst().reasonCode());
        assertTrue(executor.execute(remediationContext(), new RiskDecision(0, false, List.of(), "test", "v1"))
                .isEmpty());
    }

    @Test
    void recordsHandlerFailureAndContinuesWithOtherThreats() {
        RiskRemediationHandler failed = new RiskRemediationHandler() {
            @Override
            public Action action() {
                return Action.BLOCK_SOURCE_ON_PROTECTED_APIS_WITHOUT_ACCOUNT_LOCKOUT;
            }

            @Override
            public Outcome handle(Command command) {
                throw new IllegalStateException("private implementation detail");
            }
        };
        RiskRemediationHandler succeeding = handler(
                Action.REQUIRE_MFA_FOR_SUSPICIOUS_SESSION, Result.APPLIED, "step-up-required", new ArrayList<>());

        List<RiskRemediationExecutor.Execution> results = new RiskRemediationExecutor(List.of(failed, succeeding))
                .execute(remediationContext(), decision(Threat.CREDENTIAL_STUFFING, Threat.SESSION_HIJACKING));

        assertEquals(List.of(Status.FAILED, Status.APPLIED),
                results.stream().map(RiskRemediationExecutor.Execution::status).toList());
        assertEquals("handler-failed", results.getFirst().reasonCode());
    }

    @Test
    void rejectsDuplicateHandlersForOneAction() {
        RiskRemediationHandler first = handler(
                Action.REQUIRE_ALTERNATE_FACTOR, Result.APPLIED, "applied", new ArrayList<>());
        RiskRemediationHandler second = handler(
                Action.REQUIRE_ALTERNATE_FACTOR, Result.APPLIED, "applied", new ArrayList<>());

        assertThrows(IllegalArgumentException.class, () -> new RiskRemediationExecutor(List.of(first, second)));
    }

    @Test
    void validatesEventAndOptionalIdentifiersInRemediationContext() {
        assertThrows(IllegalArgumentException.class, () -> new RiskRemediationContext(
                "bad event id", new RiskContext("tenant-a", "subject-a"), null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new RiskRemediationContext(
                "evt-1", new RiskContext("tenant-a", "subject-a"), "raw source\n", null, null));
    }

    private static RiskRemediationHandler handler(
            Action action, Result result, String reasonCode, List<Command> commands) {
        return new RiskRemediationHandler() {
            @Override
            public Action action() {
                return action;
            }

            @Override
            public Outcome handle(Command command) {
                commands.add(command);
                return new Outcome(result, reasonCode);
            }
        };
    }

    private static RiskRemediationContext remediationContext() {
        return new RiskRemediationContext(
                "evt-123", new RiskContext("tenant-a", "subject-a"), null, null, null);
    }

    private static RiskDecision decisionWithAllThreats() {
        return decision(Threat.values());
    }

    private static RiskDecision decision(Threat... threats) {
        List<Finding> findings = java.util.Arrays.stream(threats)
                .map(threat -> new Finding(threat, 0.95, recommendation(threat), "test-finding"))
                .toList();
        return new RiskDecision(0.95, true, findings, "test-agent", "v1");
    }

    private static Recommendation recommendation(Threat threat) {
        return switch (threat) {
            case CREDENTIAL_STUFFING -> Recommendation.RATE_LIMIT_SOURCE_AND_SUPPRESS_ACCOUNT_LOCKOUT;
            case SESSION_HIJACKING -> Recommendation.STEP_UP_AND_REVIEW_SESSION;
            case NHI_RUNAWAY -> Recommendation.THROTTLE_CLIENT_AND_ALERT_OWNER;
            case PRIVILEGE_ESCALATION -> Recommendation.HOLD_PRIVILEGE_CHANGE_FOR_APPROVAL;
            case MFA_FATIGUE -> Recommendation.STOP_PUSHES_AND_USE_ALTERNATE_FACTOR;
        };
    }
}