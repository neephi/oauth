package io.github.neephi.iamrisk.spring;

import org.springframework.security.access.AccessDeniedException;

/** Indicates that authentication is present but does not meet the required assurance level. */
public class StepUpRequiredException extends AccessDeniedException {

    public StepUpRequiredException(String message) {
        super(message);
    }
}