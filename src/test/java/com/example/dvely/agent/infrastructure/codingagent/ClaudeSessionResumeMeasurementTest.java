package com.example.dvely.agent.infrastructure.codingagent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.example.dvely.auth.infrastructure.config.EncryptProperties;
import com.example.dvely.auth.infrastructure.persistence.converter.AesEncryptor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 측정: 같은 대화의 후속 요청을 Claude Code 세션 이어 가기({@code --resume})로 돌리면 입력이 줄어드는가(#600 PR-3).
 *
 * <p>테스트가 아니라 측정이다 — 실제 모델을 부르고 사용자 키로 돈이 든다(한 번에 네 실행, 2026-11-28 실측 약 0.29달러). 그래서 두 겹으로
 * 막는다: {@code -Ddocker.it=true} 와 {@code QEPLOY_MEASURE_RESUME=true}. 판단은 숫자를 보고 사람이 한다. 결과는 표로
 * 찍고 {@code build/measure/claude-resume.json} 에 남긴다.</p>
 *
 * <p>순서: ⓐ 빈 프로젝트에 할 일 앱을 만든다(세션을 남김). ⓐ 직후의 작업 공간·세션을 셋으로 복사해 같은 후속 요청을
 * ① 지금처럼 새로({@code --no-session-persistence}) ② 바로 이어서({@code --resume}) ③ 프롬프트 캐시가 식은 뒤(ⓐ 끝에서
 * 6분) 이어서 돌린다. 지시는 운영과 같은 틀({@link CodingAgentWorkspaceBridge#prompt})이고 argv 도 운영 기본값에서 세션
 * 관련만 바꾼다. 세션 파일은 {@code CLAUDE_CONFIG_DIR} 로 작업 공간 안({@code /workspace/.claude-state}, 프로젝트 밖)에
 * 둔다.</p>
 *
 * <p>키: {@code QEPLOY_IT_ANTHROPIC_API_KEY} 가 있으면 그것을, 없으면 로컬 DB 에 등록된 사용자 키를
 * ({@code QEPLOY_MEASURE_KEY_USER_ID}, 앱과 같은 {@code DB_URL}·{@code DB_USERNAME}·{@code DB_PASSWORD}·{@code ENCRYPT_SECRET})
 * 앱과 같은 복호화로 메모리에서만 꺼낸다. 키는 어디에도 찍지 않는다.</p>
 */
@EnabledIfSystemProperty(named = "docker.it", matches = "true")
@EnabledIfEnvironmentVariable(named = "QEPLOY_MEASURE_RESUME", matches = "true")
class ClaudeSessionResumeMeasurementTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String STATE_DIR = "/workspace/.claude-state";
    private static final Duration COLD_AFTER = Duration.ofMinutes(6);
    private static final String REPLY_KOREAN = "\n\nReply language: the person who asked wrote in Korean. "
            + "Write your closing summary for them in Korean, even though this instruction may be in another language.";

    private static final String CREATE = "Create a new single-page to-do app in plain HTML, CSS and JavaScript "
            + "(index.html, styles.css, app.js). It needs a title '할 일', a text input with an '추가' button that adds "
            + "an item to the list, a checkbox on each item to mark it done, and a delete button on each item. "
            + "Keep the items in localStorage." + REPLY_KOREAN;
    private static final String FOLLOW_UP = "Make the '추가' button larger (about 48px tall) and navy (#1e3a8a) with "
            + "white text, and show completed items with a strikethrough and grey text." + REPLY_KOREAN;

    @Test
    void 후속_요청을_새로_돌릴_때와_세션을_이어_돌릴_때의_사용량() throws Exception {
        String key = anthropicKey();
        CodingAgentProperties properties = new CodingAgentProperties(); // production defaults
        CodingAgentContainerRunner runner = new CodingAgentContainerRunner(properties);
        Path root = Files.createTempDirectory(Path.of("/tmp"), "qeploy-resume-measure-").toRealPath();

        Path create = root.resolve("create");
        Files.createDirectories(create.resolve("app"));
        Run a = run(runner, properties, key, create, CREATE, Mode.KEEP_SESSION, null);
        Instant createdAt = Instant.now();
        assertThat(a.sessionId).as("세션 id").isNotBlank();
        try (var state = Files.walk(create.resolve(".claude-state"))) {
            assertThat(state.filter(path -> path.toString().endsWith(".jsonl")).count()).as("세션 파일이 남아야 한다").isPositive();
        }

        Path fresh = copy(create, root.resolve("fresh"));
        Path warm = copy(create, root.resolve("resume-warm"));
        Path cold = copy(create, root.resolve("resume-cold"));

        Run f1 = run(runner, properties, key, fresh, FOLLOW_UP, Mode.FRESH, null);
        Run f2 = run(runner, properties, key, warm, FOLLOW_UP, Mode.RESUME, a.sessionId);
        Duration wait = Duration.between(Instant.now(), createdAt.plus(COLD_AFTER));
        if (!wait.isNegative()) {
            Thread.sleep(wait.toMillis());
        }
        Run f3 = run(runner, properties, key, cold, FOLLOW_UP, Mode.RESUME, a.sessionId);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("create", a.summary());
        report.put("followUpFresh", f1.summary());
        report.put("followUpResumeWarm", f2.summary());
        report.put("followUpResumeCold", f3.summary());
        report.put("coldAfterMinutes", COLD_AFTER.toMinutes());
        Path out = Path.of("build/measure/claude-resume.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));
        System.out.println("[measure] " + out.toAbsolutePath());
        for (var entry : report.entrySet()) {
            System.out.println("[measure] " + entry.getKey() + " " + JSON.writeValueAsString(entry.getValue()));
        }

        for (Path dir : List.of(fresh, warm, cold)) {
            assertThat(dir.resolve("app/styles.css")).as(dir.getFileName() + " 에 후속 요청이 반영돼야 한다")
                    .content().containsIgnoringCase("1e3a8a");
        }
    }

    private enum Mode { KEEP_SESSION, FRESH, RESUME }

    private static Run run(CodingAgentContainerRunner runner, CodingAgentProperties properties, String key,
                           Path workspace, String instruction, Mode mode, String sessionId) {
        List<String> argv = new ArrayList<>();
        if (mode != Mode.FRESH) {
            argv.addAll(List.of("env", "CLAUDE_CONFIG_DIR=" + STATE_DIR));
        }
        for (String arg : properties.getClaude().getArgvPrefix()) {
            if (mode != Mode.FRESH && arg.equals("--no-session-persistence")) {
                continue;
            }
            argv.add(arg);
        }
        if (mode == Mode.RESUME) {
            argv.addAll(List.of("--resume", sessionId));
        }
        String budget = properties.getClaude().getMaxBudgetUsd();
        if (budget != null && !budget.isBlank()) {
            argv.addAll(List.of("--max-budget-usd", budget.strip()));
        }
        argv.add(CodingAgentWorkspaceBridge.prompt(instruction));

        List<String> activities = new ArrayList<>();
        ClaudeStreamReader reader = new ClaudeStreamReader(activity -> activities.add(activity.toString()), key);
        AtomicReference<String> init = new AtomicReference<>();
        AtomicReference<String> result = new AtomicReference<>();
        Instant started = Instant.now();
        CodingAgentContainerRunner.ContainerRunOutcome outcome = runner.run(workspace.toString(),
                new CodingAgentContainerRunner.Credential.EnvVar("ANTHROPIC_API_KEY", key),
                List.copyOf(argv), Duration.ofMinutes(10), line -> {
                    reader.accept(line);
                    // 줄 안의 필드 순서는 정해져 있지 않다(result 줄은 type 이 끝에 온다) — JSON 으로 읽어 고른다
                    if (!line.startsWith("{") || line.startsWith("{\"type\":\"user\"")) {
                        return;
                    }
                    JsonNode event = Run.tree(line);
                    String type = event.path("type").asText("");
                    if (type.equals("system") && event.path("subtype").asText("").equals("init")) {
                        init.compareAndSet(null, line);
                    } else if (type.equals("result")) {
                        result.set(line);
                    }
                });
        Duration took = Duration.between(started, Instant.now());
        assertThat(outcome.exitCode()).as(mode + " exit, stderr=" + outcome.stderr()).isZero();
        assertThat(result.get()).as(mode + " result 줄").isNotNull();
        return new Run(mode, result.get(), init.get(), activities, took, reader.answer(""));
    }

    private record Run(Mode mode, String resultLine, String initLine, List<String> activities, Duration took,
                       String answer, String sessionId) {

        Run(Mode mode, String resultLine, String initLine, List<String> activities, Duration took, String answer) {
            this(mode, resultLine, initLine, activities, took, answer, tree(resultLine).path("session_id").asText(""));
        }

        Map<String, Object> summary() {
            JsonNode result = tree(resultLine);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("mode", mode.name());
            out.put("usage", result.path("usage"));
            out.put("modelUsage", result.path("modelUsage"));
            // 이어 간 실행이면 세션 누계(앞 실행 포함)다. 실행 하나의 값은 usage 로, 비용은 차이로 본다
            out.put("totalCostUsd", result.path("total_cost_usd"));
            out.put("numTurns", result.path("num_turns"));
            out.put("durationMs", result.path("duration_ms"));
            out.put("wallSeconds", took.toSeconds());
            out.put("activities", activities);
            out.put("answer", answer);
            out.put("model", tree(initLine).path("model"));
            return out;
        }

        private static JsonNode tree(String line) {
            try {
                return line == null ? JSON.createObjectNode() : JSON.readTree(line);
            } catch (IOException e) {
                return JSON.createObjectNode();
            }
        }
    }

    private static Path copy(Path from, Path to) throws IOException {
        try (var paths = Files.walk(from)) {
            for (Path source : paths.toList()) {
                Path target = to.resolve(from.relativize(source).toString());
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
        return to;
    }

    private static String anthropicKey() throws Exception {
        String direct = System.getenv("QEPLOY_IT_ANTHROPIC_API_KEY");
        if (direct != null && !direct.isBlank()) {
            return direct;
        }
        String userId = System.getenv("QEPLOY_MEASURE_KEY_USER_ID");
        assumeTrue(userId != null && userId.matches("\\d+"), "키가 없어 측정을 건너뜁니다.");
        try (Connection connection = DriverManager.getConnection(
                System.getenv("DB_URL"), System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
             PreparedStatement select = connection.prepareStatement(
                     "select encrypted_api_key from ai_provider_credentials where user_id = ? and provider = 'ANTHROPIC'")) {
            select.setLong(1, Long.parseLong(userId));
            try (ResultSet rows = select.executeQuery()) {
                assumeTrue(rows.next(), "그 사용자에게 Anthropic 키가 없습니다.");
                String encrypted = rows.getString(1);
                return new AesEncryptor(new EncryptProperties(System.getenv("ENCRYPT_SECRET")))
                        .convertToEntityAttribute(encrypted);
            }
        }
    }
}
