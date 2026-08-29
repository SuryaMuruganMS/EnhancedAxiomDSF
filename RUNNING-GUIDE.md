# AxiomDSF Running Guide

This guide explains how to build and run the complete AxiomDSF application on Windows.

## 1. Prerequisites

Install or verify:

- Java JDK 17 or newer
- Maven 3.9 or use the bundled Maven distribution
- Node.js 18 or newer and npm for the Angular development server
- Claude Code CLI access for real AI agent execution

Verify Java and Maven from the repository root:

```powershell
java -version
.\apache-maven-3.9.11\bin\mvn.cmd -version
```

## 2. Build the Backend

Open PowerShell in the `AxiomDSF` repository root and run:

```powershell
.\apache-maven-3.9.11\bin\mvn.cmd clean install -DskipTests
```

This builds the configuration, persistence, business, gateway, resource, and CLI modules.

## 3. Start the Backend and Packaged UI

Run the packaged resource application:

```powershell
java -jar .\resource\target\studentapi-resource-0.0.1-SNAPSHOT.jar
```

The backend and packaged Angular UI are available at:

- Application: `http://localhost:8080/`
- Health check: `http://localhost:8080/api/health`
- Swagger UI: `http://localhost:8080/swagger-ui.html`

Keep this terminal open while using the application.

## 4. Run the Angular Development UI

For live frontend development, open a second PowerShell terminal:

```powershell
Set-Location .\frontend\frontend
npm install
npm start
```

Open `http://localhost:4200/`. Angular proxies API requests to the backend at `http://localhost:8080` using `src/proxy.conf.json`.

Use the packaged UI at port `8080` when you want one application URL. Use port `4200` when editing Angular code.

## 5. Use the Workflows

1. Open the application and create a workspace.
2. Add a requirement by typing text or uploading a supported text/Markdown file.
3. Choose one of the two pipeline modes:
   - **Per-Story Pipeline**: processes the initial design and user-story stages, then supports independent story work.
   - **Full Feature Pipeline**: continues through review, low-level design, tests, coding, static analysis, and security.
4. Start the workflow.
5. Review each completed agent stage and select **Approve** to advance.
6. Use the workflow status page to monitor progress and inspect generated output.

## 6. Agent Configuration

Agent definitions are stored in `.claude/agents` as Claude Code subagent files (`<AgentName>.md`). Pipeline order and execution settings are configured in `config/src/main/resources/application.yaml`.

For local testing, the repository uses `scripts/claude.cmd` as a synchronous mock writer when the configured Claude command is unavailable. For real AI execution, update `agent.execution.claude-command` to the Claude Code CLI path on the current machine (or plain `claude` if it is on the PATH) and authenticate the CLI first with `claude login`.

## 7. Data and Generated Files

- SQLite data is stored in `data/axiomdsf.db`.
- Generated workflow files are written under `workspaces`.
- Maven output is written under module `target` folders.
- Angular dependencies and build output are written under `frontend/frontend/node_modules`, `.angular`, and `dist`.

Generated folders are ignored by Git and can be removed whenever a clean local build is needed.

## 8. Clean Rebuild

To remove generated build output and rebuild from source:

```powershell
Get-ChildItem -Directory -Recurse -Filter target | Remove-Item -Recurse -Force
Remove-Item .\frontend\frontend\node_modules, .\frontend\frontend\.angular, .\frontend\frontend\dist -Recurse -Force -ErrorAction SilentlyContinue
.\apache-maven-3.9.11\bin\mvn.cmd clean install -DskipTests
```

Do not delete `src`, `pom.xml`, `package.json`, `package-lock.json`, `.claude`, `config`, or `scripts`; they are required project files.

## 9. Troubleshooting

- **Cannot connect to backend**: confirm the Java process is running and port `8080` is free.
- **Frontend API errors on port `4200`**: start the backend on port `8080`; Angular depends on the configured proxy.
- **Claude command not found**: update `claude-command` in `application.yaml`, or use the local mock adapter for testing.
- **Build uses stale dependencies**: run the reactor build from the repository root before starting the packaged jar.
- **Port already in use**: stop the existing process or change the server port and Angular proxy target together.