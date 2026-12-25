package io.github.neephi.iamrisk.core;

/**
 * Optional storage port for idempotent IAM activity events and sliding-window features.
 * Implementations scope event IDs by tenant, count distinct members, and include the window start.
 * Identifiers supplied to this port should already be opaque or keyed pseudonyms.
 */
public interface RiskVelocityStore {

    RiskVelocityResult recordEvent(RiskVelocityEvent event, long windowMillis, long retentionMillis);

    long countWindow(
            String tenantKey,
            String subjectKey,
            String metric,
            long nowEpochMillis,
            long windowMillis);
}