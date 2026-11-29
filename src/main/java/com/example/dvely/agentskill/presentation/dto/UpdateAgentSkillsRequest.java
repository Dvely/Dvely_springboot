package com.example.dvely.agentskill.presentation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "기본 스킬 켜기/끄기")
public record UpdateAgentSkillsRequest(
        @Schema(description = "기본 스킬을 붙이는지", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "enabled 는 필수입니다.")
        Boolean enabled
) {
}
