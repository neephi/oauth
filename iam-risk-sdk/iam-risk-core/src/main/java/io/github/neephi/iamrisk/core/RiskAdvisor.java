package io.github.neephi.iamrisk.core;

public interface RiskAdvisor {

    RiskAdvisory advise(RiskSignals signals, RiskDecision deterministicDecision);
}