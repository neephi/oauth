package io.github.neephi.iamrisk.spring;

import io.github.neephi.iamrisk.core.RiskContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;

@FunctionalInterface
public interface RiskContextResolver {

    RiskContext resolve(Authentication authentication, HttpServletRequest request);
}