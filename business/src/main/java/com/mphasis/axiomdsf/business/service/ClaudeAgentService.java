package com.mphasis.axiomdsf.business.service;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.mphasis.axiomdsf.persistence.entity.Workspace;

/**
 * Executes SDLC pipeline agents by invoking the Claude Code CLI ({@code claude})
 * as an OS process.
 *
 * <p>Agent personas live in {@code .claude/agents/<AgentName>.md} (Claude Code
 * subagent definition files). Each invocation runs Claude in headless print mode
 * ({@code -p}) with permissions pre-granted, pointing the model at a generated
 * {@code _Prompt.md} file that carries the task instructions plus all input data.
 */
@Service
public class ClaudeAgentService {

    private static final Logger logger = LoggerFactory.getLogger(ClaudeAgentService.class);

    @Value("${agent.execution.provider:claude-cli}")
    private String executionProvider;

    @Value("${agent.execution.claude-command:claude}")
    private String claudeCommand;

    @Value("${agent.execution.timeout-minutes:10}")
    private int timeoutMinutes;

    @Value("${agent.execution.model:}")
    private String model;

    @Value("${agent.execution.permission-mode:bypassPermissions}")
    private String permissionMode;

    private final FileStorageService fileStorageService;

    // Patterns matching Claude CLI tool-use log lines and session stats
    private static final Pattern CLI_NOISE_LINE = Pattern.compile(
            "^(●|✗|  └|  Path does not|Path does not exist"
                    + "|Total usage est:|API time spent:|Total session time:"
                    + "|Total cost \\(USD\\):|Total duration"
                    + "|Total code changes:|Breakdown by AI model:|\\s+claude-|\\s+gpt-"
                    + "|.*stored at:.*_Output|.*stored at:.*_agents/"
                    + "|\\d+ lines? read|\\d+ files? found"
                    + "|\\s+lines \\d+-\\d+"
                    + "|  \\S+_agents[/\\\\])"
    );

    // Patterns indicating Claude CLI is narrating about writing the output file.
    // When detected, everything from this point onwards should be truncated to
    // prevent the entire output from being duplicated.
    private static final Pattern WRITE_NARRATION = Pattern.compile(
            "(?i)^(I need to (write|create)|Let me (write|create|use|execute)"
                    + "|Now I'?ll (write|create)|Perfect!.*(output|file)"
                    + "|I'?ll (now )?(write|create|save|execute))"
                    // PowerShell patterns
                    + "|\\$outputPath\\s*="
                    + "|\\$\\w*[Cc]ontent\\s*=\\s*@"
                    // Python patterns: output_path = ..., content = """, with open(...), f.write(...), print(f"✓
                    + "|^\\s*output_path\\s*="
                    + "|^\\s*content\\s*=\\s*(\"\"\"|'''|r?\")"
                    + "|^\\s*with\\s+open\\(\\s*output_path"
                    + "|^\\s*f\\.write\\("
                    + "|^\\s*print\\(f?[\"'].*(?:created|written|saved|output).*[\"']\\)"
                    + "|^\\s*│\\s"
                    + "|^# OUTPUT COMPLETE"
                    + "|^\\s*(claude|opus|sonnet|haiku|gpt|o[1-4])[-\\w.]*\\s+\\d+(\\.\\d+)?k\\s+in"
                    // Generic: "Write the file" / "Create the output file" section headers
                    + "|^##?\\s*(?:Write|Create|Save)\\s+the\\s+(?:output\\s+)?file"
    );

    public ClaudeAgentService(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    /**
     * Strip Claude CLI tool-use log lines, session stats, and agent narration
     * from output. Extracts only the structured markdown content when headings
     * are present.
     */
    private String sanitizeClaudeOutput(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        String[] lines = raw.split("\n", -1);

        // Pass 1: Remove CLI noise lines
        List<String> cleaned = new ArrayList<>();
        for (String line : lines) {
            if (CLI_NOISE_LINE.matcher(line).find()) continue;
            cleaned.add(line);
        }

        // Pass 2: Extract structured markdown content.
        // Find the first heading (# ...) — that's the start of the real content.
        // Keep everything from the first heading to the end, trimming only blank trailing lines.
        int firstHeading = -1;
        for (int i = 0; i < cleaned.size(); i++) {
            String t = cleaned.get(i).trim();
            if (t.startsWith("#")) {
                firstHeading = i;
                break;
            }
        }

        int start, end;
        if (firstHeading >= 0) {
            // Start from the first heading
            start = firstHeading;
            end = cleaned.size() - 1;
            // Trim trailing blank lines
            while (end > start && cleaned.get(end).isBlank()) end--;
        } else {
            // No markdown structure — return cleaned text with leading blanks trimmed
            start = 0;
            end = cleaned.size() - 1;
        }

        // Pass 3: Detect "file write" narration and truncate.
        // The Claude CLI sometimes appends narration about HOW to write the file
        // (e.g. "I need to create the file...", "$outputPath = ...", "$content = @...")
        // followed by a code block that duplicates the entire output.
        for (int i = start; i <= end; i++) {
            if (WRITE_NARRATION.matcher(cleaned.get(i)).find()) {
                end = i - 1;
                // Trim trailing blank lines before narration
                while (end > start && cleaned.get(end).isBlank()) end--;
                break;
            }
        }

        StringBuilder sb = new StringBuilder();
        boolean contentStarted = false;
        for (int i = start; i <= end; i++) {
            String line = cleaned.get(i);
            if (!contentStarted && line.isBlank()) continue;
            contentStarted = true;
            sb.append(line).append("\n");
        }
        return sb.toString().strip();
    }

    /**
     * Invoke a Claude CLI agent using ProcessBuilder.
     * Always writes a combined prompt file (_Prompt.md) with instructions + input
     * for maximum quality. The agent reads the prompt file and writes output.
     */
    public String invokeAgent(Workspace workspace, String agentName) throws IOException, InterruptedException {
        return invokeAgent(workspace, agentName, null);
    }

    /**
     * Invoke a Claude CLI agent, optionally scoped to a specific user story for per-story agents.
     */
    public String invokeAgent(Workspace workspace, String agentName, Long userStoryId) throws IOException, InterruptedException {
        Path inputPath = fileStorageService.getAgentInputPath(workspace, agentName, userStoryId);
        Path outputPath = fileStorageService.getAgentOutputPath(workspace, agentName, userStoryId);

        if (!Files.exists(inputPath)) {
            throw new IllegalStateException("Input file not found for agent " + agentName + ": " + inputPath);
        }

        long inputSize = Files.size(inputPath);
        String inputContent = Files.readString(inputPath);
        logger.info("Invoking Claude CLI agent: {} with input ({} chars, {} bytes) at {}", agentName, inputContent.length(), inputSize, inputPath);

        // Output caching: skip LLM call if input hasn't changed since last run
        String inputHash = sha256(inputContent);
        Path hashFile = inputPath.getParent().resolve(agentName + "_input.sha256");
        if (Files.exists(outputPath) && Files.size(outputPath) > 0 && Files.exists(hashFile)) {
            String previousHash = Files.readString(hashFile).trim();
            if (inputHash.equals(previousHash)) {
                String cached = Files.readString(outputPath);
                logger.info("Cache HIT for agent {} — input unchanged (hash={}). Returning cached output ({} chars).",
                        agentName, inputHash.substring(0, 8), cached.length());
                return cached;
            }
        }

        // Project root where .claude/agents/ lives — needed for agent resolution
        Path projectRoot = Paths.get("").toAbsolutePath();

        // Workspace directory (e.g. workspaces/workspace-1_TheatreManagement)
        Path wsRelative = fileStorageService.getWorkspaceDir(workspace);
        Path wsAbsolute = projectRoot.resolve(wsRelative);
        String agentsFolder = workspace.getProjectName() + "_agents";

        // Prefer the configured claude command, but if it's missing on this machine
        // try the workspace-local mock CLI at ./scripts/claude.cmd.
        Path configuredClaude = Paths.get(claudeCommand);
        if (!configuredClaude.isAbsolute()) configuredClaude = projectRoot.resolve(configuredClaude);
        if (!Files.exists(configuredClaude)) {
            Path fallback = projectRoot.resolve("scripts").resolve("claude.cmd");
            if (Files.exists(fallback)) {
                logger.warn("Configured claude command '{}' not found. Falling back to workspace script {}", claudeCommand, fallback);
                claudeCommand = fallback.toString();
            } else {
                logger.warn("Configured claude command '{}' not found and no workspace fallback at {}. Proceeding with original value (assumed to be on PATH).", claudeCommand, fallback);
            }
        }

        // Build paths relative to workspace dir (matches agent .md template paths).
        // pb.directory is set to workspace dir so both template paths and these align.
        // For per-story agents, paths include the US-{storyId} subfolder.
        String storySubfolder = (userStoryId != null && fileStorageService.isPerStoryAgent(agentName))
                ? "/US-" + userStoryId : "";
        String outputRef = agentsFolder + "/" + agentName + storySubfolder + "/" + agentName + "_Output.md";

        // Claude Code resolves subagent personas from .claude/agents/<AgentName>.md.
        // Walk up from the working directory so the server still finds the agents
        // when launched from a subdirectory (e.g. `mvn -pl resource spring-boot:run`
        // without an explicit workingDirectory, which lands in resource/).
        Path claudeDir = locateClaudeDir(projectRoot);
        Path agentDefFile = claudeDir.resolve("agents").resolve(agentName + ".md");
        if (!Files.exists(agentDefFile)) {
            throw new IllegalStateException(
                    "Agent definition not found: " + agentDefFile
                            + ". Expected .claude/agents/" + agentName + ".md relative to the working directory ("
                            + projectRoot + "). Start the server from the project root, or the agent will run"
                            + " without its persona and produce off-template output.");
        }
        String agentDefRef = agentDefFile.toString().replace('\\', '/');

        // Always write a combined prompt file (_Prompt.md) with instructions + input.
        // The agent reads this ONE file and writes its output — maximizes quality.
        String userStoryExtra = "UserStoryAgent".equals(agentName)
                ? " Write ONLY the combined output file — individual story files are generated automatically by the system." : "";

        Path promptFilePath = inputPath.getParent().resolve(agentName + "_Prompt.md");
        String promptFileContent = String.format(
                "# %s Task\n\n"
                        + "**Project**: %s\n"
                        + "**Agent definition**: %s\n"
                        + "**Output file**: %s\n\n"
                        + "## Instructions\n"
                        + "- Read the input below carefully and produce a DETAILED, COMPREHENSIVE output.\n"
                        + "- Write your COMPLETE output to the output file path above.\n"
                        + "- **CRITICAL: You MUST strictly follow the OUTPUT TEMPLATE defined in your agent file (%s). "
                        + "Use the EXACT section headings, structure, and formatting specified in the template. "
                        + "Do NOT skip, rename, or reorder any sections. Every section from the template MUST appear in your output.**\n"
                        + "- Be thorough — include all sections, tables, diagrams, and explanations.\n"
                        + "- Do NOT abbreviate or summarize. Provide full detail for every section.\n"
                        + "- **OUTPUT SIZE LIMIT**: Your total output MUST NOT exceed 25-30 KB (~25,000-30,000 characters). Use concise tables, bullet points, and short descriptions. Avoid repetition. If content exceeds this limit, prioritize the most critical sections and summarize the rest.\n"
                        + "- Do NOT include thinking, narration, planning, or conversational text. Output ONLY the formatted markdown per the template.\n"
                        + "%s\n\n"
                        + "## Input\n\n%s",
                agentName, workspace.getProjectName(), agentDefRef, outputRef,
                agentDefRef,
                userStoryExtra.isEmpty() ? "" : "- " + userStoryExtra.trim(),
                inputContent);
        Files.writeString(promptFilePath, promptFileContent);
        logger.info("Combined prompt file written ({} chars) at {}", promptFileContent.length(), promptFilePath);

        // Headless prompt handed to `claude -p`. Claude Code has no --agent flag, so the
        // persona is applied by pointing the model at the agent definition file directly.
        String prompt = String.format(
                "You are the %s agent for project '%s'. "
                        + "First read your agent definition at %s and follow it exactly. "
                        + "Then read %s which contains your task instructions and all input data. "
                        + "You MUST strictly follow the OUTPUT TEMPLATE defined in your agent definition — use the exact section headings, structure, and formatting. "
                        + "Produce DETAILED, COMPREHENSIVE output. Write the complete result to the output file path specified inside the task file. "
                        + "Do NOT create any other files.",
                agentName, workspace.getProjectName(), agentDefRef,
                promptFilePath.toString().replace('\\', '/'));

        // Development shortcut: if claudeCommand resolves to the workspace-local
        // scripts/claude.cmd, skip launching an external process and write a
        // mock output synchronously. This makes local testing reliable.
        try {
            Path configured = Paths.get(claudeCommand);
            if (!configured.isAbsolute()) configured = projectRoot.resolve(configured);
            Path scriptsPath = projectRoot.resolve("scripts").resolve("claude.cmd");
            if (Files.exists(configured) && configured.equals(scriptsPath)) {
                logger.info("Detected workspace-local claude script ({}). Using synchronous mock writer for agent {}.", configured, agentName);
                writeMockOutput(promptFilePath, wsAbsolute, agentName, outputPath);
                String result = sanitizeClaudeOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                return result;
            }
        } catch (Exception e) {
            logger.warn("Error while checking for workspace-local claude script: {}", e.getMessage());
        }

        // Assemble the Claude Code CLI arguments once; Windows .cmd/.bat launching
        // needs them re-joined into a single `cmd /c` argument (see below).
        List<String> args = new ArrayList<>();
        args.add("-p");
        args.add(prompt);
        args.add("--permission-mode");
        args.add(permissionMode == null || permissionMode.isBlank() ? "bypassPermissions" : permissionMode.trim());
        args.add("--output-format");
        args.add("text");
        if (model != null && !model.isBlank()) {
            args.add("--model");
            args.add(model.trim());
        }
        // Add only the .claude dir (for agent resolution — avoids scanning 37K+ project
        // files) and the workspace dir (for file read/write) to the allowed directories.
        args.add("--add-dir");
        args.add(claudeDir.toString());
        args.add("--add-dir");
        args.add(wsAbsolute.toString());

        List<String> command = new ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase();
        boolean isWindows = os.contains("win");

        // On Windows, launching a .cmd/.bat script via ProcessBuilder requires
        // using "cmd /c <script>". Detect and prepare the command accordingly.
        if (isWindows && (claudeCommand.toLowerCase().endsWith(".cmd") || claudeCommand.toLowerCase().endsWith(".bat"))) {
            // When invoking a .cmd/.bat on Windows via cmd /c, pass the entire
            // command line as a single argument to cmd. ProcessBuilder will not
            // perform shell quoting for us, so we must join and quote arguments
            // ourselves to ensure paths with spaces work reliably.
            List<String> parts = new ArrayList<>();
            parts.add(claudeCommand);
            parts.addAll(args);

            // Quote any argument that contains spaces or special chars
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                String p = parts.get(i);
                if (p.contains(" ") || p.contains("\"")) {
                    // Escape inner quotes and wrap in quotes
                    p = p.replace("\"", "\\\"");
                    joined.append('"').append(p).append('"');
                } else {
                    joined.append(p);
                }
                if (i < parts.size() - 1) joined.append(' ');
            }
            command.add("cmd");
            command.add("/c");
            command.add(joined.toString());
        } else {
            command.add(claudeCommand);
            command.addAll(args);
        }
        logger.info("Claude command (resolved): {} -p <prompt for agent {}> --permission-mode {} --add-dir {} --add-dir {}",
            claudeCommand, agentName, permissionMode, claudeDir, wsAbsolute);

        ProcessBuilder pb = new ProcessBuilder(command);
        // Set working dir to workspace so paths in agent.md templates
        // AND prompt paths both resolve correctly for read/write operations.
        pb.directory(wsAbsolute.toFile());
        pb.redirectErrorStream(true);
        // Redirect stdin so the claude process gets EOF immediately (cross-platform)
        String nullDevice = isWindows ? "NUL" : "/dev/null";
        pb.redirectInput(new File(nullDevice));

        // Record output file state before invocation so we can detect agent-written output
        long outputSizeBefore = Files.exists(outputPath) ? Files.size(outputPath) : -1;

        long startTime = System.currentTimeMillis();
        logger.info("Starting claude process for agent {}...", agentName);

        Process process;
        try {
            process = pb.start();
        } catch (IOException ioe) {
            logger.warn("Failed to start Claude CLI process for agent {}: {}. Falling back to local mock writer.", agentName, ioe.getMessage());
            // Attempt fallback: parse prompt file and write a mock output file so workflow can continue.
            try {
                writeMockOutput(promptFilePath, wsAbsolute, agentName, outputPath);
                String result = sanitizeClaudeOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                logger.info("Agent {} fallback mock output written to {} ({} chars)", agentName, outputPath, result.length());
                return result;
            } catch (Exception ex) {
                throw new IOException("Failed to start Claude CLI and fallback mock writer failed: " + ex.getMessage(), ioe);
            }
        }

        // Read stdout/stderr in a background thread so the pipe buffer doesn't fill and block
        CompletableFuture<String> stdoutFuture = CompletableFuture.supplyAsync(() -> {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            } catch (IOException e) {
                logger.warn("Error reading claude stdout for {}: {}", agentName, e.getMessage());
            }
            return sb.toString().trim();
        });

        // Wait for process to exit (this is the primary wait)
        boolean finished = process.waitFor(timeoutMinutes, TimeUnit.MINUTES);
        long elapsed = (System.currentTimeMillis() - startTime) / 1000;

        if (!finished) {
            logger.error("Claude CLI timed out after {} minutes for agent {}. Killing process.", timeoutMinutes, agentName);
            process.destroyForcibly();
            process.waitFor(10, TimeUnit.SECONDS);

            // Even if timed out, check if the agent wrote the output file
            if (Files.exists(outputPath) && Files.size(outputPath) > 0
                    && Files.size(outputPath) != outputSizeBefore) {
                String result = sanitizeClaudeOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                logger.info("Agent {} timed out but output file exists ({} chars). Using it.", agentName, result.length());
                return result;
            }

            throw new IOException("Claude CLI timed out after " + timeoutMinutes + " minutes for agent: " + agentName);
        }

        int exitCode = process.exitValue();
        long minutes = elapsed / 60;
        long seconds = elapsed % 60;
        logger.info("Agent {} completed in {}m {}s (exit code {})", agentName, minutes, seconds, exitCode);

        // Get captured stdout (should be ready since process exited)
        String cliOutput;
        try {
            cliOutput = stdoutFuture.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.warn("Could not read claude stdout for {}: {}", agentName, e.getMessage());
            cliOutput = "";
        }

        if (exitCode != 0) {
            logger.error("Claude CLI exited with code {} for agent {}. Output:\n{}", exitCode, agentName, cliOutput);
            // Even on non-zero exit, check if the output file was written
            if (Files.exists(outputPath) && Files.size(outputPath) > 0
                    && Files.size(outputPath) != outputSizeBefore) {
                String result = sanitizeClaudeOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                logger.warn("Agent {} exited with error but output file exists ({} chars). Using it.", agentName, result.length());
                return result;
            }
            // Attempt fallback to mock-writer if no output file found
            try {
                writeMockOutput(promptFilePath, wsAbsolute, agentName, outputPath);
                String result = sanitizeClaudeOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                logger.warn("Agent {} claude exit {} — fallback mock output written to {} ({} chars).", agentName, exitCode, outputPath, result.length());
                return result;
            } catch (Exception e) {
                throw new IOException("Claude CLI failed for agent " + agentName
                        + " (exit code " + exitCode + "): " + cliOutput, e);
            }
        }

        // Prefer the output file written by the Claude agent.
        // Fall back to CLI stdout if the agent did not write the file.
        // Sanitize to strip CLI tool-use logs and session stats.
        String result;
        if (Files.exists(outputPath) && Files.size(outputPath) > 0
                && Files.size(outputPath) != outputSizeBefore) {
            result = sanitizeClaudeOutput(Files.readString(outputPath));
            Files.writeString(outputPath, result);
            logger.info("Agent {} output read from file: {} ({} chars)", agentName, outputPath, result.length());
        } else if (!cliOutput.isEmpty()) {
            result = sanitizeClaudeOutput(cliOutput);
            Files.createDirectories(outputPath.getParent());
            Files.writeString(outputPath, result);
            logger.info("Agent {} output captured from CLI stdout: {} ({} chars)", agentName, outputPath, result.length());
        } else {
            logger.warn("Claude CLI returned no output for agent {}", agentName);
            result = "";
        }

        // If result is empty after sanitization, write a notice so the file is not 0 bytes
        if (result == null || result.isBlank()) {
            result = "# Agent Output Empty\n\nThe agent completed but produced no output content. "
                    + "This may happen if the Claude CLI failed to write the output file.\n\n"
                    + "**Recommended action**: Use **Rework** with feedback to re-run this agent.";
            Files.createDirectories(outputPath.getParent());
            Files.writeString(outputPath, result);
            logger.warn("Agent {} produced empty output after sanitization. Wrote fallback notice to {}", agentName, outputPath);
        }

        // Save input hash for caching on next run
        Files.writeString(hashFile, inputHash);

        return result;
    }

    /**
     * Find the nearest {@code .claude} directory containing an {@code agents}
     * folder, starting at {@code start} and walking up toward the filesystem root.
     * Falls back to {@code start/.claude} so the caller reports a sensible path
     * in its "not found" error.
     */
    private static Path locateClaudeDir(Path start) {
        for (Path dir = start; dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve(".claude");
            if (Files.isDirectory(candidate.resolve("agents"))) {
                return candidate;
            }
        }
        return start.resolve(".claude");
    }

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Local mock writer used as a fallback during local testing when the Claude
     * CLI is unavailable or fails. Reads the prompt file to find the
     * "**Output file**:" line and writes a small markdown output there.
     */
    private void writeMockOutput(Path promptFilePath, Path wsAbsolute, String agentName, Path expectedOutputPath) throws IOException {
        if (!Files.exists(promptFilePath)) {
            throw new IOException("Prompt file not found for mock output: " + promptFilePath);
        }

        String prompt = Files.readString(promptFilePath);
        String outRef = null;
        for (String line : prompt.split("\n")) {
            String t = line.trim();
            if (t.startsWith("**Output file**:")) {
                outRef = t.substring("**Output file**:".length()).trim();
                break;
            }
        }

        Path outPath;
        if (outRef == null || outRef.isBlank()) {
            outPath = expectedOutputPath;
        } else {
            // Normalize slashes
            outRef = outRef.replace('/', File.separatorChar);
            Path p = Paths.get(outRef);
            if (!p.isAbsolute()) {
                outPath = wsAbsolute.resolve(p).normalize();
            } else {
                outPath = p;
            }
        }

        Files.createDirectories(outPath.getParent());
        String content = "# " + agentName + " Mock Output\n\n" +
                "This file was generated by the local mock writer because the Claude CLI was not available.\n\n" +
                "**Source Prompt**: " + promptFilePath.toString() + "\n";
        Files.writeString(outPath, content);
    }
}
