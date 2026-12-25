# Changelog

Notable changes to this project are documented here.

## [IAM Risk SDK 0.3.2 / Application 2.1.4] - 2026-12-25

### Added
- Added `compose.stores.yaml` with individually selectable Redis, MySQL, PostgreSQL, MongoDB, Elasticsearch, and OpenSearch services; SQLite and Lucene run embedded in the sample app.
- Added an isolated Spring `storage-demo` profile with conditional adapter wiring and a loopback-only endpoint that verifies idempotent recording and window counts for every store.
- Added CI-only Compose integration checks that exercise each backend sequentially through the Spring app, alongside SDK Testcontainers coverage.
- Added concrete SDK composition guidance for Kafka/Redis/AI, Kafka/MongoDB/AI, RabbitMQ/PostgreSQL/AI, TCP/Redis/AI, and gRPC/reactive/search/AI, keeping model advice separate from authorization.
- Included the IAM Risk SDK composite build and storage adapters in the non-root application Docker build; bumped the sample application and Helm chart to `2.1.4`.
- Added hosted Helm chart linting and a sequential Compose backend matrix to CI; the local machine does not start the new database services as part of this change.
- Made Elasticsearch/OpenSearch velocity updates wait for index refresh before returning a feature count, and aligned the OpenSearch Testcontainers security settings with its Compose service.
- Added JDBC driver artifacts to the JDBC adapter's Testcontainers runtime so MySQL/PostgreSQL containers can resolve their JDBC URLs in CI.
- Added a provider-neutral `RiskVelocityStore` contract and optional JDBC, MongoDB, Elasticsearch, OpenSearch, and Lucene adapters for idempotent tenant-scoped velocity events and distinct-member windows.
- Added JDBC integration coverage for SQLite plus Testcontainers coverage for MySQL, PostgreSQL, MongoDB, Elasticsearch, and OpenSearch; embedded backends run in-process.
- Added dedicated Maven Central consumer guides for the new storage modules and linked them from the SDK usage index and module catalog.
- Added per-component IAM Risk SDK usage guides for core, Spring Security, Redis, AI, WebFlux/WebSocket, TCP, gRPC, Kafka, and RabbitMQ, linked from the SDK usage index.
- Added Testcontainers-backed SDK integration tests for Redis Lua velocity operations, Kafka record interception, and RabbitMQ listener advice; these tests skip automatically when Docker is unavailable.
- Added reactive WebSocket message-level step-up enforcement to `iam-risk-spring-webflux`, with trusted authentication/policy hooks and policy-violation close behavior.
- Added optional `iam-risk-kafka` and `iam-risk-rabbitmq` SDK modules for step-up checks before selected broker messages reach their listeners.
- Documented trusted authentication resolution, explicit message policies, and consumer-configured retry/dead-letter behavior for Kafka and RabbitMQ integrations.
- Added transport-neutral `StepUpGuard` and `StepUpContext` APIs plus optional WebFlux, Spring Integration/TCP, and gRPC adapters for route and message/RPC step-up checks.
- Added reactive `Mono`/`Flux` method interception and route challenges, Spring Integration channel enforcement, and gRPC status/trailer challenges with verified-authentication resolver hooks.
- Added tests for non-Servlet method enforcement, reactive subscription and route flows, TCP message channel enforcement, and gRPC allow/deny/challenge behavior.
- Added a live sample operation guarded by SDK `@RequireStepUp`, using the application's freshness-aware `acr=gold` and `auth_time` evaluator.
- Added SDK `0.2.0` route- and method-level step-up to the Spring Boot application and extended the Keycloak verifier to cover both manual flows.
- Expanded SDK usage documentation and linked it from the parent README.
- Migrated the sample's deterministic risk evaluation, Redis velocity store, and OpenAI-compatible advisory client to the published SDK `0.2.0` artifacts.

### Changed
- Updated all four application SDK dependencies to the publicly released `0.2.0` artifacts.
- Renamed application Java packages to `io.github.neephi`; the sample app continues to consume the prior SDK `0.2.0` package API for compatibility.

## [IAM Risk SDK 0.3.1] - 2026-12-24

### Added
- Added `RiskRemediationExecutor`, `RiskRemediationContext`, and `RiskRemediationHandler` for explicitly invoking application-owned handlers for deterministic remediation plans.
- Added Spring auto-configuration that wires registered remediation handlers into the executor.
- Added execution outcomes for applied actions, approval requirements, unconfigured handlers, inapplicable actions, and handler failures.

### Security
- Remediation handlers run only when the consuming application explicitly invokes the executor; they do not run from authorization filters or AI output, and do not provide identity-provider administration.

### Documentation
- Updated SDK consumer guides for the `0.3.1` coordinates and the opt-in remediation API; Maven Central artifacts require manual publication from Central Portal staging before becoming publicly available.

## [IAM Risk SDK 0.3.0] - 2026-12-24

### Changed
- Published all four SDK artifacts under `io.github.neephi` with matching `io.github.neephi.iamrisk.*` Java packages.
- Updated GitHub Packages and Maven POM repository metadata to use `neephi/oauth`.
- Preserved the previously published `0.2.0` artifacts under `io.github.manonworldrepository` without changing their APIs.

## [IAM Risk SDK 0.1.1] - 2026-12-24

### Added
- Configured signed Maven Central publication for the four reusable SDK modules while retaining GitHub Packages as an additional destination.
- Added the Apache-2.0 license and consumer documentation for plain Java and Spring Boot integrations.

### Changed
- Aligned SDK coordinates and Java packages with `io.github.manonworldrepository` for publication under the verified namespace.

## [2.1.3] - 2026-12-23

### Fixed
- CI runs the Keycloak step-up verifier inside the Compose network with service DNS names and isolated authentication sessions, avoiding host-side cookie and restart-login failures.
- Registers the step-up challenge counter at startup so Prometheus and Grafana can observe its zero baseline and the first challenge increase.
- Adds safe authentication-phase and cookie-scope diagnostics to help investigate future Keycloak step-up failures without logging cookie values.

### Changed
- Removes the unused Ollama-specific advisor placeholder; the provider-neutral `RiskAdvisor` integration remains the active extension point.

## [2.1.2] - 2026-12-23

### Fixed
- The Keycloak end-to-end step-up verifier now uses a fresh cookie jar for the gold-ACR authorization flow, avoiding stale restart-login cookies between independent OIDC transactions.

## [2.1.1] - 2026-12-23

### Fixed
- Docker builds now copy a stable `app.jar` artifact instead of relying on a `SNAPSHOT` filename, so versioned release images start correctly.

## [2.1.0] - 2026-12-23

### Added
- End-to-end Keycloak TOTP step-up authentication using LoA 1 (`basic`) and LoA 2 (`gold`).
- Fresh ACR and `auth_time` validation for sensitive requests; stale, missing, malformed, or future authentication times do not satisfy step-up.
- RFC 9470-style `401` step-up challenges and a dedicated Prometheus challenge counter.
- Realm configuration and a cross-platform verifier that enrolls TOTP, exercises the challenge, and confirms access using a fresh `gold` token.
- CI coverage for the live Keycloak step-up flow, with matching local development and Helm configuration.

### Changed
- Aligned the Gradle application version and Helm chart/app versions with `2.1.0`.
- Updated the README's release comparison and version inventory for the new step-up capability.

### Security
- Step-up is enforced by deterministic application policy. AI provider output remains advisory and cannot grant access or modify IAM resources.
- Included realm users and credentials are for isolated local/CI testing only; configure production credentials and identity flows independently.