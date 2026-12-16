# syntax=docker/dockerfile:1

# ---- Build stage: compile and package with the pinned Maven wrapper ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
# The cache mount keeps downloaded dependencies between builds without baking them into a layer.
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests

# ---- Run stage: only the JRE and the jar, as a non-root user ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --no-create-home tortoise
COPY --from=build /app/target/tortoise-*.jar app.jar
USER tortoise
# Containers run the production profile unless told otherwise. It has no default secrets, so the
# app refuses to start until TORTOISE_JWT_SECRET and the DB_* variables are provided.
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
