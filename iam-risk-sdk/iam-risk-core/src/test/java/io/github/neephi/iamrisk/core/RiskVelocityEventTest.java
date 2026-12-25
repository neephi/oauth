package io.github.neephi.iamrisk.core;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RiskVelocityEventTest {

    @Test
    void requiresOpaqueTextIdentifiersAndNonNegativeEventTime() {
        assertThrows(IllegalArgumentException.class,
                () -> new RiskVelocityEvent("tenant", "subject", "metric", "event", "member", -1));
        assertThrows(IllegalArgumentException.class,
                () -> new RiskVelocityEvent(" ", "subject", "metric", "event", "member", 1));
        assertThrows(IllegalArgumentException.class,
                () -> new RiskVelocityEvent("tenant", "subject", "metric", "event", "member".repeat(43), 1));
    }
}