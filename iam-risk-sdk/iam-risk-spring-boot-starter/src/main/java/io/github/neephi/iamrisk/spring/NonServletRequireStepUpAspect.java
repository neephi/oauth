package io.github.neephi.iamrisk.spring;

import java.util.Map;
import java.util.Objects;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** Enforces the method annotation when a call is not handled by a Servlet or reactive adapter. */
@Aspect
public final class NonServletRequireStepUpAspect {

    private final StepUpGuard stepUpGuard;

    public NonServletRequireStepUpAspect(StepUpGuard stepUpGuard) {
        this.stepUpGuard = Objects.requireNonNull(stepUpGuard, "stepUpGuard");
    }

    @Around("@annotation(io.github.neephi.iamrisk.spring.RequireStepUp)")
    public Object requireStepUp(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (isReactivePublisher(signature.getMethod().getReturnType())
                || isServletRequestAttributes(requestAttributes)) {
            return joinPoint.proceed();
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        stepUpGuard.requireSatisfied(
                authentication,
                "spring-aop",
                Map.of("method", signature.getMethod().toGenericString()));
        return joinPoint.proceed();
    }

    private static boolean isReactivePublisher(Class<?> type) {
        if (type == null) {
            return false;
        }
        if ("org.reactivestreams.Publisher".equals(type.getName())) {
            return true;
        }
        for (Class<?> interfaceType : type.getInterfaces()) {
            if (isReactivePublisher(interfaceType)) {
                return true;
            }
        }
        return isReactivePublisher(type.getSuperclass());
    }

    private static boolean isServletRequestAttributes(RequestAttributes requestAttributes) {
        return requestAttributes != null
                && requestAttributes.getClass().getName()
                        .equals("org.springframework.web.context.request.ServletRequestAttributes");
    }
}