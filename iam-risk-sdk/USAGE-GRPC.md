# gRPC server step-up usage

`iam-risk-grpc` provides a server interceptor for selected gRPC service methods. It is currently `0.3.2-SNAPSHOT` source and is not yet available from Maven Central. Use these coordinates only after that release is published.

## Dependencies

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-spring-boot-starter:0.3.2")
    implementation("io.github.neephi:iam-risk-grpc:0.3.2")
}
```

## Configure the server interceptor

Configure an authentication interceptor first. It must validate credentials and place the resulting verified `Authentication` in the gRPC `Context` key before step-up runs. Do not derive identity or MFA from unverified client metadata.

```java
@Bean
ServerInterceptor grpcStepUpInterceptor(
        StepUpGuard guard,
        IamRiskProperties properties,
        PaymentGrpcService paymentService) {
    return new GrpcStepUpServerInterceptor(
            guard,
            GrpcAuthenticationResolver.fromContext(
                    GrpcStepUpServerInterceptor.AUTHENTICATION_CONTEXT_KEY),
            GrpcStepUpMethodPolicy.annotatedService(
                    PaymentGrpc.SERVICE_NAME,
                    AopUtils.getTargetClass(paymentService)),
            properties);
}
```

Annotate the public generated-service implementation method:

```java
@RequireStepUp
@Override
public void confirmTransfer(ConfirmTransferRequest request,
        StreamObserver<ConfirmTransferResponse> responseObserver) {
    // The operation runs only after the gRPC interceptor accepts assurance.
}
```

Install the interceptor on the server and make sure authentication is established before it runs:

```java
Server server = ServerBuilder.forPort(port)
        .addService(paymentService)
        .intercept(grpcStepUpInterceptor)
        .build()
        .start();
```

Use the generated fully qualified service name, such as `PaymentGrpc.SERVICE_NAME`, and inspect the server's interceptor composition to preserve authentication-before-step-up ordering. `GrpcStepUpMethodPolicy.annotatedService` uses `@RequireStepUp` on the implementation to select RPC methods.

## Client behavior and outcomes

Missing authentication returns `UNAUTHENTICATED`. Insufficient step-up returns `PERMISSION_DENIED` with `iam-step-up-acr` and `iam-step-up-max-age` trailers; hard denials return `PERMISSION_DENIED` without a step-up challenge. The client must read those trailers, complete the identity-provider flow, and retry. The SDK does not implement a gRPC client-side login flow or perform MFA.