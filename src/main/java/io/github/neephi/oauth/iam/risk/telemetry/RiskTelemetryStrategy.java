package io.github.neephi.oauth.iam.risk.telemetry;

import io.github.neephi.oauth.iam.risk.RiskTelemetryEvent;
import java.util.List;

public interface RiskTelemetryStrategy {

    boolean supports(RiskTelemetryEvent.Type type);

    List<Long> record(String tenantId, RiskTelemetryEvent event, long timestamp);
}