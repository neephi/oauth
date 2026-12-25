plugins {
    java
    id("org.springframework.boot") version "4.2.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "io.github.neephi"
version = "2.1.4"
description = "oauth"

tasks.bootJar {
    archiveFileName.set("app.jar")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Keep the sample wired to the adapter sources built from this repository.
    implementation("io.github.neephi:iam-risk-core:0.3.3-SNAPSHOT")
    implementation("io.github.neephi:iam-risk-redis:0.3.3-SNAPSHOT")
    implementation("io.github.neephi:iam-risk-jdbc:0.3.3-SNAPSHOT")
    implementation("io.github.neephi:iam-risk-mongodb:0.3.3-SNAPSHOT")
    implementation("io.github.neephi:iam-risk-elasticsearch:0.3.3-SNAPSHOT")
    implementation("io.github.neephi:iam-risk-opensearch:0.3.3-SNAPSHOT")
    implementation("io.github.neephi:iam-risk-lucene:0.3.3-SNAPSHOT")
    implementation("io.github.manonworldrepository:iam-risk-core:0.2.0")
    implementation("io.github.manonworldrepository:iam-risk-spring-boot-starter:0.2.0")
    implementation("io.github.manonworldrepository:iam-risk-redis:0.2.0")
    implementation("io.github.manonworldrepository:iam-risk-ai:0.2.0")
    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework:spring-jdbc")
    runtimeOnly("com.mysql:mysql-connector-j")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.xerial:sqlite-jdbc")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter:2.0.5")
    testImplementation("com.github.dasniko:testcontainers-keycloak:4.4.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
