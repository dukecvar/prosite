# syntax=docker/dockerfile:1
FROM node:22-alpine AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:25-jdk-alpine AS backend
WORKDIR /backend
COPY backend/gradlew backend/settings.gradle.kts backend/build.gradle.kts ./
COPY backend/gradle ./gradle
RUN ./gradlew --no-daemon --version
# Resolve dependencies in their own layer before the sources are copied.
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY backend/src ./src
RUN ./gradlew --no-daemon installDist -x test

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=backend /backend/build/install/prosite-backend/ /app/
COPY --from=frontend /frontend/dist /app/static
ENV STATIC_DIR=/app/static \
    JAVA_TOOL_OPTIONS=-Xmx256m
USER app
EXPOSE 8080
ENTRYPOINT ["/app/bin/prosite-backend"]
