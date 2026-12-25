# syntax=docker/dockerfile:1

# Frontend: Node 20.18 (package.json engines / vast-cortex-web pom)
FROM node:20.18.0-bookworm-slim AS frontend
WORKDIR /workspace/vast-cortex-web
COPY vast-cortex-web/package.json vast-cortex-web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm \
    npm ci --registry=https://registry.npmmirror.com
COPY vast-cortex-web/ ./
RUN npm run build

# Maven package on JDK 17. Node is copied in because vast-cortex-web still invokes npm.
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace

COPY --from=frontend /usr/local/bin/node /usr/local/bin/node
COPY --from=frontend /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -sf /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
 && ln -sf /usr/local/lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx \
 && node -v \
 && npm -v

COPY pom.xml .
COPY vast-cortex-common/pom.xml vast-cortex-common/
COPY vast-cortex-platform/pom.xml vast-cortex-platform/
COPY vast-cortex-llm/pom.xml vast-cortex-llm/
COPY vast-cortex-rag/pom.xml vast-cortex-rag/
COPY vast-cortex-mcp/pom.xml vast-cortex-mcp/
COPY vast-cortex-agent/pom.xml vast-cortex-agent/
COPY vast-cortex-web/pom.xml vast-cortex-web/
COPY vast-cortex-bootstrap/pom.xml vast-cortex-bootstrap/

COPY vast-cortex-common vast-cortex-common
COPY vast-cortex-platform vast-cortex-platform
COPY vast-cortex-llm vast-cortex-llm
COPY vast-cortex-rag vast-cortex-rag
COPY vast-cortex-mcp vast-cortex-mcp
COPY vast-cortex-agent vast-cortex-agent
COPY vast-cortex-web vast-cortex-web
COPY vast-cortex-bootstrap vast-cortex-bootstrap
COPY assembly assembly

# Reuse the frontend stage output; Maven still rebuilds the SPA via the web module.
COPY --from=frontend /workspace/vast-cortex-web/target/classes/static/console \
    vast-cortex-web/target/classes/static/console

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -DskipTests package \
 && cp vast-cortex-bootstrap/target/vast-cortex-bootstrap-*.jar /workspace/vast-cortex.jar

# Runtime: slim JRE 17, non-root, health probe on GET /api/v1/health
FROM eclipse-temurin:17-jre-jammy AS runtime

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system --gid 10001 vastcortex \
 && useradd --system --uid 10001 --gid vastcortex --home-dir /app --shell /usr/sbin/nologin vastcortex

WORKDIR /app

COPY --from=build /workspace/vast-cortex.jar /app/vast-cortex.jar
RUN mkdir -p /app/logs /app/.vast-cortex-workspace /app/knowledge \
 && chown -R vastcortex:vastcortex /app

ENV SERVER_PORT=18085 \
    VAST_CORTEX_LOG_DIR=/app/logs \
    VAST_CORTEX_KNOWLEDGE_PATH=/app/knowledge \
    VAST_CORTEX_AGENT_WORKSPACE_DIR=/app/.vast-cortex-workspace \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"

USER vastcortex

EXPOSE 18085

HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=8 \
  CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/v1/health" || exit 1

ENTRYPOINT ["java", "-jar", "/app/vast-cortex.jar"]
