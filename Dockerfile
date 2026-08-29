# syntax=docker/dockerfile:1
#
# One image that is the whole product: the Spring Boot jar with the Angular SPA
# baked into its static resources (frontend-maven-plugin does this during
# `mvn package`), plus Node and the Claude Code CLI that the agent runner spawns.
#
# Build:  docker build -t axiomdsf .
# Run:    see deploy/docker-compose.yml

# ---------------------------------------------------------------------------
# Stage 1 — build the self-contained boot jar
# ---------------------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src

# Full source in one layer. The `frontend` module downloads its own Node
# (v20.11.1), runs `ng build --configuration=production`, and copies the dist
# into resource/src/main/resources/static. It is declared before `resource` in
# the parent <modules>, so the reactor builds it first and the SPA is in place
# when `resource` packages.
#
# Only the modules the boot jar needs are built (+ `frontend` for the SPA).
# `CommandLineInterface` is skipped — it is not on the runtime path and a
# failure there should not block a deploy.
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -B -ntp -DskipTests \
        -pl frontend,config,persistence,business,gateway,resource -am \
        package

# ---------------------------------------------------------------------------
# Stage 2 — runtime: JRE + Node + Claude Code CLI
# ---------------------------------------------------------------------------
FROM node:20-bookworm-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      openjdk-17-jre-headless ca-certificates git tini \
 && npm install -g @anthropic-ai/claude-code \
 && apt-get purge -y --auto-remove \
 && rm -rf /var/lib/apt/lists/*

# The app resolves workspaces/ and the per-operator SQLite files relative to
# its working directory, and ClaudeAgentService walks up from here looking for
# .claude/agents/<AgentName>.md. Everything mutable therefore lives under /data,
# which docker-compose mounts as a named volume.
WORKDIR /data
COPY --from=build /src/.claude            /data/.claude
COPY --from=build /src/resource/target/*.jar /app/app.jar

# Linux: the checked-in application.yaml points claude-command at a Windows path.
# Spring relaxed binding maps this env var onto agent.execution.claude-command.
ENV AGENT_EXECUTION_CLAUDE_COMMAND=claude \
    JAVA_OPTS="-Xmx1g -XX:MaxRAMPercentage=75"

EXPOSE 8080
ENTRYPOINT ["/usr/bin/tini","--","sh","-c","exec java $JAVA_OPTS -jar /app/app.jar"]
