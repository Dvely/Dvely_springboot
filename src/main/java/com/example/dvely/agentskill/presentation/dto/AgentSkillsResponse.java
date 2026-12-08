package com.example.dvely.agentskill.presentation.dto;

import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agentskill.application.AgentSkillSettings;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "코딩 에이전트 기본 스킬 설정. 스킬 본문은 싣지 않는다")
public record AgentSkillsResponse(
        @Schema(description = "기본 스킬을 붙이는지. 한 번도 바꾸지 않았으면 true", example = "true")
        boolean enabled,

        @Schema(description = "스킬이 붙는 실행 방식", example = "[\"CLAUDE_CODE\", \"CODEX\"]")
        List<AiProvider> appliesTo,

        @Schema(description = "켜면 붙는 스킬. 끈 상태에서도 같은 목록을 준다")
        List<Skill> skills
) {

    @Schema(description = "기본 스킬 하나")
    public record Skill(
            @Schema(description = "스킬 이름", example = "frontend-design")
            String name,

            @Schema(description = "화면에 보일 한 줄 설명")
            String summary,

            @Schema(description = "출처", example = "anthropics/skills")
            String source,

            @Schema(description = "출처 주소. Qeploy 가 쓴 스킬은 null", nullable = true)
            String sourceUrl,

            @Schema(description = "라이선스", example = "Apache-2.0")
            String license
    ) {
    }

    public static AgentSkillsResponse from(AgentSkillSettings settings) {
        return new AgentSkillsResponse(
                settings.enabled(),
                settings.appliesTo(),
                settings.skills().stream()
                        .map(e -> new Skill(e.name(), e.summary(), e.source(), e.sourceUrl(), e.license()))
                        .toList());
    }
}
