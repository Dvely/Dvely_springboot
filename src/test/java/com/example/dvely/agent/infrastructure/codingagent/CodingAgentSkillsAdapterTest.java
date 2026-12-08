package com.example.dvely.agent.infrastructure.codingagent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.application.port.out.CodingAgentCommand;
import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import com.example.dvely.agent.infrastructure.codingagent.CodingAgentContainerRunner.ContainerRunOutcome;
import com.example.dvely.agent.infrastructure.codingagent.CodingAgentContainerRunner.StagedTree;
import com.example.dvely.agentskill.application.DefaultSkillCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 기본 스킬(#725)이 켜졌을 때만 각 CLI 의 자리에 파일이 들어가고 플래그가 붙는지, 그리고 프롬프트가 언제나 맨 끝의 온전한
 * 인자로 남는지 본다. 이 자리와 플래그로 모델이 실제로 스킬을 읽는지는 {@code CodingAgentSkillsIntegrationTest} 가 진짜
 * CLI 로 본다.
 */
class CodingAgentSkillsAdapterTest {

    /** 플래그처럼 보이는 글, 따옴표, 셸 문법, 줄바꿈 — 무엇이든 프롬프트 한 덩어리로 남아야 한다. */
    private static final String PROMPT = "카페 소개 페이지를 만들어줘 --plugin-dir /evil \"quoted\" $(rm -rf /)\n둘째 줄";

    private static final CodingAgentSkills SKILLS = new DefaultSkillCatalog().skills();

    private CodingAgentContainerRunner runner;
    private CodingAgentProperties properties;

    @BeforeEach
    void setUp() {
        runner = mock(CodingAgentContainerRunner.class);
        properties = new CodingAgentProperties();
        properties.setProvisionRetryDelay(Duration.ZERO);
        when(runner.run(any(), any(), anyList(), any(), any(), anyList()))
                .thenReturn(new ContainerRunOutcome(0, "", "", false));
    }

    private static CodingAgentCommand command(CodingAgentSkills skills) {
        return new CodingAgentCommand(PROMPT, "/host/checkout", "sk-test-key", Duration.ofMinutes(3), null, skills);
    }

    private record Captured(List<String> argv, List<StagedTree> staged) {
    }

    private Captured capture() {
        ArgumentCaptor<List<String>> argv = ArgumentCaptor.captor();
        ArgumentCaptor<List<StagedTree>> staged = ArgumentCaptor.captor();
        verify(runner).run(any(), any(), argv.capture(), any(), any(), staged.capture());
        return new Captured(argv.getValue(), staged.getValue());
    }

    // ── Claude Code ─────────────────────────────────────────────

    @Test
    void claudeGetsThePluginDirAndAReadGrantRightBeforeThePrompt() {
        new ClaudeCodeCliAdapter(runner, properties).run(command(SKILLS));

        List<String> argv = capture().argv();
        List<String> prefix = properties.getClaude().getArgvPrefix();
        assertThat(argv.subList(0, prefix.size())).isEqualTo(prefix);
        // --allowedTools takes a list, so another flag must follow it; --plugin-dir takes one value,
        // so the prompt after it is the prompt (measured on 2.1.316 — see CodingAgentSkillLayout).
        assertThat(argv.subList(prefix.size(), argv.size())).containsExactly(
                "--max-budget-usd", "3",
                "--allowedTools", "Read(//opt/qeploy-skills/**)",
                "--plugin-dir", "/opt/qeploy-skills",
                PROMPT);
        assertThat(argv.getLast()).isSameAs(PROMPT);
    }

    @Test
    void claudeStagesAPluginFolderUnderOpt() throws Exception {
        new ClaudeCodeCliAdapter(runner, properties).run(command(SKILLS));

        List<StagedTree> staged = capture().staged();
        assertThat(staged).hasSize(1);
        StagedTree tree = staged.getFirst();
        assertThat(tree.parentDir()).isEqualTo("/opt");
        assertThat(tree.files().keySet()).containsExactly(
                "qeploy-skills/.claude-plugin/plugin.json",
                "qeploy-skills/skills/frontend-design/LICENSE.txt",
                "qeploy-skills/skills/frontend-design/SKILL.md",
                "qeploy-skills/skills/qeploy-web-quality/SKILL.md");
        assertThat(tree.files().get("qeploy-skills/skills/frontend-design/SKILL.md"))
                .isEqualTo(skillFile("frontend-design", "SKILL.md"));
        assertThat(tree.files().get("qeploy-skills/skills/frontend-design/LICENSE.txt"))
                .isEqualTo(skillFile("frontend-design", "LICENSE.txt"));
        assertThat(tree.files().get("qeploy-skills/skills/qeploy-web-quality/SKILL.md"))
                .isEqualTo(skillFile("qeploy-web-quality", "SKILL.md"));

        JsonNode manifest = new ObjectMapper().readTree(tree.files().get("qeploy-skills/.claude-plugin/plugin.json"));
        // The plugin name prefixes the skills' slash names: qeploy-skills:frontend-design.
        assertThat(manifest.path("name").asText()).isEqualTo("qeploy-skills");
        assertThat(manifest.path("version").asText()).isNotBlank();
    }

    @Test
    void claudeWithoutSkillsRunsExactlyAsBefore() {
        new ClaudeCodeCliAdapter(runner, properties).run(command(CodingAgentSkills.NONE));

        Captured captured = capture();
        assertThat(captured.staged()).isEmpty();
        assertThat(captured.argv()).doesNotContain("--plugin-dir", "Read(//opt/qeploy-skills/**)");
        // The only --allowedTools is the prefix's own node --check rule.
        assertThat(captured.argv().stream().filter("--allowedTools"::equals)).hasSize(1);
        assertThat(captured.argv().getLast()).isSameAs(PROMPT);
    }

    /** 끄면 Read 허용도, 경로 안내도 없다 — 브리지가 만든 프롬프트 그대로 어댑터까지 따라가 본다. */
    @Test
    void switchedOffThereIsNeitherAReadGrantNorAPathNote() {
        String prompt = CodingAgentWorkspaceBridge.prompt(
                com.example.dvely.agent.domain.value.AiProvider.CLAUDE_CODE, "카페 페이지를 만들어줘", CodingAgentSkills.NONE);

        new ClaudeCodeCliAdapter(runner, properties).run(new CodingAgentCommand(
                prompt, "/host/checkout", "sk-test-key", Duration.ofMinutes(3), null, CodingAgentSkills.NONE));

        Captured captured = capture();
        assertThat(captured.argv()).noneMatch(arg -> arg.startsWith("Read("));
        assertThat(captured.argv()).doesNotContain("--plugin-dir");
        assertThat(captured.staged()).isEmpty();
        assertThat(captured.argv().getLast()).isEqualTo(prompt)
                .doesNotContain("/opt/qeploy-skills")
                .doesNotContain("SKILL.md")
                .doesNotContain("default skills");
    }

    /** 켜면 둘 다 있다 — 위 테스트가 헛돌지 않는다는 짝이다. */
    @Test
    void switchedOnTheGrantAndThePathsComeTogether() {
        String prompt = CodingAgentWorkspaceBridge.prompt(
                com.example.dvely.agent.domain.value.AiProvider.CLAUDE_CODE, "카페 페이지를 만들어줘", SKILLS);

        new ClaudeCodeCliAdapter(runner, properties).run(new CodingAgentCommand(
                prompt, "/host/checkout", "sk-test-key", Duration.ofMinutes(3), null, SKILLS));

        Captured captured = capture();
        assertThat(captured.argv()).contains("Read(//opt/qeploy-skills/**)", "--plugin-dir");
        assertThat(captured.argv().getLast())
                .contains("/opt/qeploy-skills/skills/frontend-design/SKILL.md")
                .contains("/opt/qeploy-skills/skills/qeploy-web-quality/SKILL.md");
    }

    // ── Codex ───────────────────────────────────────────────────

    @Test
    void codexFindsTheSkillsByItselfSoItsArgvDoesNotChange() {
        new CodexCliAdapter(runner, properties).run(command(SKILLS));
        List<String> withSkills = capture().argv();

        CodingAgentContainerRunner other = mock(CodingAgentContainerRunner.class);
        when(other.run(any(), any(), anyList(), any(), any(), anyList()))
                .thenReturn(new ContainerRunOutcome(0, "", "", false));
        new CodexCliAdapter(other, properties).run(command(CodingAgentSkills.NONE));
        ArgumentCaptor<List<String>> without = ArgumentCaptor.captor();
        verify(other).run(any(), any(), without.capture(), any(), any(), anyList());

        assertThat(withSkills).isEqualTo(without.getValue());
        assertThat(withSkills.getLast()).isSameAs(PROMPT);
    }

    @Test
    void codexStagesTheSkillsUnderEtcCodexSkills() {
        new CodexCliAdapter(runner, properties).run(command(SKILLS));

        List<StagedTree> staged = capture().staged();
        assertThat(staged).hasSize(1);
        StagedTree tree = staged.getFirst();
        // /etc/codex does not exist in the image; the archive creates it under /etc, which does.
        assertThat(tree.parentDir()).isEqualTo("/etc");
        assertThat(tree.files().keySet()).containsExactly(
                "codex/skills/frontend-design/LICENSE.txt",
                "codex/skills/frontend-design/SKILL.md",
                "codex/skills/qeploy-web-quality/SKILL.md");
        assertThat(tree.files().get("codex/skills/qeploy-web-quality/SKILL.md"))
                .isEqualTo(skillFile("qeploy-web-quality", "SKILL.md"));
    }

    @Test
    void codexWithoutSkillsStagesNothing() {
        new CodexCliAdapter(runner, properties).run(command(CodingAgentSkills.NONE));

        assertThat(capture().staged()).isEmpty();
    }

    // ── 공통 ────────────────────────────────────────────────────

    @Test
    void theStagedDirectoriesIncludeEveryParentSoTheyLandWithTheirOwnMode() {
        StagedTree tree = CodingAgentSkillLayout.codexSkills(SKILLS);

        assertThat(tree.directories()).containsExactly(
                "codex/",
                "codex/skills/",
                "codex/skills/frontend-design/",
                "codex/skills/qeploy-web-quality/");
    }

    @Test
    void thePathsThePromptNamesAreThePathsThatGetStaged() {
        StagedTree claude = CodingAgentSkillLayout.claudePlugin(SKILLS);
        StagedTree codex = CodingAgentSkillLayout.codexSkills(SKILLS);
        for (String name : SKILLS.names()) {
            assertThat(claude.parentDir() + "/" + "qeploy-skills/skills/" + name + "/SKILL.md")
                    .isEqualTo(CodingAgentSkillLayout.skillFile(com.example.dvely.agent.domain.value.AiProvider.CLAUDE_CODE, name));
            assertThat(claude.files()).containsKey("qeploy-skills/skills/" + name + "/SKILL.md");
            assertThat(codex.parentDir() + "/" + "codex/skills/" + name + "/SKILL.md")
                    .isEqualTo(CodingAgentSkillLayout.skillFile(com.example.dvely.agent.domain.value.AiProvider.CODEX, name));
            assertThat(codex.files()).containsKey("codex/skills/" + name + "/SKILL.md");
        }
    }

    private static String skillFile(String skill, String file) {
        return SKILLS.skills().stream()
                .filter(s -> s.name().equals(skill))
                .findFirst()
                .orElseThrow()
                .files()
                .get(file);
    }
}
