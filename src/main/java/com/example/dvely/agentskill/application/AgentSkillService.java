package com.example.dvely.agentskill.application;

import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agentskill.domain.repository.CodingAgentPreferenceRepository;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 코딩 에이전트 기본 스킬(#725)의 사용자 스위치. 기본은 켜짐이고, 끈 사용자만 행이 남는다.
 */
@Service
@RequiredArgsConstructor
public class AgentSkillService {

    /** 스킬이 붙는 실행 방식 — 공식 CLI 두 개뿐이다. */
    static final List<AiProvider> APPLIES_TO = Arrays.stream(AiProvider.values())
            .filter(AiProvider::isCodingAgent)
            .toList();

    private final CodingAgentPreferenceRepository repository;
    private final DefaultSkillCatalog catalog;

    @Transactional(readOnly = true)
    public AgentSkillSettings settings(Long userId) {
        return new AgentSkillSettings(enabled(userId), APPLIES_TO, catalog.entries());
    }

    @Transactional
    public AgentSkillSettings update(Long userId, boolean enabled) {
        repository.saveDefaultSkillsEnabled(userId, enabled);
        return new AgentSkillSettings(enabled, APPLIES_TO, catalog.entries());
    }

    /**
     * 이번 코딩 에이전트 실행에 붙일 스킬. 끈 사용자는 {@link CodingAgentSkills#NONE} — 아무것도 넣지 않고 플래그도
     * 더하지 않는다. 트랜잭션을 두지 않는다: 조회 한 건이고, 호출하는 쪽은 그 뒤 몇 분 동안 CLI 를 기다린다.
     */
    public CodingAgentSkills skillsFor(Long userId) {
        return enabled(userId) ? catalog.skills() : CodingAgentSkills.NONE;
    }

    private boolean enabled(Long userId) {
        return repository.findDefaultSkillsEnabled(userId).orElse(true);
    }
}
