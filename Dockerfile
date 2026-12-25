FROM eclipse-temurin:25-jdk AS build

WORKDIR /workspace

COPY gradlew ./
COPY gradle ./gradle
COPY build.gradle.kts settings.gradle.kts ./
COPY iam-risk-sdk ./iam-risk-sdk
COPY src ./src

RUN chmod +x gradlew && ./gradlew bootJar --no-daemon

FROM eclipse-temurin:25-jre

WORKDIR /app
RUN useradd --system --uid 10001 --create-home app \
    && mkdir -p /var/lib/iam-risk/sqlite /var/lib/iam-risk/lucene \
    && chown -R 10001:10001 /var/lib/iam-risk
COPY --from=build --chown=10001:10001 /workspace/build/libs/app.jar /app/app.jar

USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]