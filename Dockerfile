# ========== Stage 1: build ==========
FROM eclipse-temurin:21-jdk-noble AS builder

WORKDIR /app

# Maven wrapper and POM first, so the dependency layer is cached until pom.xml changes
# (mvnw is already executable in git)
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw -B -q dependency:go-offline

# Sources (local secrets, certificates and build output are excluded by .dockerignore)
COPY src src
RUN ./mvnw -B -q package -DskipTests

# ========== Stage 2: runtime ==========
FROM eclipse-temurin:21-jre-noble

# Unprivileged system user; only the logs directory is writable by it.
# Logback writes its rolling files to ./logs
RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app --no-create-home --shell /usr/sbin/nologin app \
    && install -d -o app -g app /app/logs

WORKDIR /app

# The JAR stays root-owned and read-only for the app user
COPY --from=builder /app/target/*.jar app.jar

USER app

EXPOSE 8080

# Por defecto arranca en perfil "prod"
ENV SPRING_PROFILES_ACTIVE=prod

# Lightweight liveness probe: a static resource served by Spring MVC (no session, no database)
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD ["curl", "-fsS", "-o", "/dev/null", "http://127.0.0.1:8080/favicon.ico"]

ENTRYPOINT ["java", "-jar", "app.jar"]
