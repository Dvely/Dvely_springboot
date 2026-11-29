package com.example.dvely.agentskill.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * {@code coding_agent_preferences}(V79) 한 줄. 쓰기는 {@link SpringDataCodingAgentPreferenceRepository#upsert} 가
 * 한 문장으로 하므로 이 엔티티는 읽기에만 쓴다. 시각 두 칸은 DB 기본값이 채운다.
 */
@Entity
@Table(name = "coding_agent_preferences")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CodingAgentPreferenceEntity {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "default_skills_enabled", nullable = false)
    private boolean defaultSkillsEnabled;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;
}
