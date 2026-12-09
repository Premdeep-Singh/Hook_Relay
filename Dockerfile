# syntax=docker/dockerfile:1

# Build stage
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN --mount=type=cache,target=/root/.m2 mvn package -DskipTests -B

# Runtime stage
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

RUN groupadd -r hookrelay && useradd -r -g hookrelay hookrelay

COPY --from=build /app/target/hook-relay-*.jar app.jar
RUN chown hookrelay:hookrelay app.jar

USER hookrelay
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=3 \
    CMD curl -f http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
