# Core Java usage

`iam-risk-core` is framework-independent. It evaluates trusted features supplied by the consuming application; it does not collect authentication events, infer missing telemetry, or perform authorization on its own.

## Dependency

The published artifact is `0.3.1` and requires Java 25.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.neephi:iam-risk-core:0.3.1")
}
```

```xml
<dependency>
    <groupId>io.github.neephi</groupId>
    <artifactId>iam-risk-core</artifactId>
    <version>0.3.1</version>
</dependency>
```

## Evaluate risk signals

Create `RiskSignals` from trusted, current feature data, then evaluate it with `IamRiskDecisionAgent`:

```java
import io.github.neephi.iamrisk.core.IamRiskDecisionAgent;
import io.github.neephi.iamrisk.core.RiskDecision;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner;
import io.github.neephi.iamrisk.core.RiskSignals;
import java.util.List;

RiskSignals signals = new RiskSignals(
        12, 6, false, false, false,
        0, false, 0, 0, 0, 0);

RiskDecision decision = new IamRiskDecisionAgent().evaluate(signals);
List<RiskRemediationPlanner.Remediation> plan =
        RiskRemediationPlanner.defaults().plan(decision);

System.out.println("Score: " + decision.score());
System.out.println("Step-up required: " + decision.stepUpRequired());
decision.findings().forEach(System.out::println);
plan.forEach(System.out::println);
```

The sample values trigger the credential-stuffing finding: at least 10 failed logins from one source and at least 5 distinct accounts in five minutes. The exact signal conditions are:

| Threat | Signal condition | Finding behavior |
| --- | --- | --- |
| Credential stuffing | At least 10 failed logins and 5 distinct accounts from one source within 5 minutes. | Score `0.92`; recommend source-scoped throttling, not locking victim accounts. |
| Session hijacking | Impossible travel, or both a new ASN and a new device. | Score `0.96` or `0.78`; recommend step-up and session review. |
| OAuth/NHI runaway | At least 50 token exchanges in 5 minutes, or unusual scopes. | Score `0.78`–`0.97`; recommend workload throttling and owner alerting. |
| Privilege escalation | At least 3 privileged actions in 5 minutes, or any sensitive grant. | Score `0.95`; recommend holding the change for human review. |
| MFA fatigue | At least 5 push attempts and 3 denials in 15 minutes. | Score `0.95`; recommend stopping pushes and requiring an alternate factor. |

By default, the overall decision sets `stepUpRequired` when its highest finding score is at least `0.75`. These rules are deterministic; they are not a trained model.

## Use the remediation plan

`RiskRemediationPlanner` describes application controls. It does not execute them. In `0.3.1`, applications can explicitly invoke `RiskRemediationExecutor` with their own handlers from a trusted workflow.

```java
import io.github.neephi.iamrisk.core.RiskRemediationHandler;
import io.github.neephi.iamrisk.core.RiskRemediationPlanner.Action;

final class SourceThrottleHandler implements RiskRemediationHandler {
    private final ProtectedApiThrottle throttle;

    SourceThrottleHandler(ProtectedApiThrottle throttle) {
        this.throttle = throttle;
    }

    @Override
    public Action action() {
        return Action.BLOCK_SOURCE_ON_PROTECTED_APIS_WITHOUT_ACCOUNT_LOCKOUT;
    }

    @Override
    public Outcome handle(Command command) {
        String sourceKey = command.context().sourceKey();
        if (sourceKey == null) {
            return new Outcome(Result.NOT_APPLICABLE, "source-key-missing");
        }
        throttle.limit(command.context().riskContext().tenantId(), sourceKey,
                command.context().eventId());
        return new Outcome(Result.APPLIED, "source-limited");
    }
}
```

Register one handler for each action the application owns, then invoke the executor explicitly:

```java
import io.github.neephi.iamrisk.core.RiskContext;
import io.github.neephi.iamrisk.core.RiskRemediationContext;
import io.github.neephi.iamrisk.core.RiskRemediationExecutor;
import java.util.List;

var executor = new RiskRemediationExecutor(List.of(new SourceThrottleHandler(throttle)));
var context = new RiskRemediationContext(
        eventId,
        new RiskContext(tenantId, subjectId),
        pseudonymizedSourceKey,
        workloadId,
        resourceId);
List<RiskRemediationExecutor.Execution> outcomes = executor.execute(context, decision);
```

Use the event ID for handler idempotency. Outcomes include `APPLIED`, `APPROVAL_REQUIRED`, `NOT_APPLICABLE`, `NOT_CONFIGURED`, and `FAILED`. Keep identity-provider operations and human approvals in separately controlled workflows; never execute sensitive changes solely from model output.

For Spring registration, see [Spring Boot and Spring Security usage](USAGE-SPRING.md#explicit-remediation-handler-registration).