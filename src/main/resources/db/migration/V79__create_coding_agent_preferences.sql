-- 이슈 #725: 코딩 에이전트(Claude Code·Codex CLI)에 기본 스킬을 붙일지 사용자마다 정한다.
--
-- 행이 없으면 켠 것으로 본다(기본 ON). 끈 사용자, 또는 한 번이라도 바꾼 사용자만 행이 생긴다.
-- 사용자를 지우면(탈퇴) 함께 지워진다 — UserWithdrawalStore.CASCADED_TABLES 에 올렸다.
-- 번호는 머지 직전에 develop 최신 번호를 보고 다시 정한다(AGENTS.md 함정 1).

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS coding_agent_preferences (
    user_id BIGINT NOT NULL,
    default_skills_enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '기본 스킬을 붙이는지(0: 끔, 1: 켬)',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_coding_agent_preferences_user
        FOREIGN KEY (user_id)
        REFERENCES users (user_id)
        ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
    COMMENT='사용자별 코딩 에이전트 실행 설정';
