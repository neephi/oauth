package io.github.neephi.iamrisk.grpc;

import io.github.neephi.iamrisk.spring.RequireStepUp;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@FunctionalInterface
public interface GrpcStepUpMethodPolicy {

    boolean requiresStepUp(String fullMethodName);

    static GrpcStepUpMethodPolicy annotatedService(String grpcServiceName, Class<?> serviceImplementation) {
        Objects.requireNonNull(grpcServiceName, "grpcServiceName");
        Objects.requireNonNull(serviceImplementation, "serviceImplementation");
        if (grpcServiceName.isBlank()) {
            throw new IllegalArgumentException("grpcServiceName must not be blank");
        }

        Set<String> protectedMethodNames = Arrays.stream(serviceImplementation.getMethods())
                .filter(method -> method.isAnnotationPresent(RequireStepUp.class))
                .map(method -> normalize(method.getName()))
                .collect(Collectors.toUnmodifiableSet());

        return fullMethodName -> {
            if (fullMethodName == null || !fullMethodName.startsWith(grpcServiceName + "/")) {
                return false;
            }
            int separator = fullMethodName.lastIndexOf('/');
            return separator >= 0 && protectedMethodNames.contains(normalize(fullMethodName.substring(separator + 1)));
        };
    }

    private static String normalize(String methodName) {
        return methodName.replace("_", "").toLowerCase(Locale.ROOT);
    }
}