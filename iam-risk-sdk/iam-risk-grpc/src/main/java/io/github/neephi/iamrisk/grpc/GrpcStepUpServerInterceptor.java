package io.github.neephi.iamrisk.grpc;

import io.github.neephi.iamrisk.spring.IamRiskProperties;
import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.github.neephi.iamrisk.spring.StepUpRequiredException;
import io.grpc.Context;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/** Enforces step-up on explicitly selected gRPC methods before the service handler is invoked. */
public final class GrpcStepUpServerInterceptor implements ServerInterceptor {

    public static final Context.Key<Authentication> AUTHENTICATION_CONTEXT_KEY =
            Context.key("iam-risk-authentication");

    private static final Metadata.Key<String> REQUIRED_ACR =
            Metadata.Key.of("iam-step-up-acr", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> REQUIRED_MAX_AGE =
            Metadata.Key.of("iam-step-up-max-age", Metadata.ASCII_STRING_MARSHALLER);

    private final StepUpGuard stepUpGuard;
    private final GrpcAuthenticationResolver authenticationResolver;
    private final GrpcStepUpMethodPolicy methodPolicy;
    private final String requiredAcr;
    private final long maxAgeSeconds;

    public GrpcStepUpServerInterceptor(
            StepUpGuard stepUpGuard,
            GrpcAuthenticationResolver authenticationResolver,
            GrpcStepUpMethodPolicy methodPolicy,
            IamRiskProperties properties) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
        this.authenticationResolver = Objects.requireNonNull(authenticationResolver, "authenticationResolver");
        this.methodPolicy = Objects.requireNonNull(methodPolicy, "methodPolicy");
        Objects.requireNonNull(properties, "properties");
        this.requiredAcr = properties.getStepUpAcr();
        this.maxAgeSeconds = properties.getStepUpMaxAge().toSeconds();
    }

    @Override
    public <RequestT, ResponseT> ServerCall.Listener<RequestT> interceptCall(
            ServerCall<RequestT, ResponseT> call,
            Metadata headers,
            ServerCallHandler<RequestT, ResponseT> next) {
        String fullMethodName = call.getMethodDescriptor().getFullMethodName();
        if (!methodPolicy.requiresStepUp(fullMethodName)) {
            return next.startCall(call, headers);
        }

        Authentication authentication;
        try {
            authentication = authenticationResolver.resolve(call, headers);
        } catch (RuntimeException exception) {
            return reject(call, Status.UNAUTHENTICATED.withDescription("Unable to resolve authentication"), new Metadata());
        }

        try {
            stepUpGuard.requireSatisfied(authentication, "grpc", Map.of("method", fullMethodName));
        } catch (AuthenticationCredentialsNotFoundException exception) {
            return reject(call, Status.UNAUTHENTICATED.withDescription("Authentication is required"), new Metadata());
        } catch (StepUpRequiredException exception) {
            Metadata challenge = new Metadata();
            challenge.put(REQUIRED_ACR, requiredAcr);
            challenge.put(REQUIRED_MAX_AGE, Long.toString(maxAgeSeconds));
            challenge.put(Metadata.Key.of("cache-control", Metadata.ASCII_STRING_MARSHALLER), "no-store");
            return reject(call, Status.PERMISSION_DENIED.withDescription("Step-up authentication is required"), challenge);
        } catch (AccessDeniedException exception) {
            return reject(call, Status.PERMISSION_DENIED.withDescription("Request denied"), new Metadata());
        }

        return withAuthentication(authentication, () -> {
            ServerCall.Listener<RequestT> delegate = next.startCall(call, headers);
            return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(delegate) {
                @Override
                public void onMessage(RequestT message) {
                    runWithAuthentication(authentication, () -> super.onMessage(message));
                }

                @Override
                public void onHalfClose() {
                    runWithAuthentication(authentication, super::onHalfClose);
                }

                @Override
                public void onCancel() {
                    runWithAuthentication(authentication, super::onCancel);
                }

                @Override
                public void onComplete() {
                    runWithAuthentication(authentication, super::onComplete);
                }

                @Override
                public void onReady() {
                    runWithAuthentication(authentication, super::onReady);
                }
            };
        });
    }

    private static void runWithAuthentication(Authentication authentication, Runnable action) {
        withAuthentication(authentication, () -> {
            action.run();
            return null;
        });
    }

    private static <T> T withAuthentication(Authentication authentication, Supplier<T> action) {
        SecurityContext previousContext = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            return action.get();
        } finally {
            SecurityContextHolder.setContext(previousContext);
        }
    }

    private static <RequestT, ResponseT> ServerCall.Listener<RequestT> reject(
            ServerCall<RequestT, ResponseT> call, Status status, Metadata trailers) {
        call.close(status, trailers);
        return new ServerCall.Listener<>() {};
    }
}