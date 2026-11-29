package com.example.dvely.agent.infrastructure.codingagent;

import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import com.example.dvely.agent.domain.value.AiProvider;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where each CLI finds the default skills (#725), and what it takes for the model to actually read
 * them. One place, because three things must agree: the staged paths, the flags, and the paths the
 * prompt names ({@link CodingAgentWorkspaceBridge}).
 *
 * <p>Both locations are on the agent container's own filesystem, never the bind-mounted workspace:
 * that is the user's repository, and the repository skill folders ({@code .claude/skills},
 * {@code .agents/skills}) are exactly what #596 stopped the CLIs from reading.</p>
 *
 * <h2>Claude Code — a plugin folder, plus a read grant</h2>
 *
 * <p>The skills are staged as a plugin ({@code .claude-plugin/plugin.json} + {@code skills/<name>/})
 * and loaded with {@code --plugin-dir}, which {@code --bare} still honours. Measured on 2.1.316:
 * {@code claude plugin validate} accepts the folder, and the run's init event lists
 * {@code qeploy-skills:frontend-design} and {@code qeploy-skills:qeploy-web-quality}.</p>
 *
 * <p>That alone does not reach the model. Under {@code --bare} the CLI offers only Bash, Edit and
 * Read — no Skill tool, and {@code --tools} cannot add it — and the request it sends carries no
 * skill listing (captured against a stand-in endpoint: neither {@code system} nor {@code messages}
 * mentions either skill). So the prompt names each {@code SKILL.md} and the run is granted
 * {@code Read(//opt/qeploy-skills/**)}: a Read outside the workspace is otherwise refused under
 * {@code --permission-prompts none}. Measured with the full production argv: that Read succeeds,
 * {@code node --check} stays allowed (a second {@code --allowedTools} adds to the first), Read of
 * {@code /etc/passwd} and Edit of a skill file are still refused. The rule needs the double slash —
 * {@code Read(/opt/...)} is read as relative to a settings file and was refused.</p>
 *
 * <p>Order matters: {@code --allowedTools} takes a list, so it must be followed by another flag;
 * {@code --plugin-dir} takes exactly one value (a prompt right after it still reaches the CLI as
 * the prompt — measured), so it closes the skill flags and the prompt follows.</p>
 *
 * <h2>Codex — the admin skills folder</h2>
 *
 * <p>Codex lists every skill under {@code /etc/codex/skills} in its prompt (name, description and
 * file), read on demand with its shell. Measured on codex-cli 0.153.2 with
 * {@code codex debug prompt-input}: the folder is skill root {@code r1} and both skills appear.
 * No flag is needed.</p>
 */
public final class CodingAgentSkillLayout {

    /** The plugin's name, which also prefixes the skills' slash names ({@code qeploy-skills:frontend-design}). */
    static final String CLAUDE_PLUGIN_NAME = "qeploy-skills";
    static final String CLAUDE_PLUGIN_PARENT = "/opt";
    public static final String CLAUDE_PLUGIN_DIR = CLAUDE_PLUGIN_PARENT + "/" + CLAUDE_PLUGIN_NAME;

    static final String CODEX_SKILLS_PARENT = "/etc";
    private static final String CODEX_SKILLS_RELATIVE = "codex/skills";
    public static final String CODEX_SKILLS_DIR = CODEX_SKILLS_PARENT + "/" + CODEX_SKILLS_RELATIVE;

    /** {@code author} only quiets {@code claude plugin validate}; nothing reads it. */
    static final String CLAUDE_PLUGIN_MANIFEST = """
            {
              "name": "%s",
              "version": "1.0.0",
              "description": "Default skills Qeploy gives a coding agent run: visual direction and a web quality floor.",
              "author": { "name": "Qeploy" }
            }
            """.formatted(CLAUDE_PLUGIN_NAME);

    private CodingAgentSkillLayout() {
    }

    /** Absolute path of a skill's {@code SKILL.md} inside that CLI's container. */
    public static String skillFile(AiProvider provider, String skillName) {
        return switch (provider) {
            case CLAUDE_CODE -> CLAUDE_PLUGIN_DIR + "/skills/" + skillName + "/" + CodingAgentSkills.Skill.ENTRY_FILE;
            case CODEX -> CODEX_SKILLS_DIR + "/" + skillName + "/" + CodingAgentSkills.Skill.ENTRY_FILE;
            case ANTHROPIC, OPENAI, GLM ->
                    throw new IllegalArgumentException("코딩 에이전트 제공자가 아닙니다: " + provider);
        };
    }

    static CodingAgentContainerRunner.StagedTree claudePlugin(CodingAgentSkills skills) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put(CLAUDE_PLUGIN_NAME + "/.claude-plugin/plugin.json", CLAUDE_PLUGIN_MANIFEST);
        putSkills(files, CLAUDE_PLUGIN_NAME + "/skills/", skills);
        return new CodingAgentContainerRunner.StagedTree(CLAUDE_PLUGIN_PARENT, files);
    }

    /** Flags that go after every other flag and right before the prompt. */
    static List<String> claudeArgs() {
        return List.of(
                "--allowedTools", "Read(/" + CLAUDE_PLUGIN_DIR + "/**)",
                "--plugin-dir", CLAUDE_PLUGIN_DIR);
    }

    static CodingAgentContainerRunner.StagedTree codexSkills(CodingAgentSkills skills) {
        Map<String, String> files = new LinkedHashMap<>();
        putSkills(files, CODEX_SKILLS_RELATIVE + "/", skills);
        return new CodingAgentContainerRunner.StagedTree(CODEX_SKILLS_PARENT, files);
    }

    private static void putSkills(Map<String, String> files, String prefix, CodingAgentSkills skills) {
        for (CodingAgentSkills.Skill skill : skills.skills()) {
            skill.files().forEach((path, content) -> files.put(prefix + skill.name() + "/" + path, content));
        }
    }
}
