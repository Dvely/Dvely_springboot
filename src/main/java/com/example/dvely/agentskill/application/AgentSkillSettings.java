package com.example.dvely.agentskill.application;

import com.example.dvely.agent.domain.value.AiProvider;
import java.util.List;

/**
 * 한 사용자의 기본 스킬 설정과, 켜면 붙는 스킬 목록.
 *
 * @param appliesTo 스킬이 붙는 실행 방식. API 루프(ANTHROPIC·OPENAI·GLM)에는 붙지 않는다
 */
public record AgentSkillSettings(boolean enabled, List<AiProvider> appliesTo, List<DefaultSkillCatalog.Entry> skills) {
}
