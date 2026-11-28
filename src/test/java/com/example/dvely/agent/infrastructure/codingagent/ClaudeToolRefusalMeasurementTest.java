package com.example.dvely.agent.infrastructure.codingagent;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.dvely.agent.domain.value.AiProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 측정: 운영 그대로의 Claude Code 실행에서 거절된 도구 호출이 몇 번인가, 맺음말이 무엇을 말하는가.
 *
 * <p>#600 PR-3 측정에서 빈 프로젝트에 할 일 앱을 만들게 하자 에이전트가 셸로 파일을 쓰려다(heredoc) 거절되고
 * {@code node --check} 도 거절된 뒤, 주인에게 "확인용 실행을 허용받을 수 없었다" 고 썼다(7차례, $0.1317). 지시에 이 방의
 * 도구를 적고 {@code node --check} 만 허용한 뒤 같은 요청을 돌려 비교한다.</p>
 *
 * <p>테스트가 아니라 측정이다 — 실제 모델을 부르고 사용자 키로 돈이 든다(실행 하나에 약 0.13달러). 두 겹으로 막는다:
 * {@code -Ddocker.it=true} 와 {@code QEPLOY_MEASURE_TOOLS=true}. {@code QEPLOY_MEASURE_RUNS}(기본 1)번 돌리고 결과는
 * {@code build/measure/claude-tools.json}. 거절 수는 {@code result} 줄의 {@code permission_denials} 로 센다.</p>
 */
@EnabledIfSystemProperty(named = "docker.it", matches = "true")
@EnabledIfEnvironmentVariable(named = "QEPLOY_MEASURE_TOOLS", matches = "true")
class ClaudeToolRefusalMeasurementTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CREATE = "Create a new single-page to-do app in plain HTML, CSS and JavaScript "
            + "(index.html, styles.css, app.js). It needs a title '할 일', a text input with an '추가' button that adds "
            + "an item to the list, a checkbox on each item to mark it done, and a delete button on each item. "
            + "Keep the items in localStorage.\n\nReply language: the person who asked wrote in Korean. "
            + "Write your closing summary for them in Korean, even though this instruction may be in another language.";

    @Test
    void 할_일_앱을_만들_때_거절된_도구_호출과_맺음말() throws Exception {
        String key = MeasurementKey.anthropic();
        int runs = Integer.parseInt(System.getenv().getOrDefault("QEPLOY_MEASURE_RUNS", "1"));
        CodingAgentProperties properties = new CodingAgentProperties(); // production defaults
        CodingAgentContainerRunner runner = new CodingAgentContainerRunner(properties);

        List<Map<String, Object>> report = new ArrayList<>();
        for (int i = 0; i < runs; i++) {
            Path workspace = Files.createTempDirectory(Path.of("/tmp"), "qeploy-tools-measure-").toRealPath();
            Files.createDirectories(workspace.resolve("app"));
            List<String> activities = new ArrayList<>();
            AtomicReference<String> result = new AtomicReference<>();
            ClaudeStreamReader reader = new ClaudeStreamReader(activity -> activities.add(activity.toString()), key);

            // 어댑터가 짜는 argv 와 같다: 접두 + 예산 + 지시
            List<String> argv = new ArrayList<>(properties.getClaude().getArgvPrefix());
            argv.addAll(List.of("--max-budget-usd", properties.getClaude().getMaxBudgetUsd()));
            argv.add(CodingAgentWorkspaceBridge.prompt(AiProvider.CLAUDE_CODE, CREATE));
            var outcome = runner.run(workspace.toString(),
                    new CodingAgentContainerRunner.Credential.EnvVar("ANTHROPIC_API_KEY", key),
                    List.copyOf(argv), Duration.ofMinutes(10), line -> {
                        reader.accept(line);
                        if (line.startsWith("{") && !line.startsWith("{\"type\":\"user\"")) {
                            JsonNode event = tree(line);
                            if (event.path("type").asText("").equals("result")) {
                                result.set(line);
                            }
                        }
                    });
            assertThat(outcome.exitCode()).as("exit, stderr=" + outcome.stderr()).isZero();
            JsonNode closing = tree(result.get());

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("run", i + 1);
            row.put("numTurns", closing.path("num_turns"));
            row.put("totalCostUsd", closing.path("total_cost_usd"));
            row.put("durationMs", closing.path("duration_ms"));
            row.put("usage", closing.path("usage"));
            row.put("permissionDenials", closing.path("permission_denials"));
            row.put("activities", activities);
            row.put("answer", reader.answer(""));
            row.put("files", List.of(Files.exists(workspace.resolve("app/index.html")),
                    Files.exists(workspace.resolve("app/styles.css")), Files.exists(workspace.resolve("app/app.js"))));
            report.add(row);
            System.out.println("[measure] " + JSON.writeValueAsString(row));
        }
        Path out = Path.of("build/measure/claude-tools.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));
    }

    private static JsonNode tree(String line) {
        try {
            return line == null ? JSON.createObjectNode() : JSON.readTree(line);
        } catch (Exception e) {
            return JSON.createObjectNode();
        }
    }
}
