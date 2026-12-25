package io.github.neephi.iamrisk.integration;

import org.springframework.messaging.Message;
import org.springframework.security.core.Authentication;

@FunctionalInterface
public interface MessageAuthenticationResolver {

    Authentication resolve(Message<?> message);
}