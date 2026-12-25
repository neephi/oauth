pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "iam-risk-sdk"

include(
    "iam-risk-core",
    "iam-risk-spring-boot-starter",
    "iam-risk-spring-webflux",
    "iam-risk-spring-integration",
    "iam-risk-grpc",
    "iam-risk-kafka",
    "iam-risk-rabbitmq",
    "iam-risk-redis",
    "iam-risk-ai",
    "iam-risk-jdbc",
    "iam-risk-mongodb",
    "iam-risk-search",
    "iam-risk-elasticsearch",
    "iam-risk-opensearch",
    "iam-risk-lucene"
)