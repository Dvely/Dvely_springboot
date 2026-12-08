package com.example.dvely.agentskill.presentation;

import com.example.dvely.agentskill.application.AgentSkillService;
import com.example.dvely.agentskill.presentation.dto.AgentSkillsResponse;
import com.example.dvely.agentskill.presentation.dto.UpdateAgentSkillsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 코딩 에이전트 기본 스킬 스위치(#725). 응답은 다른 API 와 같이 공통 envelope({@code data}) 안에 담긴다
 * ({@code GET /agent/ai-providers} 와 같은 방식).
 */
@Tag(name = "Agent")
@RestController
@RequestMapping("/api/v1/agent/skills")
@RequiredArgsConstructor
public class AgentSkillController {

    private final AgentSkillService agentSkillService;

    @Operation(
            summary = "코딩 에이전트 기본 스킬 설정 조회",
            description = "Claude Code·Codex 로 코드를 만들 때 기본으로 붙이는 스킬과, 지금 켜져 있는지를 돌려줍니다. "
                          + "한 번도 바꾸지 않았으면 켜져 있습니다."
    )
    @GetMapping
    public AgentSkillsResponse get(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        return AgentSkillsResponse.from(agentSkillService.settings(userId));
    }

    @Operation(
            summary = "코딩 에이전트 기본 스킬 켜기/끄기",
            description = "다음 코딩 에이전트 실행부터 적용됩니다. 이미 도는 작업에는 영향이 없습니다. "
                          + "enabled 가 없으면 400 입니다."
    )
    @PutMapping
    public AgentSkillsResponse update(@Parameter(hidden = true) @AuthenticationPrincipal Long userId,
                                      @Valid @RequestBody UpdateAgentSkillsRequest request) {
        return AgentSkillsResponse.from(agentSkillService.update(userId, request.enabled()));
    }
}
