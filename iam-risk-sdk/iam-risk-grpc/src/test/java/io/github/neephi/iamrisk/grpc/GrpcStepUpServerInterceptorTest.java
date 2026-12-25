package io.github.neephi.iamrisk.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.neephi.iamrisk.spring.IamRiskProperties;
import io.github.neephi.iamrisk.spring.RequireStepUp;
import io.github.neephi.iamrisk.spring.StepUpGuard;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.Status;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class GrpcStepUpServerInterceptorTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @SuppressWarnings("unchecked")
    void deniesAnnotatedMethodWithStepUpChallengeBeforeCallingHandler() {
        ServerCall<Object, Object> call = serverCall("example.Payment/ConfirmTransfer");
        Metadata headers = new Metadata();
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);
        var authentication = UsernamePasswordAuthenticationToken.authenticated("subject", "n/a", List.of());
        GrpcStepUpServerInterceptor interceptor = new GrpcStepUpServerInterceptor(
                new StepUpGuard(context -> false),
                (serverCall, requestHeaders) -> authentication,
                method -> method.equals("example.Payment/ConfirmTransfer"),
                new IamRiskProperties());

        interceptor.interceptCall(call, headers, next);

        ArgumentCaptor<Status> status = ArgumentCaptor.forClass(Status.class);
        ArgumentCaptor<Metadata> trailers = ArgumentCaptor.forClass(Metadata.class);
        verify(call).close(status.capture(), trailers.capture());
        assertEquals(Status.Code.PERMISSION_DENIED, status.getValue().getCode());
        assertEquals("gold", trailers.getValue().get(Metadata.Key.of(
                "iam-step-up-acr", Metadata.ASCII_STRING_MARSHALLER)));
        assertEquals("300", trailers.getValue().get(Metadata.Key.of(
                "iam-step-up-max-age", Metadata.ASCII_STRING_MARSHALLER)));
        verify(next, never()).startCall(call, headers);
    }

    @Test
    @SuppressWarnings("unchecked")
    void startsSelectedMethodWhenStepUpIsSatisfied() {
        ServerCall<Object, Object> call = serverCall("example.Payment/ConfirmTransfer");
        Metadata headers = new Metadata();
        ServerCallHandler<Object, Object> next = mock(ServerCallHandler.class);
        AtomicReference<org.springframework.security.core.Authentication> authenticationSeenByHandler =
                new AtomicReference<>();
        ServerCall.Listener<Object> expectedListener = new ServerCall.Listener<>() {
            @Override
            public void onHalfClose() {
                authenticationSeenByHandler.set(SecurityContextHolder.getContext().getAuthentication());
            }
        };
        when(next.startCall(call, headers)).thenReturn(expectedListener);
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "subject", "n/a", List.of(new SimpleGrantedAuthority("AMR_MFA")));
        GrpcStepUpServerInterceptor interceptor = new GrpcStepUpServerInterceptor(
                new StepUpGuard(context -> context.authentication().getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("AMR_MFA"))),
                (serverCall, requestHeaders) -> authentication,
                method -> true,
                new IamRiskProperties());

        ServerCall.Listener<Object> interceptedListener = interceptor.interceptCall(call, headers, next);
        assertNotSame(expectedListener, interceptedListener);
        interceptedListener.onHalfClose();
        assertEquals(authentication, authenticationSeenByHandler.get());
        verify(call, never()).close(any(), any());
    }

    @Test
    void mapsAnnotatedJavaServiceMethodsToGrpcNames() {
        GrpcStepUpMethodPolicy policy = GrpcStepUpMethodPolicy.annotatedService(
                "example.Payment", PaymentService.class);

        org.junit.jupiter.api.Assertions.assertTrue(policy.requiresStepUp("example.Payment/ConfirmTransfer"));
        org.junit.jupiter.api.Assertions.assertFalse(policy.requiresStepUp("example.Payment/GetStatus"));
        org.junit.jupiter.api.Assertions.assertFalse(policy.requiresStepUp("example.Other/ConfirmTransfer"));
    }

    @SuppressWarnings("unchecked")
    private static ServerCall<Object, Object> serverCall(String fullMethodName) {
        ServerCall<Object, Object> call = mock(ServerCall.class);
        MethodDescriptor<Object, Object> descriptor = mock(MethodDescriptor.class);
        when(descriptor.getFullMethodName()).thenReturn(fullMethodName);
        when(call.getMethodDescriptor()).thenReturn(descriptor);
        return call;
    }

    static class PaymentService {

        @RequireStepUp
        public void confirmTransfer() {}

        public void getStatus() {}
    }
}