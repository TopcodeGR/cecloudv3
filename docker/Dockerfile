# CE Cloud v3: one image, the Angular app served by the Spring Boot jar.
# Build from v3/:  docker build -f docker/Dockerfile -t cecloud-v3 .
# Configuration comes from the environment only (see README: DB_*, S3_*, PUBLIC_BASE_URL, TERMS_URL, ...).

FROM node:22-alpine AS frontend
WORKDIR /src
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npx ng build --configuration production

FROM maven:3-eclipse-temurin-21 AS backend
WORKDIR /src
COPY backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=frontend /src/dist/browser ./src/main/resources/static
# tests run in CI/dev with Testcontainers (they need Docker); the image build only packages
RUN mvn -q -B -DskipTests package && cp target/cecloud.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --home /app cecloud && mkdir -p /app /data/blobs && chown -R cecloud /app /data
WORKDIR /app
COPY --from=backend /app.jar /app/app.jar
USER cecloud
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.awt.headless=true"
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s CMD wget -qO- http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
