# 코딩 에이전트 기본 스킬 — 출처와 라이선스

Qeploy 가 사용자 키로 돌리는 코딩 에이전트(Claude Code·Codex CLI)에 기본으로 붙이는 스킬이다(#725).
사용자가 `PUT /api/v1/agent/skills` 로 끄면 아무것도 붙지 않는다. 붙이는 방법은 `docs/byok-coding-agent-design.md` 참고.

| 스킬 | 출처 | 경로 · 판 | 라이선스 |
|---|---|---|---|
| `frontend-design` | https://github.com/anthropics/skills | `skills/frontend-design` @ `41bbe19d1a1a7eaab5e7bb9050a417e5c6cffc8f` | Apache-2.0 (`frontend-design/LICENSE.txt`) |
| `qeploy-web-quality` | Qeploy 가 직접 썼다 | — | Qeploy |

- `frontend-design/SKILL.md` 와 `frontend-design/LICENSE.txt` 는 위 커밋의 파일을 **고치지 않고** 그대로 옮겼다.
  고칠 일이 생기면 Apache-2.0 §4(b)에 따라 바꾼 파일에 바꿨다는 표시를 남기고 이 표에도 적는다.
- `LICENSE.txt` 는 `SKILL.md` 옆에 두어 컨테이너에도 함께 들어간다(스킬 머리말이 그 파일을 가리킨다).
- 새 스킬을 더하면 이 표, `DefaultSkillCatalog` 의 목록, `.notion/api.md` 의 응답 예시를 함께 고친다.
