package com.example.dvely.agentskill.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpringDataCodingAgentPreferenceRepository extends JpaRepository<CodingAgentPreferenceEntity, Long> {

    /**
     * 한 문장 upsert. 처음 바꾸는 두 요청이 겹쳐도 기본키 충돌로 실패하지 않는다 — 찾아 보고 없으면 넣는 두 단계는
     * 그 사이에 다른 요청이 같은 행을 넣으면 500 이 된다.
     */
    @Modifying
    @Query(value = """
            insert into coding_agent_preferences (user_id, default_skills_enabled)
            values (:userId, :enabled)
            on duplicate key update default_skills_enabled = :enabled
            """, nativeQuery = true)
    int upsert(@Param("userId") Long userId, @Param("enabled") boolean enabled);
}
