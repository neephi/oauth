package io.github.neephi.iamrisk.core;

import java.util.Objects;

/** Trusted, minimal identifiers supplied by the consuming application for remediation. */
public record RiskRemediationContext(
        String eventId,
        RiskContext riskContext,
        String sourceKey,
        String workloadId,
        String resourceId) {

    public RiskRemediationContext {
        if (eventId == null || !eventId.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new IllegalArgumentException("eventId must be 1-128 safe identifier characters");
        }
        Objects.requireNonNull(riskContext, "riskContext");
        sourceKey = validateOptionalIdentifier("sourceKey", sourceKey);
        workloadId = validateOptionalIdentifier("workloadId", workloadId);
        resourceId = validateOptionalIdentifier("resourceId", resourceId);
    }

    private static String validateOptionalIdentifier(String name, String value) {
        if (value != null && !value.matches("[A-Za-z0-9._:@/-]{1,256}")) {
            throw new IllegalArgumentException(name + " must be a short safe identifier when provided");
        }
        return value;
    }
}