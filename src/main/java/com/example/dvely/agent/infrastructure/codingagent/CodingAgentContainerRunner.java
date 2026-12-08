package com.example.dvely.agent.infrastructure.codingagent;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.CreateContainerResponse;
import com.github.dockerjava.api.command.ExecCreateCmdResponse;
import com.github.dockerjava.api.exception.ConflictException;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Network;
import com.github.dockerjava.api.model.StreamType;
import com.github.dockerjava.api.model.Volume;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.okhttp.OkDockerHttpClient;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Runs one command inside a throwaway, isolated container built from the coding-agent image.
 *
 * <p><b>Why this does not reuse {@code DockerContainerService}:</b> that class encodes the
 * <i>preview</i> container policy — a published port on loopback, the shared {@code qeploy-preview}
 * bridge, a fixed 10-minute exec bound. A coding-agent run publishes no port, wants its own
 * lifetime bound, and must not share a network with preview sessions. Keeping this separate also
 * keeps the coding-agent unit off a file the provisioning/preview work edits frequently.</p>
 *
 * <p><b>Why argv and not a shell string:</b> the command is handed to Docker as an argument vector,
 * never through {@code sh -c}. A prompt is arbitrary user text; interpolating it into a shell line
 * would be a command-injection hole, and quoting it correctly is the kind of thing that is right
 * until the day it isn't. With argv there is no shell to inject into.</p>
 *
 * <p><b>Why the key never rides on a docker-java command object:</b> both credential shapes stage
 * the secret as a short-lived file via the archive API and let a constant shell wrapper pick it up.
 * The obvious alternative — {@code ExecCreateCmd#withEnv} — leaks: docker-java 3.7.1's
 * {@code AbstrDockerCmd.exec()} logs {@code LOGGER.debug("Cmd: {}", this)} and its
 * {@code toString()} is a reflective dump of every field, so with
 * {@code logging.level.com.github.dockerjava=DEBUG} the key appears in the application log
 * verbatim (reproduced against 3.7.1 + logback). Staging keeps the secret out of every field that
 * dump can reach; it is never in the container config, the exec's env, argv, or an exception
 * message. The prompt still rides in {@code cmd} and would appear at DEBUG, which is why
 * {@code application.yaml} also pins that logger to WARN.</p>
 */
@Slf4j
@Component
public class CodingAgentContainerRunner {

    private static final String AGENT_LABEL = "qeploy.codingAgent";

    private static final long PROXY_MEMORY_BYTES = 128L << 20;
    private static final String PROXY_CONF_DIR = "/etc/tinyproxy";
    private static final String PROXY_CONF_ENTRY = "qeploy.conf";
    private static final String PROXY_CONF_PATH = PROXY_CONF_DIR + "/" + PROXY_CONF_ENTRY;
    private static final String PROXY_ALLOW_ENTRY = "qeploy-allow.txt";

    private final DockerClient dockerClient;
    private final CodingAgentProperties properties;

    // Explicit @Autowired because the test seam below makes this a two-constructor bean, and
    // Spring will not guess between them.
    @Autowired
    public CodingAgentContainerRunner(CodingAgentProperties properties) {
        this.properties = properties;
        String dockerHost = System.getProperty("os.name").toLowerCase().contains("win")
                ? "npipe:////./pipe/docker_engine"
                : "unix:///var/run/docker.sock";
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder()
                .withDockerHost(dockerHost)
                .build();
        var httpClient = new OkDockerHttpClient.Builder()
                .dockerHost(config.getDockerHost())
                .sslConfig(config.getSSLConfig())
                .build();
        this.dockerClient = DockerClientImpl.getInstance(config, httpClient);
    }

    /** Test seam, mirroring {@code DockerContainerService}'s package-private constructor. */
    CodingAgentContainerRunner(DockerClient dockerClient, CodingAgentProperties properties) {
        this.dockerClient = dockerClient;
        this.properties = properties;
    }

    /**
     * How a vendor's CLI is handed the end user's key. The two shapes exist because the CLIs
     * genuinely differ, not as a convenience: Codex ignores {@code OPENAI_API_KEY} and only accepts
     * a key through {@code codex login --with-api-key} on stdin (measured against codex-cli
     * 0.153.2, where the env route returns "401 Missing bearer"), while Claude Code reads
     * {@code ANTHROPIC_API_KEY} from its environment.
     *
     * <p>Both are delivered by staging a file, never by a docker-java command field — see the class
     * javadoc for why that distinction matters.</p>
     */
    public sealed interface Credential {

        /** Run {@code argv} first with the secret as its stdin, then run the agent. */
        record LoginCommand(List<String> argv, String secret) implements Credential {}

        /** Export the secret as {@code name} into the agent's own process environment. */
        record EnvVar(String name, String secret) implements Credential {}
    }

    /**
     * Files to place in the agent's container before anything runs in it (#725 — the default
     * skills). Not secret: directories land as 0755 and files as 0644, owned by root, so the CLI can
     * read them and the agent cannot mistake them for its own work.
     *
     * <p>Staged on the container's own filesystem, never the bind-mounted workspace — that is the
     * user's repository, and everything in it is carried back into their project after the run.</p>
     *
     * @param parentDir an absolute directory that already exists in the image ({@code /opt},
     *                  {@code /etc}); the archive API refuses a destination that does not
     * @param files     path under {@code parentDir} → UTF-8 text. Every directory on the way is
     *                  created with the tree, so {@code codex/skills/x/SKILL.md} under {@code /etc}
     *                  also creates {@code /etc/codex} and {@code /etc/codex/skills}
     */
    public record StagedTree(String parentDir, Map<String, String> files) {

        /** A plain name, dot-files included ({@code .claude-plugin}), but never {@code .} or {@code ..}. */
        private static final java.util.regex.Pattern SEGMENT =
                java.util.regex.Pattern.compile("(?!\\.\\.?$)[A-Za-z0-9._][A-Za-z0-9._-]*");

        public StagedTree {
            if (parentDir == null || !parentDir.startsWith("/") || parentDir.contains("..")) {
                throw new IllegalArgumentException("스테이징 위치가 절대 경로가 아닙니다: " + parentDir);
            }
            if (files == null || files.isEmpty()) {
                throw new IllegalArgumentException("스테이징할 파일이 없습니다: " + parentDir);
            }
            for (Map.Entry<String, String> file : files.entrySet()) {
                // A tar entry may name ../../etc/passwd; only plain relative segments get through.
                for (String segment : file.getKey().split("/", -1)) {
                    if (!SEGMENT.matcher(segment).matches()) {
                        throw new IllegalArgumentException("스테이징 경로가 올바르지 않습니다: " + file.getKey());
                    }
                }
                if (file.getValue() == null) {
                    throw new IllegalArgumentException("스테이징할 내용이 없습니다: " + file.getKey());
                }
            }
            files = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(files));
        }

        /** Every directory the files sit in, parents first, each ending in {@code /}. */
        java.util.SortedSet<String> directories() {
            java.util.SortedSet<String> dirs = new java.util.TreeSet<>();
            for (String path : files.keySet()) {
                for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) {
                    dirs.add(path.substring(0, slash + 1));
                }
            }
            return dirs;
        }

        @Override
        public String toString() {
            return "StagedTree[" + parentDir + ", files=" + files.keySet() + "]";
        }
    }

    /**
     * @param hostWorkspaceDir absolute host path of the checkout, bind-mounted read-write
     * @param credential       how to hand the CLI its key, or {@code null} for none
     * @param argv             the command to run, already split into arguments (no shell)
     * @param timeout          wall-clock bound; on expiry the container is killed
     */
    public ContainerRunOutcome run(String hostWorkspaceDir,
                                   Credential credential,
                                   List<String> argv,
                                   Duration timeout) {
        return run(hostWorkspaceDir, credential, argv, timeout, null);
    }

    /**
     * @param stdoutLines when non-null, gets the agent's stdout one line at a time as it arrives
     *                    (#600), and the outcome keeps only the last {@link #STREAMED_STDOUT_TAIL}
     *                    bytes — a streaming CLI echoes every tool result, so its stdout grows
     *                    with the files it reads and the caller has already seen it line by line.
     *                    A throwing listener never stops the run
     */
    public ContainerRunOutcome run(String hostWorkspaceDir,
                                   Credential credential,
                                   List<String> argv,
                                   Duration timeout,
                                   Consumer<String> stdoutLines) {
        return run(hostWorkspaceDir, credential, argv, timeout, stdoutLines, List.of());
    }

    /**
     * @param staged files placed in the container after it starts and before the first exec
     *               (#725); empty stages nothing. A failure here is a provision failure — nothing
     *               has run yet, so the adapter may retry on a fresh container
     */
    public ContainerRunOutcome run(String hostWorkspaceDir,
                                   Credential credential,
                                   List<String> argv,
                                   Duration timeout,
                                   Consumer<String> stdoutLines,
                                   List<StagedTree> staged) {
        assertImagePresent();

        CodingAgentProperties.Egress egress = properties.getEgress();
        String network = null;
        String proxyId = null;
        if (egress.isEnabled()) {
            network = ensureInternalNetwork(egress);
            proxyId = startEgressProxy(egress, network);
        }
        try {
            return runInContainer(hostWorkspaceDir, network, credential, argv, timeout, stdoutLines,
                    staged == null ? List.of() : staged);
        } finally {
            if (proxyId != null) {
                removeQuietly(proxyId);
            }
        }
    }

    private ContainerRunOutcome runInContainer(String hostWorkspaceDir,
                                               String network,
                                               Credential credential,
                                               List<String> argv,
                                               Duration timeout,
                                               Consumer<String> stdoutLines,
                                               List<StagedTree> staged) {
        String containerId = createAndStart(hostWorkspaceDir, network);
        try {
            for (StagedTree tree : staged) {
                stageTree(containerId, tree);
            }
            return switch (credential) {
                case Credential.LoginCommand login -> {
                    ContainerRunOutcome auth =
                            exec(containerId, login.argv(), login.secret(), null, timeout, null);
                    // Failing here rather than running the agent anyway: without a credential the
                    // agent would burn its whole timeout retrying a 401, and the resulting output
                    // would blame the model instead of the missing key.
                    yield (auth.timedOut() || auth.exitCode() != 0)
                            ? auth
                            : exec(containerId, argv, null, null, timeout, stdoutLines);
                }
                case Credential.EnvVar env ->
                        exec(containerId, argv, env.secret(), env.name(), timeout, stdoutLines);
                case null -> exec(containerId, argv, null, null, timeout, stdoutLines);
            };
        } finally {
            removeQuietly(containerId);
        }
    }

    /**
     * The image is built locally and never pulled. Pulling on absence would mean that a typo in
     * the configured name, or a public image squatting that name, gets to execute with a user's
     * real API key in its environment — so a missing image is a hard, explicit failure instead.
     */
    private void assertImagePresent() {
        try {
            dockerClient.inspectImageCmd(properties.getImage()).exec();
        } catch (NotFoundException e) {
            throw new CodingAgentProvisionException(
                    "코딩 에이전트 이미지가 없습니다: " + properties.getImage()
                            + " — docker/coding-agent/Dockerfile 로 먼저 빌드해주세요.", e);
        }
    }

    /**
     * Creates the internal network if absent, and warns when an existing one is not internal.
     *
     * <p>Not auto-repaired: a live network may already have containers attached, and recreating it
     * under them would be worse than the warning. This mirrors how the preview network verifies its
     * own ICC setting — the failure mode being guarded against is a network that silently lost the
     * property the whole containment rests on.</p>
     */
    private String ensureInternalNetwork(CodingAgentProperties.Egress egress) {
        String name = egress.getNetworkName();
        // Docker's name filter matches substrings, so an exact check avoids mistaking a leftover
        // "qeploy-coding-agent-old" for the real one.
        Optional<Network> existing = dockerClient.listNetworksCmd().withNameFilter(name).exec()
                .stream().filter(n -> name.equals(n.getName())).findFirst();
        if (existing.isPresent()) {
            if (!Boolean.TRUE.equals(existing.get().getInternal())) {
                log.warn("코딩 에이전트 네트워크가 internal 이 아닙니다 — egress 격리가 실제로는 걸려 있지 않습니다: {}", name);
            }
            return name;
        }
        try {
            dockerClient.createNetworkCmd()
                    .withName(name)
                    .withDriver("bridge")
                    // No default route for members: the proxy sidecar, which is additionally
                    // attached to a normal network, becomes the only way out.
                    .withInternal(true)
                    .exec();
            log.info("코딩 에이전트 internal 네트워크 생성: {}", name);
        } catch (ConflictException e) {
            log.debug("코딩 에이전트 네트워크가 동시 생성 레이스로 이미 존재함: {}", name);
        }
        return name;
    }

    /**
     * Starts the CONNECT-filtering proxy that is the agent's only route out, on the same image so
     * no second image has to be built or trusted.
     */
    private String startEgressProxy(CodingAgentProperties.Egress egress, String network) {
        try {
            CreateContainerResponse proxy = dockerClient.createContainerCmd(properties.getImage())
                    .withHostConfig(HostConfig.newHostConfig()
                            .withMemory(PROXY_MEMORY_BYTES)
                            .withMemorySwap(PROXY_MEMORY_BYTES)
                            .withPidsLimit(64L)
                            .withCapDrop(Capability.ALL)
                            // tinyproxy drops to `nobody` after binding, which needs SETUID/SETGID.
                            .withCapAdd(Capability.SETUID, Capability.SETGID)
                            .withSecurityOpts(List.of("no-new-privileges"))
                            .withNetworkMode(network))
                    .withLabels(Map.of(AGENT_LABEL, "true"))
                    .withAliases(egress.getProxyAlias())
                    .withCmd("tinyproxy", "-d", "-c", PROXY_CONF_PATH)
                    .exec();

            // Config is staged before start; tinyproxy reads it once at boot and exits on a bad file.
            stageFile(proxy.getId(), PROXY_CONF_DIR, PROXY_CONF_ENTRY, proxyConf(egress), 0644);
            stageFile(proxy.getId(), PROXY_CONF_DIR, PROXY_ALLOW_ENTRY, allowList(egress), 0644);

            // The second attachment is what gives the proxy — and only the proxy — a route out.
            dockerClient.connectToNetworkCmd()
                    .withContainerId(proxy.getId())
                    .withNetworkId("bridge")
                    .exec();

            dockerClient.startContainerCmd(proxy.getId()).exec();
            return proxy.getId();
        } catch (CodingAgentProvisionException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new CodingAgentProvisionException("코딩 에이전트 egress 프록시 기동에 실패했습니다.", e);
        }
    }

    /**
     * {@code Filter} must precede the {@code Filter*} options — tinyproxy 1.11 rejects the file
     * outright otherwise, and it exits rather than starting unfiltered.
     */
    private static String proxyConf(CodingAgentProperties.Egress egress) {
        return """
                User nobody
                Group nobody
                Port %d
                Listen 0.0.0.0
                Timeout 600
                MaxClients 50
                Allow 0.0.0.0/0
                ConnectPort 443
                Filter "%s"
                FilterExtended On
                FilterURLs Off
                FilterDefaultDeny Yes
                """.formatted(egress.getProxyPort(), PROXY_CONF_DIR + "/" + PROXY_ALLOW_ENTRY);
    }

    /** Anchored, dot-escaped patterns so an entry matches one host and not its subdomains. */
    private static String allowList(CodingAgentProperties.Egress egress) {
        return egress.getAllowedHosts().stream()
                .map(host -> "^" + host.replace(".", "\\.") + "$")
                .collect(java.util.stream.Collectors.joining("\n")) + "\n";
    }

    private String createAndStart(String hostWorkspaceDir, String network) {
        try {
            // Isolation mirrors the preview policy (BI-194) minus the parts that only make sense
            // for a served preview: no exposed port, and no shared bridge network. Capabilities
            // are dropped to the set npm's lifecycle scripts need, privilege escalation is off,
            // and memory/CPU/pids are capped so a runaway agent cannot starve the host.
            CreateContainerResponse container = dockerClient.createContainerCmd(properties.getImage())
                    .withHostConfig(HostConfig.newHostConfig()
                            .withBinds(new Bind(hostWorkspaceDir,
                                    new Volume(properties.getWorkspaceMountPath())))
                            .withMemory(properties.getMemoryBytes())
                            .withMemorySwap(properties.getMemoryBytes())
                            .withNanoCPUs(properties.getNanoCpus())
                            .withPidsLimit(properties.getPidsLimit())
                            .withCapDrop(Capability.ALL)
                            .withCapAdd(Capability.CHOWN, Capability.SETUID, Capability.SETGID)
                            .withSecurityOpts(List.of("no-new-privileges"))
                            // Internal network when egress containment is on; null leaves Docker's
                            // default (the shared bridge, unrestricted) — that is the opt-out.
                            .withNetworkMode(network))
                    .withLabels(Map.of(AGENT_LABEL, "true"))
                    .withWorkingDir(properties.getWorkspaceMountPath())
                    // Proxy settings are not secret, so the container config is the right home for
                    // them — unlike the API key, which is staged as a file precisely to stay out of
                    // any field docker-java might dump. The telemetry switches keep Claude Code
                    // from stalling on non-essential hosts the allowlist blocks.
                    .withEnv(network == null ? List.of() : List.of(
                            "HTTPS_PROXY=" + properties.getEgress().proxyUrl(),
                            "HTTP_PROXY=" + properties.getEgress().proxyUrl(),
                            "https_proxy=" + properties.getEgress().proxyUrl(),
                            "http_proxy=" + properties.getEgress().proxyUrl(),
                            "NO_PROXY=",
                            "DISABLE_TELEMETRY=1",
                            "DISABLE_ERROR_REPORTING=1",
                            "CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1"))
                    .exec();

            dockerClient.startContainerCmd(container.getId()).exec();
            return container.getId();
        } catch (CodingAgentProvisionException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new CodingAgentProvisionException("코딩 에이전트 컨테이너 생성에 실패했습니다.", e);
        }
    }

    /**
     * Where a step's stdin payload is staged inside the container. Under {@code /run} so it lives
     * on the container's own filesystem (never the bind-mounted workspace) and dies with it.
     */
    private static final String STDIN_REMOTE_DIR = "/run";
    private static final String STDIN_ENTRY = "qeploy/stdin";
    private static final String STDIN_PATH = STDIN_REMOTE_DIR + "/" + STDIN_ENTRY;

    /**
     * Constant wrapper that feeds the staged file to the real command as stdin, then deletes it.
     *
     * <p>The command's argv is passed as positional parameters and expanded with {@code "$@"} —
     * it is never interpolated into this string, so a prompt or flag can contain any shell
     * metacharacter without becoming syntax. Only this fixed text is ever parsed by the shell.</p>
     */
    private static final String STDIN_WRAPPER =
            "\"$@\" < " + STDIN_PATH + "; s=$?; rm -f " + STDIN_PATH + "; exit $s";

    /** Env var names we will interpolate into a shell wrapper. Anything else is rejected. */
    private static final java.util.regex.Pattern ENV_NAME =
            java.util.regex.Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /**
     * Constant-shaped wrapper that reads the staged file into {@code name}, deletes the file, and
     * execs the real command. Only {@code name} is interpolated, and it is validated against
     * {@link #ENV_NAME} first — argv still rides as positional parameters, never as text.
     */
    private static String envWrapper(String name) {
        if (!ENV_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("환경변수 이름이 올바르지 않습니다: " + name);
        }
        return name + "=\"$(cat " + STDIN_PATH + ")\"; rm -f " + STDIN_PATH
                + "; export " + name + "; exec \"$@\"";
    }

    /**
     * @param secret  value to stage into the container, or {@code null} for no credential
     * @param envName when non-null, the secret is exported under this name for {@code argv};
     *                when null, it is redirected into {@code argv}'s stdin instead
     */
    private ContainerRunOutcome exec(String containerId,
                                     List<String> argv,
                                     String secret,
                                     String envName,
                                     Duration timeout,
                                     Consumer<String> stdoutLines) {
        // Only the executable name is logged. argv carries the prompt (which can contain source
        // code) and the secret is staged separately; neither belongs in a log line.
        log.debug("코딩 에이전트 exec: containerId={} cmd={}", containerId, argv.isEmpty() ? "?" : argv.getFirst());

        // The secret is delivered by staging a file, never by ExecStartCmd#withStdIn or
        // ExecCreateCmd#withEnv. withStdIn does not work at all on this codebase's OkHttp
        // transport (measured: it closes its half of the hijacked stream and the response reader
        // dies with AsynchronousCloseException mid-command). withEnv works but leaks — docker-java
        // reflectively dumps every command field into a DEBUG log line. The archive upload is an
        // ordinary HTTP PUT with no hijacking and no field to dump.
        List<String> command = argv;
        if (secret != null) {
            stageSecret(containerId, secret);
            String wrapper = envName == null ? STDIN_WRAPPER : envWrapper(envName);
            List<String> wrapped = new ArrayList<>(List.of("sh", "-c", wrapper, "sh"));
            wrapped.addAll(argv);
            command = wrapped;
        }

        ExecCreateCmdResponse execCreate = dockerClient.execCreateCmd(containerId)
                .withAttachStdout(true)
                .withAttachStderr(true)
                .withAttachStdin(false)
                .withCmd(command.toArray(String[]::new))
                .exec();

        ByteArrayOutputStream stdout = stdoutLines == null ? new ByteArrayOutputStream() : new TailBuffer(STREAMED_STDOUT_TAIL);
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        LineSplitter lines = stdoutLines == null ? null : new LineSplitter(stdoutLines);

        boolean completed;
        try {
            completed = dockerClient.execStartCmd(execCreate.getId())
                    .withDetach(false)
                    .exec(new ResultCallback.Adapter<Frame>() {
                        @Override
                        public void onNext(Frame frame) {
                            ByteArrayOutputStream sink =
                                    frame.getStreamType() == StreamType.STDERR ? stderr : stdout;
                            try {
                                sink.write(frame.getPayload());
                            } catch (Exception ignored) {
                                // A failed capture must not abort the run; the exit code still decides.
                            }
                            if (lines != null && sink == stdout) {
                                lines.accept(frame.getPayload());
                            }
                        }
                    })
                    .awaitCompletion(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("코딩 에이전트 실행이 인터럽트되었습니다.", e);
        }

        if (lines != null) {
            lines.flush();
        }
        String out = stdout.toString(StandardCharsets.UTF_8);
        String err = stderr.toString(StandardCharsets.UTF_8);

        if (!completed) {
            // The container is removed by the caller's finally block, which kills the process
            // group with it — that is what actually stops the run, not this return value.
            return new ContainerRunOutcome(-1, out, err, true);
        }

        Long exitCode = dockerClient.inspectExecCmd(execCreate.getId()).exec().getExitCodeLong();
        return new ContainerRunOutcome(exitCode == null ? -1 : exitCode.intValue(), out, err, false);
    }

    /**
     * Uploads the secret as {@code /run/qeploy/stdin} (mode 0600) using the archive API. The tar
     * carries the {@code qeploy/} directory prefix so Docker creates the subdirectory itself — no
     * extra exec is needed just to {@code mkdir}.
     */
    private void stageSecret(String containerId, String stdin) {
        stageFile(containerId, STDIN_REMOTE_DIR, STDIN_ENTRY, stdin, 0600);
    }

    /**
     * Writes {@code content} into the container at {@code remoteDir/entry} via the archive API. An
     * entry name with a directory prefix makes Docker create that directory, so no {@code mkdir}
     * exec is needed.
     */
    private void stageFile(String containerId, String remoteDir, String entry, String content, int mode) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(buffer)) {
            putFile(tar, entry, content, mode);
        } catch (IOException e) {
            throw new CodingAgentProvisionException("컨테이너 파일 스테이징 tar 생성에 실패했습니다.", e);
        }
        dockerClient.copyArchiveToContainerCmd(containerId)
                .withRemotePath(remoteDir)
                .withTarInputStream(new ByteArrayInputStream(buffer.toByteArray()))
                .exec();
    }

    private static final int STAGED_DIR_MODE = 0755;
    private static final int STAGED_FILE_MODE = 0644;

    /**
     * Uploads a whole {@link StagedTree} as one archive. Directories get their own entries, so they
     * land as 0755 whatever the daemon would otherwise imply. A failure is wrapped as a provision
     * failure: the CLI has not started, so the adapter's retry on a fresh container is safe.
     */
    private void stageTree(String containerId, StagedTree tree) {
        try {
            dockerClient.copyArchiveToContainerCmd(containerId)
                    .withRemotePath(tree.parentDir())
                    .withTarInputStream(new ByteArrayInputStream(tarOf(tree)))
                    .exec();
        } catch (CodingAgentProvisionException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new CodingAgentProvisionException(
                    "코딩 에이전트 컨테이너에 파일을 넣지 못했습니다: " + tree.parentDir(), e);
        }
    }

    static byte[] tarOf(StagedTree tree) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(buffer)) {
            // Paths past 100 bytes need the POSIX header; skill paths stay short, but a long one must not fail the run.
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            for (String dir : tree.directories()) {
                TarArchiveEntry entry = new TarArchiveEntry(dir);
                entry.setMode(STAGED_DIR_MODE);
                tar.putArchiveEntry(entry);
                tar.closeArchiveEntry();
            }
            for (Map.Entry<String, String> file : tree.files().entrySet()) {
                putFile(tar, file.getKey(), file.getValue(), STAGED_FILE_MODE);
            }
        } catch (IOException e) {
            throw new CodingAgentProvisionException("컨테이너 파일 스테이징 tar 생성에 실패했습니다.", e);
        }
        return buffer.toByteArray();
    }

    private static void putFile(TarArchiveOutputStream tar, String name, String content, int mode) throws IOException {
        byte[] payload = content.getBytes(StandardCharsets.UTF_8);
        TarArchiveEntry tarEntry = new TarArchiveEntry(name);
        tarEntry.setSize(payload.length);
        tarEntry.setMode(mode);
        tar.putArchiveEntry(tarEntry);
        tar.write(payload);
        tar.closeArchiveEntry();
    }

    private void removeQuietly(String containerId) {
        try {
            dockerClient.removeContainerCmd(containerId).withForce(true).withRemoveVolumes(true).exec();
        } catch (RuntimeException e) {
            // Cleanup failure must not mask the run's own outcome; a leaked container is visible
            // by its qeploy.codingAgent label.
            log.warn("코딩 에이전트 컨테이너 정리 실패: containerId={} reason={}", containerId, e.toString());
        }
    }

    /** One container run's raw outcome, before it is interpreted as a coding-agent result. */
    /** How much of a streamed stdout the outcome keeps — enough for a failure message, not a transcript. */
    static final int STREAMED_STDOUT_TAIL = 256 * 1024;

    /**
     * Cuts a byte stream into UTF-8 lines. A line is only decoded once its newline arrives, so a
     * multi-byte character split across two frames is never torn. A line longer than
     * {@link #MAX_LINE} is skipped whole rather than held: the stream-json event that carries a
     * large file's contents is a tool result, which the listener does not need.
     */
    static final class LineSplitter {

        static final int MAX_LINE = 1024 * 1024;

        private final Consumer<String> listener;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();
        private boolean skipping;

        LineSplitter(Consumer<String> listener) {
            this.listener = listener;
        }

        void accept(byte[] payload) {
            if (payload == null) {
                return;
            }
            int start = 0;
            for (int i = 0; i < payload.length; i++) {
                if (payload[i] == '\n') {
                    append(payload, start, i - start);
                    emit();
                    start = i + 1;
                }
            }
            append(payload, start, payload.length - start);
        }

        /** The last line when the stream ends without a newline. */
        void flush() {
            emit();
        }

        private void append(byte[] payload, int offset, int length) {
            if (skipping || length <= 0) {
                return;
            }
            if (line.size() + length > MAX_LINE) {
                skipping = true;
                line.reset();
                return;
            }
            line.write(payload, offset, length);
        }

        private void emit() {
            boolean skipped = skipping;
            skipping = false;
            if (skipped || line.size() == 0) {
                line.reset();
                return;
            }
            String text = line.toString(StandardCharsets.UTF_8);
            line.reset();
            try {
                listener.accept(text);
            } catch (RuntimeException e) {
                // Progress is a view of the run, not part of it: a listener bug must not kill the agent.
                log.debug("코딩 에이전트 출력 줄 처리 실패(실행은 계속): {}", e.toString());
            }
        }
    }

    /** Keeps the last {@code capacity} bytes written; earlier bytes are dropped. */
    static final class TailBuffer extends ByteArrayOutputStream {

        private final int capacity;

        TailBuffer(int capacity) {
            this.capacity = capacity;
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            if (len >= capacity) {
                reset();
                super.write(b, off + len - capacity, capacity);
                return;
            }
            int overflow = count + len - capacity;
            if (overflow > 0) {
                System.arraycopy(buf, overflow, buf, 0, count - overflow);
                count -= overflow;
            }
            super.write(b, off, len);
        }

        @Override
        public synchronized void write(int b) {
            write(new byte[] {(byte) b}, 0, 1);
        }
    }

    public record ContainerRunOutcome(int exitCode, String stdout, String stderr, boolean timedOut) {
    }
}
