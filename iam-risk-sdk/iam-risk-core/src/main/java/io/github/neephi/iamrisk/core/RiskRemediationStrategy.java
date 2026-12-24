package io.github.neephi.iamrisk.core;

import io.github.neephi.iamrisk.core.RiskDecision.Threat;

public interface RiskRemediationStrategy {

    Threat threat();

    RiskRemediationPlanner.Action action();
}