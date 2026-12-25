package io.github.neephi.iamrisk.grpc;

import io.grpc.Context;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import org.springframework.security.core.Authentication;

@FunctionalInterface
public interface GrpcAuthenticationResolver {

    Authentication resolve(ServerCall<?, ?> call, Metadata headers);

    static GrpcAuthenticationResolver fromContext(Context.Key<Authentication> authenticationKey) {
        return (call, headers) -> authenticationKey.get();
    }
}