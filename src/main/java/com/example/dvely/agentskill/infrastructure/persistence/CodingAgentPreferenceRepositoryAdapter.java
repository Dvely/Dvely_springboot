package com.example.dvely.agentskill.infrastructure.persistence;

import com.example.dvely.agentskill.domain.repository.CodingAgentPreferenceRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CodingAgentPreferenceRepositoryAdapter implements CodingAgentPreferenceRepository {

    private final SpringDataCodingAgentPreferenceRepository springDataRepository;

    @Override
    public Optional<Boolean> findDefaultSkillsEnabled(Long userId) {
        return springDataRepository.findById(userId).map(CodingAgentPreferenceEntity::isDefaultSkillsEnabled);
    }

    @Override
    public void saveDefaultSkillsEnabled(Long userId, boolean enabled) {
        springDataRepository.upsert(userId, enabled);
    }
}
