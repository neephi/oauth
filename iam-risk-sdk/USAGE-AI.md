# AI advisory usage

`iam-risk-ai:0.3.1` provides an OpenAI-compatible Chat Completions client. It is a client library, not a Spring filter, auto-configured bean, risk detector, or authorization provider. It sends `RiskSignals` plus a deterministic `RiskDecision` and returns bounded advisory text.

## Dependency and configuration

```kotlin
dependencies {
    implementation("io.github.neephi:iam-risk-ai:0.3.1")
}
```

The endpoint must be the full HTTP(S) Chat Completions URL, for example `http://localhost:11434/v1/chat/completions` for a local Ollama server or an HTTPS OpenAI-compatible provider endpoint.

```yaml
iam:
  risk:
    ai:
      endpoint: ${IAM_RISK_AI_ENDPOINT}
      model: ${IAM_RISK_AI_MODEL}
      api-key: ${IAM_RISK_AI_API_KEY:}
      timeout: 3s
```

## Create and call the advisor

Create the client explicitly and invoke it from an authorized reporting or operator workflow:

```java
@Configuration
public class RiskAdvisorConfiguration {

    @Bean
    RiskAdvisor riskAdvisor(
            @Value("${iam.risk.ai.endpoint}") URI endpoint,
            @Value("${iam.risk.ai.model}") String model,
            @Value("${iam.risk.ai.api-key:}") String apiKey,
            @Value("${iam.risk.ai.timeout:3s}") Duration timeout) {
        return new OpenAiCompatibleRiskAdvisor(endpoint, model, apiKey, timeout);
    }
}
```

```java
@Service
public class RiskAdvisoryService {
    private final IamRiskDecisionAgent decisionAgent;
    private final RiskAdvisor advisor;

    public RiskAdvisoryService(IamRiskDecisionAgent decisionAgent, RiskAdvisor advisor) {
        this.decisionAgent = decisionAgent;
        this.advisor = advisor;
    }

    public RiskAdvisory explain(RiskSignals trustedSignals) {
        RiskDecision decision = decisionAgent.evaluate(trustedSignals);
        return advisor.advise(trustedSignals, decision);
    }
}
```

The client uses a timeout and response-size bound and accepts only an object containing the `summary` and `recommendation` string fields. Its output cannot change the deterministic score or authorization result and must not be interpreted as a command to modify roles, policies, groups, sessions, or credentials. Keep this call off the authentication/authorization latency path. Send only minimized, tenant-safe feature data; never send access tokens, raw credentials, or unnecessary personal data.