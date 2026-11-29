package com.example.dvely.agent.infrastructure.codingagent;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.dvely.agent.application.port.out.CodingAgentCommand;
import com.example.dvely.agent.application.port.out.CodingAgentResult;
import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agentskill.application.DefaultSkillCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 기본 스킬(#725)을 진짜 CLI(이미지에 고정한 판)에 진짜 어댑터·러너로 붙여, 모델 자리에서 실제로 보이는지 본다.
 *
 * <p>키가 없어도 돈다. 모델 자리에 이 테스트가 띄운 가짜 API 를 붙이고 오가는 요청을 그대로 읽는다 — Claude Code 는
 * {@code --settings} 의 {@code ANTHROPIC_BASE_URL} 로, Codex 는 {@code -c model_provider=…} 로. 그래서 CLI 판을 올릴 때
 * 스킬이 여전히 모델에게 닿는지 키 없이 바로 안다. 진짜 모델이 스킬을 따르는지는 이 테스트가 말하지 않는다.</p>
 *
 * <p>가짜 서버는 이 컴퓨터에 있으므로 egress 격리는 끈다. 컨테이너가 {@code host.docker.internal} 로 이 컴퓨터에
 * 닿아야 하므로 Docker Desktop 에서 돌린다.</p>
 *
 * <pre>
 *   docker build -t qeploy/coding-agent:local docker/coding-agent
 *   ./gradlew test --no-daemon -Ddocker.it=true --tests "*CodingAgentSkillsIntegrationTest"
 * </pre>
 */
@EnabledIfSystemProperty(named = "docker.it", matches = "true")
class CodingAgentSkillsIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String FAKE_ANTHROPIC_KEY = "sk-ant-" + "fake000000000000000000000000000000";
    private static final String FAKE_OPENAI_KEY = "sk-proj-" + "fake0000000000000000000000000000000000";
    private static final CodingAgentSkills SKILLS = new DefaultSkillCatalog().skills();

    private Path workspace;
    private HttpServer server;
    private final List<JsonNode> requests = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void setUp() throws Exception {
        // /tmp is on Docker Desktop's default shared-path list; toRealPath() resolves the macOS
        // symlink to /private/tmp, which is the form the bind mount needs.
        workspace = Files.createTempDirectory(Path.of("/tmp"), "qeploy-skills-it-").toRealPath();
        Files.createDirectories(workspace.resolve("app"));
        Files.writeString(workspace.resolve("app/index.html"), "<h1>hi</h1>\n");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
    }

    @AfterEach
    void tearDown() throws IOException {
        if (server != null) {
            server.stop(0);
        }
        if (workspace != null) {
            try (var paths = Files.walk(workspace)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    // ── Claude Code ─────────────────────────────────────────────

    /**
     * {@code --bare} 에서는 모델에게 Skill 도구도 스킬 목록도 가지 않는다(2.1.316 실측). 그래서 프롬프트가 경로를 알리고,
     * 그 경로만 Read 로 열 수 있게 한다. 모델 자리에서 그 Read 를 시켜 보고, 받은 도구 결과를 읽는다.
     */
    @Test
    void claudeCodeCanReadEachSkillFileButNothingElseOutsideTheWorkspace() throws Exception {
        String frontend = CodingAgentSkillLayout.skillFile(AiProvider.CLAUDE_CODE, "frontend-design");
        String quality = CodingAgentSkillLayout.skillFile(AiProvider.CLAUDE_CODE, "qeploy-web-quality");
        List<Map<String, Object>> reads = List.of(
                Map.of("file_path", frontend),
                Map.of("file_path", quality),
                Map.of("file_path", "/etc/passwd"));
        server.createContext("/v1/messages", exchange -> anthropic(exchange, reads));

        String prompt = CodingAgentWorkspaceBridge.prompt(AiProvider.CLAUDE_CODE, "카페 소개 페이지를 만들어줘", SKILLS);
        CodingAgentResult result = claude().run(new CodingAgentCommand(
                prompt, workspace.toString(), FAKE_ANTHROPIC_KEY, Duration.ofMinutes(3), null, SKILLS));

        assertThat(result.success())
                .withFailMessage("Claude Code 실행 실패 exit=%d%nstdout:%n%s%nstderr:%n%s",
                        result.exitCode(), result.output(), result.errorOutput())
                .isTrue();
        JsonNode first = mainRequests().getFirst();
        // The prompt reaches the model whole: the skill note with its paths, then the request last.
        String userText = first.path("messages").get(0).toString();
        assertThat(userText).contains(frontend).contains(quality).contains("카페 소개 페이지를 만들어줘");
        List<String> tools = new ArrayList<>();
        first.path("tools").forEach(t -> tools.add(t.path("name").asText()));
        assertThat(tools).as("도구 목록").contains("Read");

        Map<String, JsonNode> results = toolResults();
        assertThat(results).hasSize(3);
        assertThat(results.get(frontend).path("is_error").asBoolean(false)).as(frontend).isFalse();
        assertThat(results.get(frontend).path("content").toString()).contains("name: frontend-design");
        assertThat(results.get(quality).path("is_error").asBoolean(false)).as(quality).isFalse();
        assertThat(results.get(quality).path("content").toString()).contains("name: qeploy-web-quality");
        // The grant is the plugin folder only.
        assertThat(results.get("/etc/passwd").path("is_error").asBoolean(false)).as("/etc/passwd").isTrue();
    }

    @Test
    void claudeCodeAcceptsTheStagedPluginFolder() {
        CodingAgentContainerRunner runner = new CodingAgentContainerRunner(offlineProperties());

        CodingAgentContainerRunner.ContainerRunOutcome validate = runner.run(workspace.toString(), null,
                List.of("claude", "plugin", "validate", CodingAgentSkillLayout.CLAUDE_PLUGIN_DIR),
                Duration.ofMinutes(2), null, List.of(CodingAgentSkillLayout.claudePlugin(SKILLS)));
        assertThat(validate.exitCode()).withFailMessage("%s%n%s", validate.stdout(), validate.stderr()).isZero();
        assertThat(validate.stdout()).contains("Validation passed");

        // Owned by root, readable by everyone, writable by no one else.
        CodingAgentContainerRunner.ContainerRunOutcome modes = runner.run(workspace.toString(), null,
                List.of("stat", "-c", "%n %a %U",
                        CodingAgentSkillLayout.CLAUDE_PLUGIN_DIR,
                        CodingAgentSkillLayout.CLAUDE_PLUGIN_DIR + "/skills/frontend-design",
                        CodingAgentSkillLayout.skillFile(AiProvider.CLAUDE_CODE, "frontend-design")),
                Duration.ofMinutes(1), null, List.of(CodingAgentSkillLayout.claudePlugin(SKILLS)));
        assertThat(modes.stdout().lines().toList()).containsExactly(
                CodingAgentSkillLayout.CLAUDE_PLUGIN_DIR + " 755 root",
                CodingAgentSkillLayout.CLAUDE_PLUGIN_DIR + "/skills/frontend-design 755 root",
                CodingAgentSkillLayout.skillFile(AiProvider.CLAUDE_CODE, "frontend-design") + " 644 root");
    }

    // ── Codex ───────────────────────────────────────────────────

    /** Codex 는 {@code /etc/codex/skills} 를 스스로 훑어 목록을 모델에게 보낸다. 실제 {@code codex exec} 요청에서 본다. */
    @Test
    void codexSendsTheSkillListingToTheModel() throws Exception {
        git("init", "-q");
        git("add", "-A");
        git("-c", "user.email=it@qeploy.test", "-c", "user.name=it", "commit", "-qm", "init");
        server.createContext("/v1/responses", this::responses);

        String prompt = CodingAgentWorkspaceBridge.prompt(AiProvider.CODEX, "카페 소개 페이지를 만들어줘", SKILLS);
        CodingAgentResult result = codex().run(new CodingAgentCommand(
                prompt, workspace.toString(), FAKE_OPENAI_KEY, Duration.ofMinutes(3), null, SKILLS));

        assertThat(result.success())
                .withFailMessage("Codex 실행 실패 exit=%d%nstdout:%n%s%nstderr:%n%s",
                        result.exitCode(), result.output(), result.errorOutput())
                .isTrue();
        assertThat(requests).isNotEmpty();
        // Qeploy's note names the skills but no path, so the folder and the files below can only come
        // from Codex's own skills listing.
        assertThat(prompt).doesNotContain(CodingAgentSkillLayout.CODEX_SKILLS_DIR);
        String sent = requests.getFirst().toString();
        assertThat(sent)
                .contains(CodingAgentSkillLayout.CODEX_SKILLS_DIR)
                .contains("- frontend-design: ")
                .contains("- qeploy-web-quality: ")
                .contains("/frontend-design/SKILL.md)")
                .contains("/qeploy-web-quality/SKILL.md)");
    }

    @Test
    void codexWithoutSkillsListsNoneOfOurs() throws Exception {
        git("init", "-q");
        git("add", "-A");
        git("-c", "user.email=it@qeploy.test", "-c", "user.name=it", "commit", "-qm", "init");
        server.createContext("/v1/responses", this::responses);

        CodingAgentResult result = codex().run(new CodingAgentCommand(
                CodingAgentWorkspaceBridge.prompt(AiProvider.CODEX, "x", CodingAgentSkills.NONE),
                workspace.toString(), FAKE_OPENAI_KEY, Duration.ofMinutes(3), null, CodingAgentSkills.NONE));

        assertThat(result.success()).isTrue();
        assertThat(requests.getFirst().toString())
                .doesNotContain("qeploy-web-quality")
                .doesNotContain(CodingAgentSkillLayout.CODEX_SKILLS_DIR);
    }

    // ── 가짜 모델 ───────────────────────────────────────────────

    private CodingAgentProperties offlineProperties() {
        CodingAgentProperties properties = new CodingAgentProperties(); // production argv defaults
        properties.getEgress().setEnabled(false);
        properties.setProvisionRetryDelay(Duration.ZERO);
        return properties;
    }

    private ClaudeCodeCliAdapter claude() {
        CodingAgentProperties properties = offlineProperties();
        List<String> argv = new ArrayList<>(properties.getClaude().getArgvPrefix());
        argv.addAll(List.of("--settings", "{\"env\":{\"ANTHROPIC_BASE_URL\":\"http://host.docker.internal:"
                + server.getAddress().getPort() + "\"}}"));
        properties.getClaude().setArgvPrefix(argv);
        return new ClaudeCodeCliAdapter(new CodingAgentContainerRunner(properties), properties);
    }

    private CodexCliAdapter codex() {
        CodingAgentProperties properties = offlineProperties();
        List<String> argv = new ArrayList<>(properties.getCodex().getArgvPrefix());
        argv.addAll(List.of(
                "-c", "model_provider=fake",
                "-c", "model_providers.fake={name=\"fake\",base_url=\"http://host.docker.internal:"
                        + server.getAddress().getPort() + "/v1\",wire_api=\"responses\"}"));
        properties.getCodex().setArgvPrefix(argv);
        return new CodexCliAdapter(new CodingAgentContainerRunner(properties), properties);
    }

    /** The turns that carry tools — side calls (titles, quota probes) carry none. */
    private List<JsonNode> mainRequests() {
        return requests.stream().filter(r -> r.path("tools").size() > 0).toList();
    }

    /** Every tool result the CLI sent back, keyed by the file the scripted Read asked for. */
    private Map<String, JsonNode> toolResults() {
        Map<String, String> pathByToolId = new LinkedHashMap<>();
        Map<String, JsonNode> results = new LinkedHashMap<>();
        List<JsonNode> main = mainRequests();
        JsonNode last = main.getLast();
        for (JsonNode message : last.path("messages")) {
            for (JsonNode block : message.path("content")) {
                if ("tool_use".equals(block.path("type").asText())) {
                    pathByToolId.put(block.path("id").asText(), block.path("input").path("file_path").asText());
                } else if ("tool_result".equals(block.path("type").asText())) {
                    results.put(pathByToolId.get(block.path("tool_use_id").asText()), block);
                }
            }
        }
        return results;
    }

    /**
     * A minimal Messages API: on the n-th turn that carries tools it asks for the n-th Read, then
     * ends with plain text. Streaming, because that is what the CLI asks for.
     */
    private void anthropic(HttpExchange exchange, List<Map<String, Object>> reads) throws IOException {
        JsonNode body = JSON.readTree(exchange.getRequestBody());
        requests.add(body);
        int done = 0;
        for (JsonNode message : body.path("messages")) {
            for (JsonNode block : message.path("content")) {
                if ("tool_result".equals(block.path("type").asText())) {
                    done++;
                }
            }
        }
        boolean main = body.path("tools").size() > 0;
        String id = "msg_" + requests.size();
        List<Map<String, Object>> events = new ArrayList<>();
        events.add(Map.of("type", "message_start", "message", Map.of(
                "id", id, "type", "message", "role", "assistant", "model", body.path("model").asText("claude"),
                "content", List.of(), "usage", Map.of("input_tokens", 10, "output_tokens", 1))));
        if (main && done < reads.size()) {
            events.add(Map.of("type", "content_block_start", "index", 0, "content_block", Map.of(
                    "type", "tool_use", "id", "toolu_" + done, "name", "Read", "input", Map.of())));
            events.add(Map.of("type", "content_block_delta", "index", 0, "delta", Map.of(
                    "type", "input_json_delta", "partial_json", JSON.writeValueAsString(reads.get(done)))));
            events.add(Map.of("type", "content_block_stop", "index", 0));
            events.add(messageDelta("tool_use"));
        } else {
            events.add(Map.of("type", "content_block_start", "index", 0, "content_block", Map.of("type", "text", "text", "")));
            events.add(Map.of("type", "content_block_delta", "index", 0, "delta", Map.of("type", "text_delta", "text", "done")));
            events.add(Map.of("type", "content_block_stop", "index", 0));
            events.add(messageDelta("end_turn"));
        }
        events.add(Map.of("type", "message_stop"));
        stream(exchange, events, e -> "event: " + e.get("type") + "\n");
    }

    private static Map<String, Object> messageDelta(String stopReason) {
        Map<String, Object> delta = new LinkedHashMap<>();
        delta.put("stop_reason", stopReason);
        delta.put("stop_sequence", null);
        return Map.of("type", "message_delta", "delta", delta, "usage", Map.of("output_tokens", 5));
    }

    /** A minimal Responses API that closes the turn with one message. */
    private void responses(HttpExchange exchange) throws IOException {
        requests.add(JSON.readTree(exchange.getRequestBody()));
        String id = "resp-" + requests.size();
        stream(exchange, List.of(
                Map.of("type", "response.created", "response", Map.of("id", id)),
                Map.of("type", "response.output_item.done", "item", Map.of(
                        "type", "message", "role", "assistant", "id", "msg_" + id,
                        "content", List.of(Map.of("type", "output_text", "text", "done")))),
                Map.of("type", "response.completed", "response", Map.of("id", id, "usage", Map.of(
                        "input_tokens", 100, "input_tokens_details", Map.of("cached_tokens", 0),
                        "output_tokens", 10, "output_tokens_details", Map.of("reasoning_tokens", 0),
                        "total_tokens", 110)))),
                e -> "event: " + e.get("type") + "\n");
    }

    private static void stream(HttpExchange exchange, List<Map<String, Object>> events,
                               Function<Map<String, Object>, String> header) throws IOException {
        exchange.getResponseHeaders().add("content-type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            for (Map<String, Object> event : events) {
                out.write((header.apply(event) + "data: " + JSON.writeValueAsString(event) + "\n\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        }
    }

    private void git(String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("git", "-C", workspace.toString()));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " 실패: " + out);
        }
    }
}
