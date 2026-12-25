package io.github.neephi.iamrisk.spring;

import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.Authentication;

/** Authentication evidence and trusted transport metadata for a step-up check. */
public record StepUpContext(Authentication authentication, String transport, Map<String, Object> attributes) {

    public StepUpContext {
        Objects.requireNonNull(transport, "transport");
        if (transport.isBlank()) {
            throw new IllegalArgumentException("transport must not be blank");
        }
        attributes = Map.copyOf(Objects.requireNonNull(attributes, "attributes"));
    }
}