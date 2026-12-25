package io.github.neephi.iamrisk.spring;

import java.util.Map;
import java.util.Objects;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;

/** Transport-neutral step-up enforcement for non-Servlet integrations and application code. */
public final class StepUpGuard {

    private final StepUpEvidenceEvaluator evaluator;

    public StepUpGuard(StepUpEvidenceEvaluator evaluator) {
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
    }

    public void requireSatisfied(Authentication authentication, String transport, Map<String, Object> attributes) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException(
                    "Authentication is required for a step-up-protected operation");
        }

        StepUpContext context = new StepUpContext(authentication, transport, attributes);
        boolean satisfied;
        try {
            satisfied = evaluator.isSatisfied(context);
        } catch (RuntimeException exception) {
            throw new AccessDeniedException("Unable to verify step-up authentication", exception);
        }

        if (!satisfied) {
            throw new StepUpRequiredException("Step-up authentication is required");
        }
    }
}