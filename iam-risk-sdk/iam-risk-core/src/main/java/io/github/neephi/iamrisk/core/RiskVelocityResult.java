package io.github.neephi.iamrisk.core;

/** Result of recording an idempotent velocity event. */
public record RiskVelocityResult(boolean duplicate, long distinctMembersInWindow) {

    public RiskVelocityResult {
        if (distinctMembersInWindow < 0) {
            throw new IllegalArgumentException("distinctMembersInWindow must not be negative");
        }
    }
}