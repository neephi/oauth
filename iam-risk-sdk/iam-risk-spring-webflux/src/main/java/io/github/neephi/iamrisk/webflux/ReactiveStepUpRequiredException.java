package io.github.neephi.iamrisk.webflux;

import io.github.neephi.iamrisk.spring.StepUpRequiredException;

/** Step-up denial marker recognized by the WebFlux challenge handler. */
public final class ReactiveStepUpRequiredException extends StepUpRequiredException {

    public ReactiveStepUpRequiredException() {
        super("Step-up authentication is required");
    }
}