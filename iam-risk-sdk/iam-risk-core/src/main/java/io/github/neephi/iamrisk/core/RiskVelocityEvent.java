package io.github.neephi.iamrisk.core;

import java.util.Objects;

/**
 * A trusted, pseudonymized observation to store for velocity analysis.
 * Identifier fields should be opaque or keyed hashes, not raw credentials or personal data.
 */
public record RiskVelocityEvent(
        String tenantKey,
        String subjectKey,
        String metric,
        String eventId,
        String memberKey,
        long occurredAtEpochMillis) {

    public RiskVelocityEvent {
        requireText(tenantKey, "tenantKey");
        requireText(subjectKey, "subjectKey");
        requireText(metric, "metric");
        requireText(eventId, "eventId");
        requireText(memberKey, "memberKey");
        if (occurredAtEpochMillis < 0) {
            throw new IllegalArgumentException("occurredAtEpochMillis must not be negative");
        }
    }

    private static void requireText(String value, String name) {
        if (Objects.requireNonNull(value, name).isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        if (value.length() > 128) {
            throw new IllegalArgumentException(name + " must not exceed 128 characters");
        }
    }
}