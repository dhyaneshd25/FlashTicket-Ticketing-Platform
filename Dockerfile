# ---- Stage 1: Build executable WAR ----
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app

# Cache Maven dependencies before copying source code
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
RUN mvn -B -ntp clean package -DskipTests

# ---- Stage 2: Minimal runtime image ----
FROM eclipse-temurin:17-jre
WORKDIR /app

# Run as non-root user
RUN groupadd --system appuser && useradd --system --gid appuser appuser

COPY --from=build /app/target/flashticket.war /app/app.war
RUN chown appuser:appuser /app/app.war
USER appuser

# Render injects PORT at runtime; default to 8080 locally
ENV PORT=8080 \
    SERVER_SERVLET_JSP_INIT_PARAMETERS_DEVELOPMENT=false \
    FLASHTICKET_REDIS_KAFKA_ENABLED=false \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=65.0 -XX:+UseSerialGC -Djava.security.egd=file:/dev/./urandom"

EXPOSE 8080

# Use exec so Java receives SIGTERM directly during Render deploys/restarts
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -Dserver.port=${PORT} -jar /app/app.war"]
