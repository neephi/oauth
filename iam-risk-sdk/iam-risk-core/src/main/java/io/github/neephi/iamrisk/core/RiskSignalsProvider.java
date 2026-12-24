package io.github.neephi.iamrisk.core;

@FunctionalInterface
public interface RiskSignalsProvider {

    RiskSignals getSignals(RiskContext context);
}