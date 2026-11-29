package com.example.dvely.agentskill.domain.repository;

import java.util.Optional;

/**
 * 사용자별 코딩 에이전트 설정(#725). 지금은 기본 스킬 스위치 하나다.
 */
public interface CodingAgentPreferenceRepository {

    /** @return 저장된 값. 한 번도 바꾸지 않은 사용자는 빈 값(호출하는 쪽이 기본 ON 으로 읽는다) */
    Optional<Boolean> findDefaultSkillsEnabled(Long userId);

    /** 행이 없으면 만들고, 있으면 값만 바꾼다. */
    void saveDefaultSkillsEnabled(Long userId, boolean enabled);
}
