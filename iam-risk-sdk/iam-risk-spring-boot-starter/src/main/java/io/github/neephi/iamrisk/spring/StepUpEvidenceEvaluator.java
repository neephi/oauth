package io.github.neephi.iamrisk.spring;

@FunctionalInterface
public interface StepUpEvidenceEvaluator {

    boolean isSatisfied(StepUpContext context);
}