# syntax=docker/dockerfile:1
# ---- Stage 1: build with Maven ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
# Copy the POM first so the dependency layer is cached between builds.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B clean package -DskipTests=false

# ---- Stage 2: slim JRE runtime, non-root ----
FROM eclipse-temurin:17-jre-alpine
# Patch base packages, add wget for the healthcheck, create an unprivileged user.
RUN apk update && apk upgrade --no-cache \
    && apk add --no-cache wget \
    && addgroup -S appgroup && adduser -S -u 10001 -G appgroup appuser
WORKDIR /app
COPY --from=build /build/target/app.jar /app/app.jar
USER 10001
ENV PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
