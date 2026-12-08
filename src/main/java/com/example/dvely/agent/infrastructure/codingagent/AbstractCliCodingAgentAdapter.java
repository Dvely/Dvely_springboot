package com.example.dvely.agent.infrastructure.codingagent;

import com.example.dvely.agent.application.port.out.CodingAgentCommand;
import com.example.dvely.agent.application.port.out.CodingAgentPort;
import com.example.dvely.agent.application.port.out.CodingAgentResult;
import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;

/**
 * Shared machinery for running a vendor's official CLI headlessly with the end user's own key.
 *
 * <p>Claude Code and Codex differ only in three things — which executable and subcommand to invoke,
 * which environment variable carries the key, and which vendor's credential to look up. Everything
 * that actually needs care (retry that cannot replay a half-applied edit, keeping the key out of
 * argv, mapping a timeout to its own outcome) is identical, so it lives here once instead of being
 * copied per vendor where the two copies would drift.</p>
 */
@Slf4j
abstract class AbstractCliCodingAgentAdapter implements CodingAgentPort {

    private final CodingAgentContainerRunner runner;
    private final CodingAgentProperties properties;

    protected AbstractCliCodingAgentAdapter(CodingAgentContainerRunner runner,
                                            CodingAgentProperties properties) {
        this.runner = runner;
        this.properties = properties;
    }

    /**
     * How this vendor's CLI is handed the user's key.
     *
     * <p>Not one shared mechanism, because the two CLIs genuinely differ (verified against
     * Claude Code 2.1.260 and codex-cli 0.153.2): Claude Code reads {@code ANTHROPIC_API_KEY} from
     * the environment, while Codex ignores {@code OPENAI_API_KEY} and requires a
     * {@code codex login --with-api-key} step that takes the key on stdin.</p>
     */
    protected abstract CodingAgentContainerRunner.Credential credentialing(String apiKey);

    /** Claude Code's shape: the CLI reads the key from its own environment. */
    protected static CodingAgentContainerRunner.Credential viaEnvironment(String name, String apiKey) {
        return new CodingAgentContainerRunner.Credential.EnvVar(name, apiKey);
    }

    /** Codex's shape: a login command must consume the key on stdin before the agent runs. */
    protected static CodingAgentContainerRunner.Credential viaLoginCommand(List<String> argv, String apiKey) {
        return new CodingAgentContainerRunner.Credential.LoginCommand(argv, apiKey);
    }

    /**
     * Executable plus non-interactive subcommand/flags, without the prompt. Configurable rather
     * than hard-coded because it is the one part of this integration owned by an external tool:
     * if a CLI release renames its non-interactive mode, an operator can correct it alongside the
     * image version pin instead of waiting for a code change.
     */
    protected abstract List<String> argvPrefix();

    /** Model to run, or blank to leave the CLI's own default. */
    protected abstract String model();

    /** Vendor-specific flags that come from settings rather than the fixed prefix. */
    protected List<String> extraArgs() {
        return List.of();
    }

    /** Human-readable CLI name, used only in log lines. */
    protected abstract String cliName();

    /**
     * Where this CLI finds {@code skills} (#725): the files to stage before it starts. Only asked
     * when the command carries skills — a run without them stages nothing.
     */
    protected abstract CodingAgentContainerRunner.StagedTree skillTree(CodingAgentSkills skills);

    /**
     * Flags that make this CLI use the staged skills, placed after every other flag and right
     * before the prompt; none by default. Only added when the command carries skills.
     */
    protected List<String> skillArgs() {
        return List.of();
    }

    /**
     * Reads the CLI's stdout line by line while it runs (#600), or {@code null} when this CLI's
     * output is only read at the end. The reader reports activity to
     * {@link CodingAgentCommand#onActivity()} and may turn the raw stdout into the run's answer.
     */
    protected StreamReader streamReader(CodingAgentCommand command) {
        return null;
    }

    /** One run's stdout reader. */
    protected interface StreamReader extends Consumer<String> {

        /** The run's closing text, given the stdout the runner kept. */
        String answer(String stdout);

        /**
         * Why the run failed, as the CLI reported it in the stream, or {@code null} when it did
         * not. Used in place of stderr for a failed run: a CLI printing events to stdout may print
         * its error there too and leave stderr with nothing but noise (Codex does — measured on
         * 0.153.2, a rejected key ends in a {@code turn.failed} line while stderr holds only
         * "Reading additional input from stdin...").
         */
        default String failure() {
            return null;
        }

        /** What the run used, from the CLI's closing line, or {@code null} when it did not say (#600 PR-3) */
        default RunUsage usage() {
            return null;
        }
    }

    @Override
    public final CodingAgentResult run(CodingAgentCommand command) {
        List<String> argv = new ArrayList<>(argvPrefix());
        // Both CLIs accept --model; blank means "leave the CLI's own default alone".
        if (!model().isBlank()) {
            argv.add("--model");
            argv.add(model());
        }
        argv.addAll(extraArgs());
        CodingAgentSkills skills = command.skills();
        List<CodingAgentContainerRunner.StagedTree> staged = List.of();
        if (!skills.isEmpty()) {
            argv.addAll(skillArgs());
            staged = List.of(skillTree(skills));
        }
        // The prompt is always the final, separate argv element — never concatenated into a flag
        // and never passed through a shell, so its content cannot become syntax.
        argv.add(command.prompt());

        // The key is staged as a file inside the container and picked up by a constant wrapper —
        // never on the command line, and never on a docker-java command field (see the runner).
        CodingAgentContainerRunner.Credential credential = credentialing(command.apiKey());

        StreamReader reader = streamReader(command);
        CodingAgentContainerRunner.ContainerRunOutcome outcome =
                runWithProvisionRetry(command, List.copyOf(argv), credential, reader, staged);
        String output = reader == null ? outcome.stdout() : reader.answer(outcome.stdout());
        RunUsage usage = reader == null ? null : reader.usage();
        if (usage != null) {
            // The spend is the user's own key, so every run leaves its numbers — and these are what
            // the session-resume measurement (#600 PR-3) compared.
            log.info("{} 사용량 | workspace={} {}", cliName(), command.workspaceDir(), usage.summary());
        }

        if (outcome.timedOut()) {
            log.warn("{} 실행 시간 초과: workspace={} timeout={}",
                    cliName(), command.workspaceDir(), command.timeout());
            return CodingAgentResult.timedOut(output, outcome.stderr());
        }
        if (outcome.exitCode() != 0) {
            log.warn("{} 비정상 종료: workspace={} exitCode={}",
                    cliName(), command.workspaceDir(), outcome.exitCode());
            String failure = reader == null ? null : reader.failure();
            return CodingAgentResult.failed(output,
                    failure == null || failure.isBlank() ? outcome.stderr() : failure, outcome.exitCode());
        }
        return CodingAgentResult.succeeded(output, outcome.stderr());
    }

    /**
     * Retries only {@link CodingAgentProvisionException} — a failure raised before the CLI ran, so
     * the workspace is untouched and a replay is safe. Anything thrown once the agent is executing
     * propagates: it may already have edited files, and a second run would stack a partial change
     * on top of the first.
     */
    private CodingAgentContainerRunner.ContainerRunOutcome runWithProvisionRetry(
            CodingAgentCommand command, List<String> argv,
            CodingAgentContainerRunner.Credential credential, StreamReader reader,
            List<CodingAgentContainerRunner.StagedTree> staged) {

        int attempts = Math.max(1, properties.getMaxProvisionAttempts());
        CodingAgentProvisionException last = null;

        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return runner.run(command.workspaceDir(), credential, argv, command.timeout(), reader, staged);
            } catch (CodingAgentProvisionException e) {
                last = e;
                log.warn("코딩 에이전트 컨테이너 준비 실패({}/{}): {}", attempt, attempts, e.getMessage());
                if (attempt < attempts) {
                    sleepBeforeRetry();
                }
            }
        }
        throw last;
    }

    private void sleepBeforeRetry() {
        try {
            Thread.sleep(properties.getProvisionRetryDelay().toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("코딩 에이전트 재시도 대기가 인터럽트되었습니다.", e);
        }
    }
}
