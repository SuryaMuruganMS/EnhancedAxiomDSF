# AxiomDSF Project Overview

## Purpose

AxiomDSF is an AI-powered software development factory. It turns a software requirement into a guided engineering workflow by coordinating specialist agents for analysis, solution design, detailed design, user stories, test planning, coding, review, and security checks.

The application provides a web interface for creating workspaces, entering requirements, starting workflows, monitoring agent progress, reviewing generated outputs, and approving or reverting workflow stages. A command-line interface is also included for scripted or terminal-based operation.

## Architecture

AxiomDSF is a multi-module Maven application built with Java 17 and Spring Boot. Its main layers are:

- `business`: domain models, use cases, services, orchestration, agent configuration, and integrations.
- `persistence`: SQLite/JPA entities, repositories, and persistence adapters.
- `resource`: Spring Boot application, REST controllers, configuration, database schema, and API exposure.
- `gateway`: gateway boundary for external or inbound integration concerns.
- `config`: shared application configuration, including the agent pipeline definition.
- `CommandLineInterface`: terminal commands for workspace and workflow operations.
- `frontend/frontend`: Angular 17 user interface.
- `.claude/agents`: Claude Code subagent definitions for the specialist AI agents.
- `scripts`: local automation and the Claude command adapter used by agent execution.

The backend uses SQLite at `data/axiomdsf.db`. The frontend communicates with the backend through relative API paths. During development, Angular's proxy forwards `/workspace`, `/workflow`, `/requirement`, `/userstory`, and `/api` to `http://localhost:8080`.

## Workflow

1. Create a workspace and provide project context.
2. Submit a software requirement.
3. Start the agent pipeline.
4. Agents produce structured artifacts in sequence, with later agents consuming earlier outputs.
5. Review generated designs, stories, tests, and code in the workspace.
6. Approve a stage to continue, or revert it when changes are needed.
7. Inspect workflow status and generated files from the dashboard.

The configured pipeline includes requirement refinement, high-level solution, high-level design, user stories, technical review, low-level design, test-driven development, coding, static analysis, security, and review stages. Each agent has a prompt file, output directory, execution order, dependencies, and enabled/mandatory settings.

## Main API Areas

- `GET /api/health`: backend health check.
- `/workspace`: create, list, inspect, and delete workspaces.
- `/requirement`: create and retrieve workspace requirements.
- `/workflow`: start workflows, inspect status, list workflows, approve stages, and revert stages.
- `/userstory`: retrieve generated user stories.

The backend also exposes Swagger/OpenAPI documentation when enabled at `/swagger-ui.html`.

## Running Locally

### Requirements

- Java 17 or newer.
- Maven 3.9 or the bundled Maven distribution in `apache-maven-3.9.11`.
- Node.js 18 or newer for rebuilding or serving the Angular development app.
- Claude Code CLI access for real AI agent execution. The local `scripts/claude.cmd` adapter can be used for the repository's scripted test flow.

### Backend

From the repository root:

```powershell
.\apache-maven-3.9.11\bin\mvn.cmd clean install -DskipTests
.\apache-maven-3.9.11\bin\mvn.cmd -pl resource spring-boot:run
```

The API runs on `http://localhost:8080` by default. Confirm it with `http://localhost:8080/api/health`.

### Frontend

In a second terminal:

```powershell
Set-Location frontend/frontend
npm install
npm start
```

The Angular development server normally runs at `http://localhost:4200`. Open that URL while the backend is running on port `8080`.

A compiled frontend can be served from `frontend/frontend/dist/axiomdsf-frontend` with any static HTTP server, but that preview does not provide API functionality by itself.

## Configuration Notes

Agent execution settings are in `config/src/main/resources/application.yaml`. The Claude command path is machine-specific and should be updated for another developer's environment. Azure DevOps values are supplied per workspace when an integration workflow is used.

The SQLite database directory must be writable. The application initializes its schema on startup, so database contents should be backed up before changing database initialization settings or restarting during development.

## Repository Layout

```text
AxiomDSF/
|-- business/
|-- config/
|-- persistence/
|-- resource/
|-- gateway/
|-- CommandLineInterface/
|-- frontend/frontend/
|-- .claude/agents/
|-- scripts/
|-- data/
|-- pom.xml
`-- AxiomDSF-Project-Guide.md
```