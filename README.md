# AI-Assisted IAM Security Sample

This Java and Spring Boot sample explores Keycloak JWT authentication, Redis-backed IAM risk telemetry, deterministic risk-aware API controls, manual MFA step-up, AI-generated advisory text, and Prometheus/Grafana monitoring.

AI output is advisory only. Authentication and authorization decisions are made by deterministic application code; this repository is a local learning and testing project, not a production IAM platform.

![Grafana IAM Risk & Security Overview dashboard](docs/images/iam-risk-security-overview.png)

## Contents

- [Requirements](#requirements)
- [Test](#test)
- [Run the application](#run-the-application)
- [Local risk demo](#local-risk-demo)
- [Live local profile](#live-local-profile)
- [End-to-end MFA step-up](#end-to-end-mfa-step-up)
- [IAM risk and enforcement flow](#iam-risk-and-enforcement-flow)
- [Method-level annotation lifecycle](#method-level-annotation-lifecycle)
- [Manual route-level step-up](#manual-route-level-step-up-in-the-sample-application)
- [Method-level step-up](#method-level-step-up-in-the-sample-application)
- [Prometheus and Grafana](#prometheus-and-grafana-monitoring)
- [Simulate the five scenarios](#cross-platform-scenario-simulator)
- [What is implemented](#what-is-implemented)
- [Redis velocity tracking](#redis-velocity-tracking)
- [Selectable velocity-store examples](#selectable-velocity-store-examples)
- [Combining transports, stores, and AI advice](#combining-transports-stores-and-ai-advice)
- [Container deployment](#container-deployment)
- [Configuration](#configuration)
- [Project layout](#project-layout)
- [Dependency resolution](#dependency-resolution)
- [Scope and production considerations](#scope-and-production-considerations)

## Requirements

- Java 25 (the Gradle toolchain is configured for Java 25).
- Docker Engine and Docker Compose for the live local stack and container-backed Keycloak/Redis tests.
- Python 3.8+ (standard library only) for the scenario simulator and Keycloak step-up verification script.
- Network access on the first container-test run to obtain the Keycloak and Redis images, unless the images are already available locally.

The Gradle wrapper is included, so a separate Gradle installation is not required. Without Docker, unit tests still run, but Testcontainers-based tests are disabled.

## Project components

The sample is composed of a Spring Boot resource server, a local Keycloak realm, Redis-backed telemetry, a configurable OpenAI-compatible advisory provider, and Prometheus/Grafana monitoring. Docker Compose starts the local services; the complete sample application test suite is run with the included Gradle wrapper.

## Test

Run the complete sample application test suite from the repository root in PowerShell:

```powershell
.\gradlew.bat test
```

The Keycloak and Redis integration tests use Testcontainers. Start Docker first to run them; without Docker they are disabled and only non-container tests execute.

## Run the application

Start the basic application with:

```powershell
.\gradlew.bat bootRun
```

This default profile is a basic Spring Boot startup. Use the `demo` profile for synthetic risk responses or the `live` Compose profile below for the connected local services.

## Local risk demo

The opt-in `demo` profile exposes a loopback-only, read-only simulator for the five risk patterns. Start it in PowerShell:

```powershell
.\gradlew.bat bootRun --args="--spring.profiles.active=demo"
```

In another PowerShell window, list the scenarios and request each one:

```powershell
Invoke-RestMethod 'http://127.0.0.1:8080/demo/risk'
$scenarios = @('credential-stuffing', 'session-hijacking', 'oauth-client-runaway', 'privilege-escalation', 'mfa-fatigue')
foreach ($scenario in $scenarios) {
    Invoke-RestMethod "http://127.0.0.1:8080/demo/risk/$scenario" | ConvertTo-Json -Depth 8
}
```

These GET requests feed fixed, synthetic `RiskSignals` into the deterministic `IamRiskDecisionAgent`. They do not generate real failed logins, hijack a session, call Keycloak, or send MFA pushes. The response shows the finding, score, reason code, step-up indication, and recommended mitigation: rate-limit the source without locking out victims; step up and review a suspicious session; throttle an unusual OAuth client and alert its owner; hold sensitive privilege changes for owner approval; or stop repeated pushes and use another factor. The simulator is not connected to the authentication pipeline, Redis telemetry, or configured AI provider, so it demonstrates advisory decisions—not actual enforcement or autonomous AI. Only the demo profile exposes these routes, allows their GET requests, denies other requests, and binds the server to `127.0.0.1`.

## Live local profile

The opt-in `live` Spring profile connects the application to Keycloak JWT validation, Redis-backed velocity features, and a configurable AI provider. The Compose `live` profile starts the app, Keycloak, Redis, Prometheus, and Grafana, and imports `src/main/resources/keycloak/iam-live-realm.json`. Start Docker, then opt into local Ollama in PowerShell:

```powershell
$env:IAM_VELOCITY_HMAC_SECRET = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:KEYCLOAK_ADMIN_USERNAME = 'dev-admin'
$env:KEYCLOAK_ADMIN_PASSWORD = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
$env:GRAFANA_ADMIN_PASSWORD = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
docker compose --profile live --profile ollama up --build -d
docker compose --profile live --profile ollama exec ollama ollama pull qwen2.5:0.5b
docker compose --profile live --profile ollama ps
```

On macOS or Linux, or in Ubuntu on WSL, run the equivalent Bash commands from the repository root:

```bash
export IAM_VELOCITY_HMAC_SECRET="$(openssl rand -hex 32)"
export KEYCLOAK_ADMIN_USERNAME='dev-admin'
export KEYCLOAK_ADMIN_PASSWORD="$(openssl rand -base64 24)"
export GRAFANA_ADMIN_PASSWORD="$(openssl rand -base64 24)"
docker compose --profile live --profile ollama up --build -d
docker compose --profile live --profile ollama exec ollama ollama pull qwen2.5:0.5b
docker compose --profile live --profile ollama ps
```

Keep the terminal with these environment variables open while managing the stack. On Windows, use PowerShell with Docker Compose available, or run the Bash commands in WSL from the repository mounted at `/mnt/d/oauth`. Compose advertises `http://127.0.0.1:8081` as Keycloak's public hostname for the host-side OIDC callback; the app validates that public issuer while fetching JWKs over the private Docker network. Set `KEYCLOAK_HOSTNAME_URL` and `IAM_OIDC_ISSUER_URI` together if you change the public URL. The first Ollama model pull can take several minutes. Wait until the app health check and Keycloak are reachable before running the simulator; verify with `http://127.0.0.1:8080/actuator/health` and `http://127.0.0.1:8081/realms/iam-live/.well-known/openid-configuration`. If the Grafana data volume was initialized earlier, use its existing admin password; changing `GRAFANA_ADMIN_PASSWORD` does not reset a persisted Grafana account.

### Configure another AI provider

The Java integration uses the OpenAI-compatible Chat Completions wire format. To switch from local Ollama to a compatible hosted endpoint, set configuration before starting Compose; Ollama is not started unless its profile is selected:

```powershell
$env:IAM_AI_BASE_URL = 'https://generativelanguage.googleapis.com'
$env:IAM_AI_CHAT_COMPLETIONS_PATH = '/v1beta/openai/chat/completions'
$env:IAM_AI_MODEL = 'gemini-3.8-flash'
$env:IAM_AI_API_KEY = $env:GEMINI_API_KEY
docker compose --profile live up --build -d
```

Set `GEMINI_API_KEY` through your shell’s secure environment or a secret manager before copying it to `IAM_AI_API_KEY`. For another compatible service, configure its API base URL, chat-completions path, model identifier, and optional bearer API key the same way. The provider must accept the standard `model`/`messages` request and return assistant text in `choices[0].message.content`; the application validates that text as a constrained advisory. Providers exposing only a different native API require an adapter, not just configuration. This adapter does not call GitHub Copilot: Copilot is not a generic inference endpoint for this application.

The sample realm has local-only users `alice`, `telemetry-agent`, and `stepup-user`; their development passwords are `alice-local-password`, `telemetry-local-password`, and `stepup-local-password`. `stepup-user` is required to enroll TOTP on first authentication and is used only by the step-up exercise. Do not reuse these credentials or the imported realm in a deployed environment. The `telemetry-agent` realm role is required to submit telemetry; `alice` can read an advisory. Their tokens include the local `tenant_id` claim. If no Grafana password is supplied, Compose uses `local-dev-only-change-me`; this fallback is for loopback-only development and should not be used beyond it.

Obtain local access tokens and submit a sample impossible-travel event:

```powershell
$tokenUri = 'http://127.0.0.1:8081/realms/iam-live/protocol/openid-connect/token'
$aliceToken = (Invoke-RestMethod -Uri $tokenUri -Method Post -ContentType 'application/x-www-form-urlencoded' -Body @{
    grant_type = 'password'; client_id = 'iam-local-client'; username = 'alice'; password = 'alice-local-password'
}).access_token
$writerToken = (Invoke-RestMethod -Uri $tokenUri -Method Post -ContentType 'application/x-www-form-urlencoded' -Body @{
    grant_type = 'password'; client_id = 'iam-local-client'; username = 'telemetry-agent'; password = 'telemetry-local-password'
}).access_token
$writerHeaders = @{ Authorization = "Bearer $writerToken" }
$event = @{ subjectId = 'alice'; eventId = [guid]::NewGuid().ToString(); type = 'IMPOSSIBLE_TRAVEL' } | ConvertTo-Json
Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/risk/events' -Method Post -Headers $writerHeaders -ContentType 'application/json' -Body $event
Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/risk/advisory' -Headers @{ Authorization = "Bearer $aliceToken" } | ConvertTo-Json -Depth 8
```

`POST /api/risk/events` accepts `FAILED_LOGIN`, `IMPOSSIBLE_TRAVEL`, `NEW_ASN`, `NEW_DEVICE`, `OAUTH_EXCHANGE`, `UNUSUAL_SCOPES`, `PRIVILEGED_ACTION`, `SENSITIVE_GRANT`, `MFA_PUSH_ATTEMPT`, and `MFA_PUSH_DENIAL`. For `FAILED_LOGIN`, `subjectId` is the affected account and `sourceId` is the observed source; other event types use `subjectId` for the actor/client. Send a unique `eventId` per event. Redis hashes tenant, subject, metric, and member identifiers; the AI prompt contains only aggregate signals and deterministic findings, never JWTs or raw identifiers. The advisory endpoint returns the deterministic Java assessment, a deterministic remediation plan, and validated provider text/action. The AI recommendation cannot select or override the remediation plan.

In the `live` profile, `GET /api/protected/check` is a harmless sample resource guarded by the deterministic `RiskAwareAuthorizationManager`; it returns 200 at baseline, 401 with an MFA step-up challenge when stronger authentication is required, and 403 for hard denials. Non-telemetry `/api/**` routes use that same gate, while telemetry ingestion remains available to the authorized writer and the advisory endpoint remains readable to authenticated users. The controls are source-scoped API denial for stuffing signals (not account lockout), MFA step-up for suspicious sessions, denial of runaway workload requests, denial of sensitive role/grant/admin paths while a privilege-escalation signal is active, and an alternate-factor requirement after MFA push fatigue. Scorer/Redis errors fail closed on protected API routes. The model is not called by the authorization manager and cannot grant access.

This profile uses real Keycloak and Redis, and calls the configured AI provider only for advisory text; event ingestion is an authenticated telemetry API—not an automatic Keycloak login-event listener. A trusted upstream collector must forward actual identity events and must be granted `iam-telemetry-writer`; direct sample POSTs only exercise the pipeline with caller-provided event data. Ensure the event subject identifier matches the authenticated JWT principal and the event source matches the address the app observes; trust only a controlled collector and configure trusted-proxy handling before using source IPs behind a proxy. The protected sample route demonstrates application API enforcement; it does not intercept Keycloak login/token endpoints or automatically revoke Keycloak sessions, rotate client credentials, stop Keycloak MFA pushes, or deliver owner alerts. Those external actions need dedicated Keycloak/proxy integrations. Keep the writer credential restricted, validate telemetry at its source, and never expose the development Keycloak realm publicly. To stop the local Ollama stack without deleting persistent Redis/Ollama/Prometheus/Grafana data, run `docker compose --profile live --profile ollama down`.

The recommended live workflow runs the app and its dependencies together in Compose. Redis is intentionally not published to the host; running Spring Boot directly on Windows, macOS, or Linux therefore requires a separately reachable Redis service or an explicit loopback-only port mapping and matching `SPRING_DATA_REDIS_HOST` configuration.

## End-to-end MFA step-up

The imported Keycloak realm configures the `iam-browser-step-up` flow with `basic` mapped to LoA 1 (password) and `gold` mapped to LoA 2 (password plus TOTP). A request with a `SESSION_HIJACKING` risk signal or another high-risk assessment is denied until the access token has `acr=gold` and a recent `auth_time`. The live API returns an RFC 9470-style `401` challenge, for example `Bearer error="insufficient_user_authentication", acr_values="gold", max_age="300"`; it does not redirect an API caller itself. The client must start an OIDC Authorization Code + PKCE request with `acr_values=gold` and `max_age=300`, let Keycloak prompt for the configured TOTP, exchange the new code, and retry with the newly issued access token. Raw `amr` hints alone are not sufficient for authorization.

### IAM risk and enforcement flow

#### Component architecture

This high-level component diagram shows the application boundary and the optional integrations. The storage adapters are alternatives; they are not all started or connected at once. AI is advisory and does not participate in authorization.

![IAM Risk SDK component architecture](docs/images/iam-risk-sdk-component-architecture-v2.svg)

The following diagram shows the live sample’s connected flow. Keycloak validates identity, Redis stores telemetry-derived velocity features, Java policy controls access, and the configured AI provider is used only for the separate advisory response.

```mermaid
flowchart TD
  subgraph INGEST["1. Trusted telemetry ingestion"]
    Collector["Trusted event collector"] --> Events["POST /api/risk/events"]
    Events --> EventJWT["Spring Security validates Keycloak JWT"]
    EventJWT --> WriterRole{"Has iam-telemetry-writer role?"}
    WriterRole -- No --> RejectEvent["403 rejected"]
    WriterRole -- Yes --> EventService["RiskTelemetryEventService\nResolve tenant from verified claims"]
    EventService --> EventStrategy["Telemetry strategy\nMap event type and dimensions"]
    EventStrategy --> Lua["SDK RedisVelocityStore\nLua dedupe + sliding-window update"]
    Lua --> Redis[("Redis velocity features")]
  end

  subgraph AUTHZ["2. Risk-gated protected API"]
    Caller["Client request"] --> APIJWT["Spring Security validates Keycloak JWT"]
    APIJWT --> Route{"Route selection"}
    Route -->|"Other protected /api/**"| Manager["RiskAwareAuthorizationManager"]
    Manager --> Scorer["RiskScoringClient\nRead Redis signals + deterministic assessment"]
    Scorer --> Redis
    Scorer --> ThreatGate{"Threat strategy denies?"}
    ThreatGate -- Yes --> Deny["403 denied"]
    ThreatGate -- No --> StepUpNeeded{"Risk requires step-up?"}
    StepUpNeeded -- No --> Allow["Request allowed"]
    StepUpNeeded -- Yes --> RiskFresh{"Fresh acr=gold\nand valid auth_time?"}
    RiskFresh -- Yes --> Allow
    RiskFresh -- No --> MarkRisk["Mark step-up required; deny"]
    Scorer -. "Scoring/Redis error on protected route" .-> FailClosed["Fail closed: 403"]
    Route -->|"GET /api/protected/manual-step-up/**"| RouteStepUp["SDK StepUpAuthorizationManager"]
    RouteStepUp --> RouteFresh{"Fresh acr=gold\nand valid auth_time?"}
    RouteFresh -- Yes --> Allow
    RouteFresh -- No --> MarkRoute["Mark step-up required; deny"]
    Route -->|"GET /api/protected/method-step-up/**"| MethodCall["Controller calls Spring bean\nprotected by @RequireStepUp"]
  end

  subgraph ADVISORY["3. Separate advisory endpoint"]
    AdvisoryRequest["GET /api/risk/advisory\nAuthenticated request"] --> Signals["RedisRiskSignalsProvider"]
    Signals --> Redis
    Signals --> Decision["Deterministic decision + remediation plan"]
    Decision --> AI["Configured AI advisor"]
    AI --> AdvisoryResponse["Return findings, plan, and advisory text"]
    AdvisoryResponse -. "AI cannot authorize or execute remediation" .-> Boundary["Enforcement remains deterministic"]
  end

  subgraph STEPUP["4. Step-up challenge and retry"]
    MarkRisk --> Challenge["StepUpAccessDeniedHandler\n401 + WWW-Authenticate acr_values=gold, max_age"]
    MarkRoute --> Challenge
    MethodCall --> Aspect["SDK RequireStepUpAspect\nChecks authentication and evaluator"]
    Aspect --> MethodFresh{"Fresh acr=gold\nand valid auth_time?"}
    MethodFresh -- Yes --> Proceed["Proceed into annotated method"]
    MethodFresh -- No --> MarkMethod["Set step-up request marker; deny method call"]
    MarkMethod --> Challenge
    Challenge --> ClientAuth["Client performs OIDC Authorization Code + PKCE\nKeycloak prompts for TOTP"]
    ClientAuth --> Retry["Retry with fresh high-assurance token"]
    Retry --> APIJWT
  end

  Redis --> Signals
```

The protected API authorization path does not call the AI advisor. A step-up challenge is returned only when the request is explicitly marked as requiring step-up; hard denials and unmarked authorization failures return `403`, while unauthenticated requests use the normal `401` authentication entry point. Prometheus/Grafana observe bounded telemetry, risk, denial, and challenge metrics, but do not participate in the access decision.

### Method-level annotation lifecycle

This sequence focuses on what happens when the live sample reaches `SensitiveOperationService.performSensitiveOperation()`, which is annotated with `@RequireStepUp`. The evaluator checks the consuming application's configured evidence policy (in this sample, fresh `acr=gold` and `auth_time`).

```mermaid
sequenceDiagram
  autonumber
  actor Client
  participant KC as Keycloak
  participant Filter as Spring Security filter chain
  participant Controller as Protected-resource controller
  participant Proxy as Spring service proxy
  participant Aspect as RequireStepUpAspect
  participant Context as SecurityContextHolder / request context
  participant Evaluator as StepUpAuthenticationEvaluator
  participant Method as Annotated method
  participant Handler as Configured entry point / access-denied handler

  Client->>KC: Authenticate and obtain access token
  KC-->>Client: JWT (basic or gold assurance)
  Client->>Filter: GET /api/protected/method-step-up/check + Bearer JWT
  Filter->>Filter: Validate JWT and establish Authentication
  Filter->>Controller: Continue authenticated request
  Controller->>Proxy: Call SensitiveOperationService bean
  Proxy->>Aspect: Intercept @RequireStepUp method call
  Aspect->>Context: Read Authentication and current HTTP request

  alt Missing, unauthenticated, or anonymous Authentication
    Aspect-->>Handler: Throw authentication exception
    Handler-->>Client: 401 through normal authentication entry point
  else Authenticated request
    Aspect->>Evaluator: isSatisfied(authentication, request)
    alt No servlet request context or evaluator throws
      Aspect-->>Handler: Fail closed without step-up marker
      Handler-->>Client: Denied without an ACR step-up challenge
    else Evaluator accepts fresh high-assurance evidence
      Aspect->>Method: proceed()
      Method-->>Aspect: Return method result
      Aspect-->>Proxy: Return result
      Proxy-->>Controller: Return result
      Controller-->>Client: 200 success
    else Step-up evidence is insufficient
      Aspect->>Context: Set request attribute marking step-up required
      Aspect-->>Handler: Throw AccessDeniedException
      Handler-->>Client: 401 + WWW-Authenticate acr_values=gold, max_age
      Client->>KC: Start OIDC Authorization Code + PKCE with acr_values=gold
      KC-->>Client: Prompt for TOTP; issue fresh high-assurance token
      Client->>Filter: Retry request with new JWT
      Filter->>Filter: Validate JWT and establish updated Authentication
      Filter->>Controller: Continue authenticated request
      Controller->>Proxy: Call service bean again
      Proxy->>Aspect: Intercept annotated method again
      Aspect->>Evaluator: Verify fresh high-assurance evidence
      Evaluator-->>Aspect: Satisfied
      Aspect->>Method: proceed()
      Method-->>Aspect: Return method result
      Aspect-->>Proxy: Return result
      Proxy-->>Controller: Return result
      Controller-->>Client: Operation completes successfully
    end
  end
```

The method must be invoked through its Spring bean proxy; private/final methods and self-invocation are not intercepted. This annotation lifecycle does not query Redis or call AI: it evaluates authentication evidence only. Risk-based access checks and AI advice are separate flows shown above.

### Manual route-level step-up in the sample application

The live profile also demonstrates a manually selected high-assurance route, independent of risk scoring: `GET /api/protected/manual-step-up/check`. The app's `StepUpAuthorizationManager` applies its `StepUpAuthenticationEvaluator` (backed by `StepUpAuthenticationPolicy`) to that matcher; a token without fresh `acr=gold` receives the same challenge, and a fresh gold token is accepted. This lets the application require stronger authentication around selected operations even when no risk signal is present.

The sample wiring is in `src/main/java/io/github/neephi/oauth/iam/risk/configuration/LiveIamConfiguration.java`; the explicit matcher appears before the general `/api/**` risk matcher:

```java
.requestMatchers("/api/protected/manual-step-up/**").access(stepUpAuthorizationManager)
.requestMatchers("/api/**").access(riskAuthorizationManager)
```

The SDK `StepUpAuthorizationManager` uses the same freshness-aware evaluator as risk-triggered step-up. If the authenticated token is insufficient, it marks the request and denies access; the application's `StepUpAccessDeniedHandler` responds with the configured ACR/max-age challenge and records the challenge metric. The harmless controller example in `src/main/java/io/github/neephi/oauth/iam/risk/controller/LiveProtectedResourceController.java` is:

```java
@GetMapping("/manual-step-up/check")
public ProtectedResourceResponse manuallyStepUpCheck() {
    return new ProtectedResourceResponse(
            "granted", "This resource always requires a recent high-assurance authentication.");
}
```

The implementation and route behavior are covered by `src/test/java/io/github/neephi/oauth/iam/risk/LiveProfileContextTest.java`.

### Method-level step-up in the sample application

The app now consumes the published `iam-risk-spring-boot-starter:0.2.0` and demonstrates `@RequireStepUp` on a Spring-managed service operation at `GET /api/protected/method-step-up/check`:

```java
import io.github.manonworldrepository.iamrisk.spring.RequireStepUp;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("live")
public class SensitiveOperationService {

    @RequireStepUp
    public String performSensitiveOperation() {
        return "Method-level step-up accepted.";
    }
}
```

The starter's auto-configured aspect checks the app's `StepUpAuthenticationEvaluator` before the method body runs. The app overrides the starter's authority-only default with its freshness-aware `StepUpAuthenticationPolicy` (`acr=gold` and recent `auth_time`), and its access-denied handler maps the step-up marker to the same challenge and metric used by route-level checks. The method is reached only through its Spring bean proxy; the example does not bypass the deterministic policy or call an identity provider itself.

To exercise the full flow against the live stack, ensure Python 3.8+ is available and that TCP port `8765` is free for the loopback OIDC callback. The first run enrolls the development `stepup-user` in TOTP; it then submits an impossible-travel event, verifies that the basic token receives challenges on all three resources, completes the `gold` authentication, and confirms that all three requests succeed:

```powershell
py -3 .\scripts\verify-keycloak-step-up.py
```

If the Python launcher is unavailable, use `python .\scripts\verify-keycloak-step-up.py`. In macOS, Linux, or WSL, run `python3 scripts/verify-keycloak-step-up.py`. Override the local user and endpoint through `IAM_STEP_UP_USERNAME`, `IAM_STEP_UP_PASSWORD`, `IAM_STEP_UP_KEYCLOAK_URL`, and `IAM_STEP_UP_APP_URL`. For an account that already has TOTP enrolled, provide its Base32 enrollment secret through `IAM_STEP_UP_TOTP_SECRET`; the script keeps any newly enrolled secret in memory and does not print or persist it. The imported realm and credentials are for isolated local/CI testing only.

## Prometheus and Grafana monitoring

Compose provisions Prometheus at `http://127.0.0.1:9090` and Grafana at `http://127.0.0.1:3000` (username `admin`, password from `GRAFANA_ADMIN_PASSWORD`, or the local-only fallback above). Open the **IAM Risk & Security Overview** dashboard in the **IAM observability** folder. Prometheus scrapes the app's `GET /actuator/prometheus` endpoint every 5 seconds; the health and metrics endpoints are permitted by the live security chain and are only published through the loopback-bound app port.

The dashboard tracks authentication failures (401), authorization denials (403), accepted/rejected telemetry event types, deterministic findings across all five threat categories, step-up assessments, AI advisory success/errors, HTTP response rates, and scrape health. The `iam_step_up_challenges_total` counter separately records protected requests that received an interactive step-up challenge. Metrics use only bounded event/threat/reason/outcome labels; they do not contain usernames, tenant IDs, IPs, tokens, or request IDs. Counters start at zero on app restart; Prometheus keeps its local history in a named volume. `iam_risk_findings_total` increments when an authenticated advisory is evaluated, not merely when an event is ingested.

## Cross-platform scenario simulator

The repository includes `scripts/simulate-security-scenarios.py`, which uses only the Python standard library and runs on Windows, macOS, and Linux. Start the `live` Compose stack first, then run it from the project root.

Windows PowerShell (with Python 3.8+ installed):

```powershell
py -3 .\scripts\simulate-security-scenarios.py
```

If the Python launcher is unavailable, use `python .\scripts\simulate-security-scenarios.py` instead.

macOS/Linux/WSL:

```bash
python3 scripts/simulate-security-scenarios.py
```

The script obtains local `alice` and `telemetry-agent` tokens from Keycloak, posts 76 synthetic events to Redis-backed telemetry, requests the advisory from the app, then checks an unauthenticated request (401), a non-writer telemetry request (403), and the risk-gated sample resource (403 after all five findings). It prints the deterministic remediation plan and configured AI advisory result as JSON. It never logs or stores access tokens. The sample account passwords are development-only; override them with `IAM_SIM_ALICE_PASSWORD` and `IAM_SIM_WRITER_PASSWORD` if your realm uses different local credentials. App and Keycloak URLs can be overridden with `IAM_SIM_APP_URL` and `IAM_SIM_KEYCLOAK_URL`.

Credential-stuffing is source-scoped: by default, the script uses `172.19.0.1`, the Compose gateway observed in this setup. If your Docker network uses a different gateway, pass the address seen by the app for the simulator request as `--source-id`, or set `IAM_SIM_SOURCE_ID`. In a Compose deployment, inspect the network gateway with `docker network inspect <compose-project>_default`; the advisory request must arrive from the same source represented by the failed-login event `sourceId` values. If the script reports a missing credential-stuffing finding, rerun it with the matching address.

Open Grafana at `http://127.0.0.1:3000`, sign in as `admin` using the `GRAFANA_ADMIN_PASSWORD` from the initial stack setup (or the password already stored in the Grafana volume), then open **IAM observability → IAM Risk & Security Overview**. Choose **Last 15 minutes** and a 5-second refresh interval; allow at least one Prometheus scrape interval for new samples. Prometheus is available at `http://127.0.0.1:9090`.

These submissions are synthetic telemetry—not actual failed password attempts, session hijacking, MFA pushes, privilege changes, or OAuth exchanges. The dashboard's 401/403 counters are generated by requests rejected by this Spring resource server; Keycloak login failures are not collected unless a trusted event collector forwards them. The 403 from `/api/protected/check` demonstrates deterministic gating of this app's API, not prevention at Keycloak's own endpoints. The model's text/action is advisory; it does not revoke tokens, change roles, apply policy changes, or perform external remediation. To stop the local stack without deleting persistent data, run the matching `docker compose down` command from the same shell/environment used to start it; include `--profile ollama` if that profile was enabled.

## What is implemented

The live profile validates JWT issuer/signature using the local Keycloak realm, records authenticated telemetry in Redis, evaluates deterministic features, and applies application-level decisions to the sample's protected API routes. The model endpoint is used only to generate separate structured advisory text. The demo profile is deliberately separate and returns fixed synthetic signals without connecting to those live services.

The application also includes a policy-draft review gate that validates drafts, enforces tenant boundaries, runs static linting, and requires a tenant owner for approval; it does not persist or apply policy changes.

| Scenario | Sample signal condition | Live sample behavior |
| --- | --- | --- |
| Credential stuffing | At least 10 failed logins from one source and 5 distinct accounts in 5 minutes. | Denies protected application API requests from the observed source without locking victim accounts. Login attempts against Keycloak itself are not intercepted. |
| Session hijacking / impossible travel | Impossible-travel signal, or a new ASN and device together. | Requires a fresh high-assurance Keycloak token (`acr=gold`, recent `auth_time`) for protected API access. |
| OAuth client runaway | At least 50 exchanges in 5 minutes or an unusual-scope signal. | Denies protected requests for the affected workload/client; it does not rotate client credentials or administer Keycloak. |
| Privilege escalation | At least 3 privileged actions in 5 minutes or any sensitive grant. | Denies the sample's sensitive administrative paths while the signal is active; a human approval workflow is not implemented. |
| MFA fatigue | At least 5 push attempts and 3 denials in 15 minutes. | Requires the configured stronger/alternate-factor policy for protected API use; it does not cancel pushes sent by the identity provider. |

The deterministic rules evaluate trusted features; the live event endpoint is an authenticated telemetry-ingestion API, not an automatic Keycloak event listener. A trusted collector must forward actual events. The sample does not include a trained ML model, durable audit storage, or provider-side actions such as Keycloak session revocation, credential rotation, login throttling, or alert delivery. AI output cannot grant access, alter these controls, or mutate IAM resources.

The application test suite covers unit behavior and Testcontainers-based Keycloak/Redis cases. The scenario and TOTP scripts exercise HTTP behavior against the Compose stack and are described above.

## Redis velocity tracking

The app uses `RedisVelocityStore` from `io.github.manonworldrepository:iam-risk-redis:0.2.0`; the package ships the deduplication/sliding-window and count-window Lua scripts. App-specific `SdkRedisConfiguration` loads those classpath resources and supplies the environment-configured HMAC key. The store records events in a Redis sorted set, atomically deduplicates retries, prunes expired members, and returns the current window count.

The store:

- Uses tenant-scoped HMAC-SHA256 digests for tenant, subject, metric, and event identifiers rather than placing raw identifiers in Redis keys.
- Places both script keys in the same Redis Cluster hash slot using a hashed tenant tag.
- Rejects blank identifiers, negative timestamps, non-positive windows/TTLs, and HMAC secrets shorter than 32 UTF-8 bytes.
- Returns whether the event was a duplicate and the current count in the sliding window.

The integration test uses Redis `7.4.2-alpine`. Its test window and TTL are controlled by test inputs; in a deployment, choose a deduplication TTL that covers the expected retry period and a velocity-key TTL that covers the feature window. Keep Redis access private, avoid raw PII in dimensions, monitor memory/cardinality, and decide explicitly how authorization behaves if Redis is unavailable.

The sample's store bean requires `iam.risk.redis.hmac-secret`. For local development, provide a unique secret of at least 32 bytes through the environment rather than committing it to source control. For example, in PowerShell:

```powershell
$env:IAM_VELOCITY_HMAC_SECRET = '<provide-a-random-secret-of-at-least-32-bytes>'
```

`application-live.yaml` maps that environment variable to `iam.risk.redis.hmac-secret`. Use a secrets manager or equivalent protected configuration in deployed environments, and plan secret rotation because changing the HMAC key changes the identifiers used for Redis keys.

## Selectable velocity-store examples

The separate `compose.stores.yaml` file and `storage-demo` Spring profile provide runnable examples for Redis, MySQL, PostgreSQL, SQLite, MongoDB, Elasticsearch, OpenSearch, and Lucene. The Spring configuration selects exactly one implementation of the SDK `RiskVelocityStore` contract with `IAM_RISK_VELOCITY_STORE`; its `POST /demo/velocity-store/verify` endpoint records one synthetic event twice and reports the deduplication and current-window count. The profile denies every other route, and Compose publishes the endpoint only on loopback at `http://127.0.0.1:8082`.

The external servers are opt-in Compose profiles; start one at a time rather than allocating all databases together. MySQL, PostgreSQL, MongoDB, Elasticsearch, OpenSearch, and Redis have their own service profiles. SQLite and Lucene are embedded stores and run inside the application container, with their files persisted in its named data volume. These are isolated development defaults, not production credentials or configuration.

The Compose server images are pinned to Redis `7.4.2-alpine`, MySQL `8.4`, PostgreSQL `17-alpine`, MongoDB `7.0.14`, Elasticsearch `8.15.0`, and OpenSearch `2.17.1`, matching the SDK integration-test images. JDBC driver versions are resolved by the Gradle dependency management; the Lucene adapter uses Lucene `10.6.1`.

Example in PowerShell with MySQL:

```powershell
$env:IAM_RISK_VELOCITY_STORE = 'mysql'
docker compose -f .\compose.stores.yaml --profile storage-mysql up --detach --wait mysql
docker compose -f .\compose.stores.yaml --profile storage-demo up --build --detach storage-demo-app
Invoke-RestMethod -Method Post 'http://127.0.0.1:8082/demo/velocity-store/verify' | ConvertTo-Json
docker compose -f .\compose.stores.yaml --profile storage-demo --profile storage-mysql down
```

Choose `redis`, `postgresql`, `mongodb`, `elasticsearch`, or `opensearch` and enable the matching `storage-<backend>` profile instead. For embedded storage, set `IAM_RISK_VELOCITY_STORE` to `sqlite` or `lucene`, then start only `storage-demo-app` with the `storage-demo` profile. The same verification endpoint works for each backend. `down` keeps named data volumes; do not add `--volumes` unless you intend to delete the demo data. To use a non-default host port or local database credentials, set the corresponding `STORAGE_*` or `IAM_RISK_*` environment variables before starting Compose.

The sample's `VelocityStoreExampleConfiguration` has one conditional Spring bean example per adapter. It demonstrates adapter selection and storage semantics; it does not switch the existing `live` authorization pipeline away from Redis or connect broker transports to this demo endpoint. Run the SDK and Compose integration checks in GitHub Actions for the complete backend matrix; this repository's CI starts one external backend at a time and also tests SQLite/Lucene in-process.

## Combining transports, stores, and AI advice

The SDK adapters compose through application-owned ports; selecting a store does not automatically connect it to Kafka, TCP, or an AI provider. A safe common flow is: authenticate and resolve tenant/subject from trusted context, record or read features through the selected `RiskVelocityStore`, map them into core `RiskSignals`, evaluate deterministic policy, then enforce that policy in the transport. If useful, call `RiskAdvisor` separately with minimized aggregate signals and the already-computed decision.

| Combination | Example responsibility split |
| --- | --- |
| Kafka + Redis + AI | A trusted event consumer updates Redis velocity features; the core evaluates risk; an asynchronous reporting path may ask AI for an explanation. The listener or application policy—not the AI response—controls processing. |
| Kafka/RabbitMQ + MongoDB + AI | Persist event history or idempotency metadata in MongoDB, map verified events to core signals, then publish bounded AI advice to an operator workflow. Never trust broker headers as identity or MFA proof. |
| TCP + Redis + AI | The Spring Integration/TCP boundary resolves the authenticated connection, loads Redis features, and invokes deterministic `StepUpGuard` before the command. AI advice stays off the synchronous authorization path. |
| gRPC/WebFlux + PostgreSQL or search store + AI | Resolve authenticated context in the transport adapter, query the selected shared store, and enforce deterministic rules; optionally generate an advisory after the decision. |
| Single-process service + SQLite/Lucene | Use the embedded adapter for local or single-instance examples. Neither is a shared distributed feature store; AI remains an optional downstream adviser. |

For Kafka, RabbitMQ, TCP, gRPC, WebFlux/WebSocket, and storage adapter APIs, see the linked component guides in [`iam-risk-sdk/USAGE.md`](iam-risk-sdk/USAGE.md). The transport/broker guides describe SDK extension points; the sample application does not claim that its live Keycloak/Redis flow automatically consumes those brokers. A Kafka background consumer also cannot redirect a human to complete MFA: require human step-up before publishing a sensitive command, or explicitly defer/quarantine it for a human workflow.

## Container deployment

The root `Dockerfile` builds the Spring Boot application as a non-root container and includes the SDK composite build. `compose.yaml` provides a `live` stack with the app, Keycloak `26.4.1`, Redis `7.4.2-alpine`, Prometheus `3.6.0`, and Grafana `12.2.0`; the optional `ollama` profile adds Ollama `0.40.22` for local inference. `compose.stores.yaml` separately defines opt-in profiles for Redis, MySQL, PostgreSQL, MongoDB, Elasticsearch, and OpenSearch plus the storage-demo app; SQLite and Lucene run embedded in that app. Redis, model, monitoring, database, and embedded-store data use named volumes. Compose and the Helm chart import the development-only realm from `src/main/resources/keycloak/iam-live-realm.json` and its checked-in chart copy. Keycloak runs in development mode for local use only. Redis and model endpoints should not be exposed publicly.

Set `IAM_VELOCITY_HMAC_SECRET`, `KEYCLOAK_ADMIN_USERNAME`, and `KEYCLOAK_ADMIN_PASSWORD` before starting Compose. The complete service instructions, including running Spring Boot on Windows, are in [Live local profile](#live-local-profile). Compose uses Keycloak's published loopback URL as the token issuer so host-side Authorization Code + PKCE clients can follow login forms; the app uses the Docker-network JWK endpoint for signature keys.

The Helm chart is in `helm/iam-ai`. It deploys the app, Keycloak, and Redis as internal Kubernetes services, with optional Ollama inference enabled by default. Configure a hosted compatible provider with `app.ai.baseUrl`, `app.ai.chatCompletionsPath`, and `app.ai.model`; set `ollama.enabled=false` to omit the local model server. For bearer authentication, create a Secret with the API key and set `app.ai.apiKeySecretName` and `app.ai.apiKeySecretKey`. Set `keycloak.hostnameUrl` to the public Keycloak URL for browser-based OIDC, and keep `app.security.issuerUri` aligned with it; the default JWK URL remains the internal Keycloak service URL. Set `app.security.stepUpAcr` and `app.security.stepUpMaxAge` to match the relying-party policy. Create the other required Secrets before installing: the app secret must contain `IAM_VELOCITY_HMAC_SECRET`, and the Keycloak admin secret must contain `username` and `password`. The chart's Keycloak uses `start-dev` and is a development example, not a production Keycloak deployment; production use requires an external database, TLS/hostname configuration, secret management, and appropriately hardened service policies. Ollama model weights are persisted on a PVC; pull the desired model into the Ollama pod after installation.

## Configuration

`src/main/resources/application.yaml` sets the application name; `application-live.yaml` configures the Keycloak issuer/JWK endpoint, Redis connection, HMAC secret, generic AI endpoint/model/credentials and bounded response timeout, MFA ACR/freshness policy, and Prometheus actuator exposure. `application-storage-demo.yaml` configures the isolated selectable-store sample. Activate the live configuration with `SPRING_PROFILES_ACTIVE=live`; `IAM_VELOCITY_HMAC_SECRET` must be at least 32 bytes. The deterministic risk threshold defaults to `0.75`; step-up defaults to ACR `gold` with a five-minute `auth_time` freshness limit (`IAM_STEP_UP_ACR`, `IAM_STEP_UP_MAX_AGE`). Do not commit credentials or production secrets.

Example configuration shape (supply real values outside version control):

```yaml
iam:
  risk:
    step-up-threshold: 0.75
    redis:
      hmac-secret: ${IAM_VELOCITY_HMAC_SECRET}
  security:
    step-up-acr: ${IAM_STEP_UP_ACR:gold}
    step-up-max-age: ${IAM_STEP_UP_MAX_AGE:5m}
  ai:
    base-url: ${IAM_AI_BASE_URL:http://localhost:11434}
    chat-completions-path: ${IAM_AI_CHAT_COMPLETIONS_PATH:/v1/chat/completions}
    model: ${IAM_AI_MODEL:qwen2.5:0.5b}
    api-key: ${IAM_AI_API_KEY:}
    read-timeout: ${IAM_AI_READ_TIMEOUT:8s}

spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
```

## Project layout

```text
Dockerfile                      Multi-stage, non-root application image including SDK sources
compose.yaml                    Local live app, Keycloak, Redis, optional Ollama, Prometheus, and Grafana
compose.stores.yaml             Optional Redis/SQL/Mongo/search and embedded-store examples
monitoring/                     Prometheus scrape config and provisioned Grafana dashboard
docs/images/                    README dashboard screenshot
scripts/                        Cross-platform IAM scenario and MFA step-up verifiers
helm/iam-ai/                    Internal-service Kubernetes Helm chart
src/main/java/io/github/neephi/oauth/
  OauthApplication.java
  iam/
    governance/                  Policy review gate and interfaces
    redis/                       SDK Redis adapter wiring for the live profile
    risk/store/                  Selectable velocity-store wiring and loopback-only demo endpoint
    risk/                        Demo/live risk APIs, Redis signals, configurable AI advisory, metrics, decision agent
    security/                    Tenant claims, Keycloak authority mapping, and ACR freshness policy
src/main/resources/
  application.yaml
  application-live.yaml          Keycloak, Redis, configurable AI, and Prometheus actuator configuration
  application-storage-demo.yaml  Selectable SDK store examples; local demo profile only
  keycloak/iam-live-realm.json   Local-only imported test realm
src/test/java/io/github/neephi/oauth/
  iam/governance/                Policy-review tests
  iam/redis/                     Redis integration and input-validation tests
  iam/risk/                      Risk authorization tests
  iam/security/                  Keycloak JWT, MFA realm, ACR policy, and challenge-handler tests
src/test/resources/
  iam-test-realm.json            Isolated Keycloak test realm and accounts
iam-risk-sdk/                    SDK source and independent tests (see usage guide below)
```

The reusable SDK's module-by-module Java and Spring integration examples are in the [SDK usage guide](iam-risk-sdk/USAGE.md). SDK `0.3.2` has been published in Sonatype Central; its Maven indexing may take additional time. The repository root includes the SDK `0.3.3-SNAPSHOT` composite build so the storage-demo profile and CI compile directly against the next source version.

## Dependency resolution

The Gradle wrapper resolves published application dependencies from Maven Central; `settings.gradle.kts` also includes the local `iam-risk-sdk` composite build for the adapter examples. `build.gradle.kts` is the authoritative dependency list. No package-repository credentials are needed to build or test the sample.

## Scope and production considerations

This codebase demonstrates selected IAM building blocks; it is not a complete IAM platform. The following broader architecture ideas are not implemented here and require separate design, code, and operational controls:

- Automatic connection from the live application's event endpoint to Kafka/RabbitMQ, stream processing, and non-human identity anomaly detection. The SDK has optional transport and store adapters, and the sample's isolated storage profile exercises store selection; the live workflow still uses its Redis-specific event path.
- Automatic Keycloak login-event listeners or a Kafka telemetry ingestion pipeline; a trusted upstream collector must post events to the live telemetry API.
- A production ML model, model monitoring, model-drift controls, or durable audit. The deterministic risk gate is wired to this sample application's protected API routes, but not to Keycloak's own password/token endpoints.
- Automatic Keycloak session revocation, OAuth credential rotation, Keycloak MFA-push cancellation, provider-side rate limiting, or alert delivery still require dedicated integrations.
- Production Keycloak provisioning, secrets rotation, or production-ready Helm wiring for the `live` profile; the chart's realm import and development credentials are for the isolated sample only.
- Durable audit history, access-review workflows, policy persistence, or a production policy linter/OPA/Cedar integration.
- A prompt pipeline, retrieval system, policy-diff generation, or human approval user interface.

Keep signature and issuer validation and final authorization deterministic. Treat model output as untrusted input, require bounded timeouts and explicit fallback behavior, and never let generated policy or role changes take effect without validation and human approval. Minimize and protect identity telemetry, derive tenant scope from verified identity context rather than request parameters, maintain tenant isolation, and record enough decision metadata for audit and incident investigation.

The test Keycloak realm includes fixed development credentials and is intended only for isolated tests. Do not reuse those accounts or credentials outside the test environment.

## References

- [Gradle documentation](https://docs.gradle.org)
- [Spring Boot Gradle Plugin reference](https://docs.spring.io/spring-boot/4.2.1/gradle-plugin)
- [Spring Boot OCI image packaging](https://docs.spring.io/spring-boot/4.2.1/gradle-plugin/packaging-oci-image.html)
- [Gemini API OpenAI compatibility](https://ai.google.dev/gemini-api/docs/openai)
- [Gradle Build Scans](https://scans.gradle.com#gradle)

