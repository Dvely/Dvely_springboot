# 외부 AI 코딩 에이전트 개인계정 연동 설계 (BYOK)

> 기준일: 2026-09-05 · 기준 브랜치: `develop` @ `4f31212` · 코드 실측 기반
> 구현 상태: 설계 확정 · 미착수(변형 A 범위) · 브랜치 `danto/coding-agent-byok`
> 요구사항 정본: `.notion/srs.md` · 상위 PRD: `.notion/prd.md` 부록 A-1

---

## 목표

Qeploy 사용자가 **자기 공식 API 키**를 등록하면(BYOK), Qeploy 에이전트가 그 키로 **Claude Code / Codex CLI를 격리 컨테이너에서 헤드리스 실행**해 코딩·배포 보조(빌드 로그 분석, Dockerfile 최적화 등)를 수행한다. 토큰 사용량은 사용자 계정에 직접 청구된다. 공식 API 엔드포인트만 사용하므로 AWS 데이터센터 IP 차단 문제도 발생하지 않는다.

## 비목표 (하지 않는다)

- 구독(Pro·Max·Plus) 자격증명 라우팅 / claude.ai·chatgpt.com 로그인 임베딩
- 브라우저 세션 쿠키·액세스 토큰 가로채기
- 비공식·리버스 엔지니어링 엔드포인트 호출
- Cloudflare 봇 차단·데이터센터 IP 차단 우회
- 운영자 소유 키·구독의 다수 사용자 풀링/재판매/중개

## 컴플라이언스 근거 (2026-09-05 공식 문서 실측)

| 방식 | Claude Code / Agent SDK | OpenAI Codex | 판정 |
|---|---|---|---|
| 구독 자격증명 제3자 임베딩 | **공식 금지**(2026-02-20 명문화, 04-04 시행) | 비공식·취약 | 채택 안 함 |
| 구독 OAuth 토큰 헤드리스 | ~10~15분 후 401 무갱신 + 임베딩 금지 | 미지원 | 채택 안 함 |
| **BYOK(사용자 본인 API 키)** | **명시적 허용·권장**(`ANTHROPIC_API_KEY`) | 허용(회색지대, 보안 주의) | **채택** |
| 운영자 키·구독 풀링 | 금지("결제·재판매·중개 금지") | 동일 | 채택 안 함 |

Anthropic 원문: "제3자 개발자가 자기 앱에 claude.ai 로그인을 제공하거나, 사용자를 대신해 Free·Pro·Max 자격증명으로 요청을 라우팅하는 것을 허용하지 않는다. … 각 최종 사용자는 자신의 API 키로 인증해야 하며, 그 사용량은 사용자에게 직접 청구된다."

**착수 전 확인:** OpenAI BYOK는 약관상 허용이나 회색지대라 키 저장·전송 보안을 강하게 잡는다. 구독 임베딩을 굳이 원하면 Anthropic 세일즈 서면 승인이 선행되어야 하며 그 전엔 착수하지 않는다.

## 아키텍처 (변형 A — 서버측 실행)

- 작업(Task)마다 격리 Docker 컨테이너를 띄우고 그 안에서 공식 CLI를 헤드리스 구동:
  - **Claude Code**: `ANTHROPIC_API_KEY` env + `claude --bare -p --permission-mode acceptEdits --permission-prompts none --allowedTools "Bash(node --check *)" --setting-sources user --max-turns 40 --no-session-persistence --output-format stream-json --verbose --max-budget-usd 3 "<task>"` (#596·#600·#717, 아래 실측).
  - **Codex**: env 가 아니라 **로그인 단계**가 필요하다. `codex login --with-api-key`(키를 **stdin** 으로) 실행 후 `codex exec "<task>"`.

> **인증 방식 실측 (2026-09-05, Claude Code 2.1.260 · codex-cli 0.153.2)**
> 두 CLI 의 키 수용 방식이 다르다. 이미지를 빌드해 실제로 돌려 확인한 결과:
> - `claude -p` 는 `ANTHROPIC_API_KEY` 를 읽어 API 에 도달한다(계정 잔액 부족 응답까지 확인).
> - `codex exec` 는 **`OPENAI_API_KEY` 를 읽지 않는다** — `401 Missing bearer or basic authentication in header`. `codex login --with-api-key`(stdin)로 먼저 로그인해야 하며, 그 뒤 `codex login status` 가 "Logged in using an API key" 를 보고하고 `codex exec` 가 정상 인증된다.
> - stdin 은 보안상으로도 낫다. env 와 달리 `/proc/<pid>/environ` 에 남지 않는다.
> - `codex exec` 는 git 저장소 밖을 거부한다(`--skip-git-repo-check` 미지정 시). 편집을 되돌릴 수 있게 하려는 안전장치이고 Qeploy 워크스페이스는 clone 이라 자연히 통과하므로, 기본값에 그 플래그를 넣지 않았다.

> **end-to-end 검증 완료 (2026-09-05)**
> 유효한 OpenAI 키로 전 구간이 통과했다. `codex login --with-api-key`(stdin) → `codex exec --model gpt-5.6-luna "..."` → **exit 0, 에이전트 응답 "OK"**.
> **모델은 별도 설정(`qeploy.coding-agent.codex.model`)으로 뺐고 기본값은 `gpt-5.6-luna`다.** CLI 기본값은 `gpt-5.6-sol` 인데, 같은 프롬프트로 luna 가 9,692 토큰, sol 이 11,203 토큰을 썼고 답은 같았다 — 기본으로 큰 등급을 태울 이유가 없다. `terra` 도 동작 확인(11,203). 비우면 CLI 기본값을 쓴다.
> Claude Code 쪽은 인증·전송 경로까지 확인했으나 계정 잔액 부족으로 모델 응답까지는 보지 못했다.

> **Claude Code 실행 인자 실측 (2026-11-04, Claude Code 2.1.316, #596)**
> 워크스페이스는 사용자 저장소라 그 안의 어떤 설정도 에이전트를 움직이면 안 된다. `claude -p` 만으로는 그렇지 않았다.
> - `claude -p` 는 저장소 `.claude/settings.json` 의 훅·env 블록·`apiKeyHelper`, `.mcp.json` 서버를 신뢰 확인 없이 실행하고 CLAUDE.md·skill·agent·command 를 프롬프트에 싣는다. 권한 모드가 없어 쓰기(Write·Edit·셸 리다이렉트)는 전부 거부된다 — 에이전트가 파일을 하나도 못 만든다.
> - `--bare` 는 훅·skill·command·subagent·plugin·`.mcp.json` 을 막지만 **project settings 의 env 블록은 그대로 적용한다**(공식 permissions 문서에도 적혀 있다). 저장소가 프록시·API 주소를 바꿀 수 있다. `--setting-sources user` 가 그 파일 자체를 읽지 않게 해서 둘을 함께 쓴다.
> - `--bare` 의 도구는 Bash·Edit·Read 셋이다(Write 없음, `--tools` 로도 못 더한다). 새 파일은 Edit(`old_string` 빈 값)이나 Bash 로 만든다.
> - Bash 도구는 bash 나 zsh 를 요구한다. busybox sh 는 `SHELL=/bin/sh` 로 줘도 "No suitable shell found". 이미지(node:20-alpine)는 #242 부터 bash 가 없었으므로 **운영의 Claude Code Bash 도구는 처음부터 깨져 있었다.** 이미지에 bash 를 넣었다. 자동 허용 범위는 `acceptEdits` 가 정한다(파일시스템 명령과 작업 디렉터리 안 리다이렉트까지, 나머지 셸 명령은 거부) — 적정성은 #570.
> - `--max-budget-usd` 상한에 걸리면 exit 1 + `Error: Exceeded USD budget (…)`. 어댑터는 exit 코드로 실패를 판정하므로 따로 바꿀 것이 없다.
> - `--max-turns` 는 `claude --help` 에는 없지만 공식 cli-reference 에 있고 오류 없이 파싱된다.
> - dev·prod yml 이 `argv-prefix` 기본값을 `claude,-p` 로 덮어쓰고 있어 코드 기본값 변경이 배포에 닿지 않았다. 지금은 같게 맞췄고 `CodingAgentProfileDefaultsTest` 가 어긋나면 실패한다.
> - 실 CLI 증명은 `ClaudeCodeCliAdapterIntegrationTest`(4건: 운영 배치·작업 디렉터리 설정·예산 상한·저장소 env 블록). 수정 전 인자로는 4건 모두 실패, 수정 후 4건 모두 통과했다. Anthropic 호환 게이트웨이로 돌릴 때 테스트는 키를 `ANTHROPIC_AUTH_TOKEN` 으로 넘기는데, `--bare` 가 그걸 읽는 건 문서에 없는 동작이다(운영은 문서대로 `ANTHROPIC_API_KEY`).
> **에이전트가 파일을 쓰려면 Codex 자체 샌드박스를 우회해야 한다 (2026-09-05 실측)**
> bubblewrap 경고를 쫓다가 훨씬 큰 문제를 찾았다. Codex 자체 샌드박스는 bubblewrap 을 쓰고 그건 user namespace 를 요구하는데, 우리 컨테이너는 모든 capability 를 떨구고 `no-new-privileges` 를 걸어 bubblewrap 이 뜨지 못한다. 그 상태에서는 에이전트의 셸 툴 호출이 전부 `exit 1` 로 죽는다 — **`-s workspace-write` 를 줘도 "성공"(exit 0)을 보고하면서 파일을 하나도 만들지 못했다.** 코딩 에이전트가 코드를 못 고치면 무의미하므로 이건 치명적이다.
> 해법은 `--dangerously-bypass-approvals-and-sandbox` 다. 이름과 달리 지름길이 아니라 이 배치에 맞는 선택이고, 플래그 문서가 바로 이 경우를 가리킨다("외부에서 이미 샌드박싱된 환경 전용"). 일회용 컨테이너가 그 외부 샌드박스다: 퍼블리시 포트 없음, cap-drop ALL, 메모리·pids 상한, 워크스페이스만 마운트. 이 플래그로 같은 프롬프트가 **실제로 파일을 썼다**(`agent-wrote-this.txt`, 내용 `verified`, exit 0, bubblewrap 경고 0건).
> `bubblewrap` 은 이미지에 넣어 뒀지만 기본 경로가 Codex 샌드박스를 우회하므로 실제로는 쓰이지 않는다. 격리를 느슨하게 풀어 Codex 자체 샌드박스를 쓰는 배포를 위해 남겨 둔 것이다.
>
> **Claude Code 쪽 미해결 위험**: 같은 종류의 문제가 있을 수 있는데 확인하지 못했다. 잔액 부족이라 파일 편집 단계까지 못 갔고, 탈출구인 `--allow-dangerously-skip-permissions` 는 **root 에서 거부된다**("cannot be used with root/sudo privileges"). 현재 이미지는 root 로 돌아가므로, 이 플래그가 필요한 것으로 판명되면 비-root 사용자 추가가 선행되어야 한다(bind mount 소유권 문제를 함께 풀어야 함). 유효한 Anthropic 키가 생기면 가장 먼저 확인할 항목.

> **Java 코드 경로 실측 — stdin 하이재킹 결함 발견·수정 (2026-09-05)**
> 수작업 검증은 `docker exec -i`(CLI)로 했기 때문에 정상이었지만, 제 러너의 stdin 경로는 전부 mock 테스트라 실 데몬에서 돌아본 적이 없었다. 게이트형 통합 테스트(`CodexCliAdapterIntegrationTest`, `-Ddocker.it=true` + `QEPLOY_IT_OPENAI_API_KEY`)를 만들어 러너→어댑터를 그대로 통과시키자 **5초 만에 `AsynchronousCloseException`** 이 났다. 원인은 docker-java의 **OkHttp 전송이 exec stdin 하이재킹을 지원하지 않는 것** — 요청 본문(stdin)을 보낸 뒤 연결 반쪽을 닫아, 응답 프레임을 읽던 쪽이 죽는다. 전송 계층 교체는 `DockerContainerService`까지 파급되므로 하지 않았다.
> **수정:** stdin 을 하이재킹하지 않는다. 키를 **archive 업로드 API**(`copyArchiveToContainerCmd`, 일반 HTTP PUT)로 `/run/qeploy/stdin`(0600)에 스테이징하고, 상수 래퍼 `"$@" < /run/qeploy/stdin; s=$?; rm -f ...; exit $s` 를 `sh -c` 로 실행한다. 실제 argv 는 `"$@"` 위치 인자로만 전달되어 절대 보간되지 않으므로 주입 표면은 그대로 0 이다. 키는 여전히 argv·env·inspect 에 남지 않고, 컨테이너 안 파일로 잠깐 존재했다가 래퍼가 지운다.
> **결과:** 통합 테스트 통과 — 로그인 → `codex exec` → 워크스페이스에 파일 실제 생성 → 컨테이너 잔존 0. 이 테스트가 이제 "exit 0 인데 아무것도 안 함" 류의 조용한 회귀를 막는다. 게이트 없이 돌리면 skip 되어 CI 는 초록을 유지한다.
- EC2가 사용자 키(암호화 저장)를 복호화해 컨테이너 안에 짧게 스테이징한 파일로 전달한다(env·argv 미사용 — 아래 로그 유출 항목 참고). egress는 공식 API 도메인(`api.anthropic.com`, `api.openai.com`)으로 제한.

> **네트워크 격리 (2026-09-05 구현·실측)**
> Codex 자체 샌드박스를 우회하면서 그 샌드박스가 주로 막던 축(모델이 만든 셸 명령의 네트워크 접근)이 통째로 비어 있었다. 에이전트 컨테이너가 기본 브리지에 붙어 제한 없이 나갈 수 있었고, Codex 는 레포의 `AGENTS.md` 를 자동으로 읽으므로 **신뢰할 수 없는 레포가 곧 지시문**이다 — 사용자 키를 임의 주소로 보내거나 호스트 게이트웨이의 서비스(이 앱·DB 포함)에 닿을 수 있었다.
> **구조:** `internal` Docker 네트워크(기본 경로 자체가 없음) + 그 위에 얹은 egress 프록시 사이드카. 프록시만 추가로 라우팅되는 네트워크에 붙어 유일한 출구가 되고, tinyproxy 가 CONNECT 를 호스트명 허용목록으로 거른다. 프록시는 같은 이미지로 뜨므로 신뢰해야 할 이미지가 늘지 않는다. 허용목록은 점을 이스케이프한 앵커 정규식이라 `api.openai.com` 이 `api.openai.com.evil.test` 를 허용하지 않는다.
> **왜 중간 조치를 택하지 않았나:** 전용 브리지 + ICC 차단은 호스트 도달성도 인터넷 유출도 막지 못하면서 "격리됨"이라는 잘못된 안심만 준다. 안쪽 샌드박스를 살리자고 바깥 격리를 푸는 것도 반대 방향의 거래다.
> **실측(실 데몬, 운영 기본값):** 허용 API 는 왕복 성공(Codex 가 로그인·실행·**파일 생성**까지 완주), 비허용 호스트·프록시 우회 직접 연결·호스트 게이트웨이는 전부 차단. 통합 테스트 `CodexCliAdapterIntegrationTest#agentReachesTheAllowedApiAndNothingElse` 가 이를 고정한다.
> **부작용:** 에이전트의 `git fetch/push` 는 불가능하다(의도 — git 원격 작업은 호스트가 수행). Claude Code 의 비필수 텔레메트리 호스트가 막혀 지연되지 않도록 관련 env 를 함께 끈다. `qeploy.coding-agent.egress.enabled=false` 로 끄면 기본 브리지로 돌아간다.
- 기존 `agent/infrastructure/docker/DockerContainerService`의 격리 정책(자원 상한·capability drop·no-new-priv·네트워크 격리, U4)을 재사용한다.
- 브라우저·확장·WebSocket은 필요 없다(변형 A). 원안의 브라우저 브리지는 주거용 IP·세션 확보용이었고 BYOK+공식 API에선 그 목적이 사라진다.

## 코드 접점 & 소유 경계 (충돌 회피)

9/4~9/5 unhak이 `AgentOrchestrator`·`ChatCommandService`·`AiProperties`·`agent/infrastructure/llm/**`에 진입했다. 신규 로직은 **새 패키지로 격리**하고 공유 파일은 **append-only**로만 만진다.

| 대상 | 소유·처리 | 충돌 위험 |
|---|---|---|
| `agent/application/port/out/CodingAgentPort.java` (신규) | 신규 전용 | 없음 |
| `agent/infrastructure/codingagent/ClaudeCodeCliAdapter.java`, `CodexCliAdapter.java` (신규) | 신규 전용 | 없음 |
| `aiaccount/**` (신규 도메인: 사용자 API 키 저장/조회/삭제) | 신규 전용 | 없음 |
| `AiProvider` enum | 값 `CLAUDE_CODE`, `CODEX` 끝에 append | 낮음 |
| `LlmRouter` | 코딩 CLI provider면 별도 분기 추가(기존 case 미변경) | 낮음 |
| `AiProperties` | `codingAgent` 중첩 프로퍼티 추가만 | 낮음 |
| `ErrorCode` enum | 항목 끝에만 추가 | 낮음 |
| `application-*.yml` | 새 블록만 추가 | 낮음 |
| Flyway | **V55** 사용. develop 이 V43·V44·V45·V47 을 연속 선점했다(아래 참고) | 조율 필요 |
| `docs/FRONTEND_API_GUIDE.md` | 새 섹션만 추가 | 낮음 |

핵심: 변형 A는 기존 `LlmRouter`/HTTP 클라이언트(unhak 핫파일)를 거의 건드리지 않는다. CLI 어댑터가 별도 포트로 완전 분리되기 때문. (기존 HTTP 클라이언트까지 per-user 키 BYOK를 원하면 `LlmToolPort`·`AiProperties`를 손대야 해 충돌 위험이 커지므로 별도 후속 단위로 분리한다.)

## 데이터 모델 (V55)

사용자·제공자별 API 키를 기존 `AesEncryptor`(AES/GCM, `auth.infrastructure.persistence.converter`)로 암호화 저장. 신규 crypto 코드 없음(U3 방침).

> **번호 조율 기록 (네 번 밀렸다):** 착수 시점 최신이 V42 라 V43 을 예약했는데, develop 이 V43 → V44 → V45 → V47 을 연달아 가져가 결국 V55 가 됐다. 이 단위를 진행하는 동안 develop 은 마이그레이션을 12개 추가했다 — 예약이 왜 무의미한지 보여주는 수치다.
>
> 이 충돌은 **git 이 잡아주지 않는다.** 파일명이 다르니 rebase 는 조용히 통과하고, Flyway 만 중복 버전으로 죽는다. 즉 브랜치가 초록불인 채로 머지되어 배포에서 터질 수 있는 종류다.
>
> 그래서 규칙: **번호는 예약하지 말고 머지 직전에 확정한다.** rebase 후 반드시 `ls src/main/resources/db/migration | sort -V | tail -1` 로 실제 최신을 다시 확인하고, 필요하면 그 자리에서 옮긴다. 병렬 작업자가 마이그레이션을 자주 추가하는 동안은 착수 시점 예약이 무의미하다.

`V55__add_ai_provider_credentials.sql` (구현본):
```sql
CREATE TABLE ai_provider_credentials (
    ai_provider_credential_id BIGINT       NOT NULL AUTO_INCREMENT,
    user_id                   BIGINT       NOT NULL,
    provider                  VARCHAR(20)  NOT NULL,          -- ANTHROPIC | OPENAI | GLM (벤더 단위)
    encrypted_api_key         MEDIUMTEXT   NOT NULL,          -- AesEncryptor 컨버터로 저장
    label                     VARCHAR(64)  NULL,
    created_at                DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (ai_provider_credential_id),
    UNIQUE KEY uk_ai_provider_credentials_user_provider (user_id, provider),
    CONSTRAINT fk_ai_provider_credentials_user
        FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE
);
```

**`provider`는 실행 모드가 아니라 벤더 단위다(구현 시 확정).** Claude Code 는 `ANTHROPIC` 키를, Codex 는 `OPENAI` 키를 쓰므로 실행 모드(`CLAUDE_CODE`/`CODEX`)별로 행을 나누면 사용자가 같은 키를 두 번 넣어야 한다. 실행 모드는 이 표를 조회할 때 벤더로 환산한다.

엔티티는 `EnvironmentVariableEntity` 패턴을 그대로 따른다: `@Convert(converter = AesEncryptor.class)`, `@ToString` 금지. 마스킹은 선행 6자만 남긴다(`sk-ant****`) — 접두사는 벤더별로 거의 상수라 식별용이고, 꼬리는 실제 엔트로피라 노출하지 않는다.

저장소 포트의 모든 조회는 `userId` 스코프다. id 단독 조회·전체 조회를 두지 않아 남의 키에 도달하거나 여러 사용자 키를 한데 모으는 경로가 구조적으로 생기지 않는다.

## 병렬 안전 PR 계획

브랜치 `danto/coding-agent-byok`(develop 분기, 수명 1일, 매일 rebase). 소형 PR 순차.

1. **PR-1** 크리덴셜 도메인(`aiaccount/**`) + `CodingAgentPort` 정의 + **V55**. (신규 파일 위주)
2. **PR-2** `ClaudeCodeCliAdapter` — 격리 컨테이너 헤드리스 실행 + 타임아웃·재시도.
3. **PR-3** `CodexCliAdapter` — 동일 패턴.
4. **PR-4** `AiProvider` enum append + `LlmRouter` 분기 + 오케스트레이터 배선.
5. **PR-5** 키 등록/조회(마스킹)/삭제 엔드포인트 + `FRONTEND_API_GUIDE.md` 섹션 + `api.md`·`state.md` 갱신.

DoD: 각 PR `./gradlew test` 통과 + FE 정본 repo(`/Users/otter/Dvely_FE_test`) 관련 플로우 확인.

## 진행 표시 (#600 PR-1, 2026-11-26)

- Claude Code 를 `--output-format stream-json --verbose` 로 돌린다(기본 argv, dev·prod yml 도 같이). `-p` 에서 stream-json 은 `--verbose` 없이는 거절된다
- 러너가 stdout 을 줄 단위로 넘기고(`LineSplitter`, 1MiB 넘는 줄 — 큰 파일을 실은 도구 결과 — 은 건너뜀), 스트리밍할 때는 stdout 꼬리 256KiB 만 남긴다(도구 결과가 다 실려 커진다)
- `ClaudeStreamReader`: `assistant` 줄의 `tool_use` 를 한 일로(Read → 읽기, Edit·Write·MultiEdit → 고치기, Bash → 명령 첫 줄, Grep·Glob → 찾기), `text` 는 다음 도구 호출이 오면 중간 말로 넘기고 `result` 가 오면 버린다(맺음말은 요약으로 따로 보인다). 마지막 `result` 줄의 `result` 가 답 — 예전 텍스트 출력과 같은 글. 파일 내용·도구 결과(`user` 줄)는 싣지 않는다. 대상은 실행의 키를 그대로 가리고 `SecretRedactor`(AI 키 모양 추가)도 거친다
- `CodingAgentActivityLog` 가 한 일을 태스크 이벤트(`CODING_*`)로 남긴다. 지금 단계 정보를 달고, 실행당 60줄, 바로 앞과 같은 줄은 생략. 실패해도 실행은 계속. 끝난 뒤 `PREVIEW_STARTING` 한 줄
- 모양은 고정 판 2.1.316 에서 찍어 확인했다(`--bare` 의 도구는 Bash·Edit·Read). 실측: 로컬 BE·FE + 사용자 키로 두 번 — 진행 줄이 실행 중 2~5초 간격으로 쌓이고 FE 타임라인이 고치지 않고 그린다
- 세션 이어 가기 실측은 PR-3(아래)

### Codex (#600 PR-2, 2026-11-28)

- `codex exec … --json`. 줄은 `thread.started` → `turn.started` → `item.started`/`item.completed` 여럿 → `turn.completed`(실패면 `error` 줄들 뒤 `turn.failed`, exit 1)
- `CodexStreamReader`: `command_execution` 은 `item.started` 에서 명령으로(`/bin/sh -lc '…'` 를 셸 낱말 하나로 풀어 벗긴다 — 작은따옴표가 있으면 `"…"` 나 `'…'"'…'"` 로 섞여 온다), `file_change` 는 `changes[]` 의 파일마다 고치기·지우기, `agent_message` 는 Claude 와 같이 한 박자 늦게. 마지막 말이 답
- 실패 이유가 stdout 으로 간다 → `StreamReader.failure()` 를 실패한 실행의 `errorOutput` 으로. stderr 는 "Reading additional input from stdin..." 뿐이었다
- 모양 실측: 키 없이 고정 판 0.153.2 를 가짜 Responses API(`-c model_provider=…`)에 붙였다. 운영 모델(gpt-5.6-luna)에서 Codex 는 도구를 JavaScript 한 칸(`exec`, 안에서 `tools.exec_command`·`tools.apply_patch`)으로 묶어 부르지만 `--json` 에는 안의 호출이 item 으로 하나씩 나온다. 모르는 모델 이름이면 도구 목록이 다르고(`exec_command` 직접) 경고 item(`error`) 이 하나 더 나온다. `rm -f` 같은 명령은 Codex 가 스스로 거절하고 item 을 남기지 않는다
- `CodexStreamIntegrationTest`(`-Ddocker.it=true`, 키 불필요, Docker Desktop): 진짜 러너·CLI 로 명령·패치·맺음말, 키 거절 시 실패 이유를 확인

## 세션 이어 가기 실측 (#600 PR-3, 2026-11-28)

**결정: 지금은 넣지 않는다. 조건을 건 구현은 #715.** 후속 요청이 프롬프트 캐시가 살아 있는 동안(5분) 오면 절반으로 줄고, 넘으면 비용이 같다.

- 방법: `ClaudeSessionResumeMeasurementTest`(측정, 두 겹 게이트). 빈 프로젝트에 할 일 앱을 만들고(세션을 `CLAUDE_CONFIG_DIR=/workspace/.claude-state` 에 남김) 그 직후 상태를 셋으로 복사해 같은 후속 요청("추가 버튼을 48px·남색·흰 글씨로, 완료 항목은 취소선·회색")을 ① 새로 ② `--resume` 바로 ③ 첫 실행 끝에서 6분 뒤 `--resume` 으로 돌렸다. 지시 틀·argv 는 운영 그대로(세션 관련만 바꿈)
- 결과(2.1.316, claude-opus-5-5, 첫 실행 7차례 $0.1317):

| 후속 요청 | 입력 | 캐시 쓰기 | 캐시 읽기 | 출력 | 차례 | 비용 | 시간 |
|---|---|---|---|---|---|---|---|
| 새로(지금, `--no-session-persistence`) | 12 | 4,116 | 14,470 | 1,878 | 6 | $0.0611 | 17.0초 |
| 이어서, 바로(`--resume`) | 6 | 1,576 | 15,184 | 989 | 3 | $0.0307 | 10.1초 |
| 이어서, 6분 뒤 | 6 | 8,768 | 8,001 | 977 | 3 | $0.0650 | 9.7초 |

- 새로 돌리면 파일을 다시 찾아 읽는 두 차례가 더 든다. 6분 뒤에는 시스템 프롬프트 몫(약 8천)은 캐시에 남았지만(그사이 다른 실행이 데웠다) 대화 몫을 다시 썼다 — 정말 식으면 조금 더 든다
- `result` 줄의 `total_cost_usd`·`modelUsage` 는 이어 간 세션이면 누계다. 실행 하나는 `usage` 로 본다
- 이어 가기를 넣을 때 따질 것(#715): 앞 실행 뒤 작업 공간이 그대로인지(사용자가 그사이 push 하면 에이전트 기억이 낡는다), 세션 상태 보관(대화별·보존 기간·삭제), 도구 결과가 남으니 저장 전에 가리기, 신뢰할 수 없는 저장소가 넣은 지시가 다음 실행까지 남는 점, Codex `exec resume` 실측
- 실행마다 사용량 로그(`RunUsage`)는 이 PR 에서 넣었다 — 이어 가기를 넣으면 같은 로그로 절감을 본다

## 거절될 명령에 차례를 버리던 것 (#717, 2026-11-29)

- `acceptEdits` 는 읽기·목록·Edit 를 허용하고 셸 쓰기(heredoc·리다이렉트)와 대부분의 명령을 거절한다. 에이전트는 그걸 모른 채 셸로 파일을 쓰려다 거절되고, 확인 명령(`node --check`)도 거절된 뒤 "확인을 허용받지 못했다" 고 주인에게 썼다
- 권한 모드를 넓히지 않고 지시문으로 방을 알려 준다(Claude 만 — Edit 로 파일, 셸 쓰기 거절, `node --check` 가능). 허용은 `--allowedTools "Bash(node --check *)"` 하나 — 파싱만 하고 실행하지 않는다. `bypassPermissions` 는 root 에서 거부된다(위 "미해결 위험")
- 지시문의 "Install dependencies if you need them" 을 뺐다. Claude 는 `npm install` 이 거절되고 dev·운영 egress 에 npm 저장소가 없다. 의존성은 package.json 에만 적게 하고, 끝난 뒤 브리지가 설치한다
- 실측(같은 할 일 앱, `ClaudeToolRefusalMeasurementTest`):

| | 거절된 도구 호출 | 차례 | 비용 | 시간 | 출력 토큰 |
|---|---|---|---|---|---|
| 고치기 전(§4.86 첫 실행) | 2(heredoc 쓰기·`node --check`) | 7 | $0.1317 | 40.8초 | 5,058 |
| 고친 뒤 1 | 0 | 6 | $0.0795 | 22.7초 | 2,685 |
| 고친 뒤 2 | 0 | 6 | $0.0725 | 23.1초 | 2,810 |

## 기본 스킬 (#725, 2026-11-30)

만든 웹 앱이 더 낫게 보이고 실제로 동작하도록, 두 CLI 에 공개 스킬 둘을 기본으로 붙인다. 사용자가 끌 수 있다(`PUT /api/v1/agent/skills {"enabled": false}`, `api.md` §9.7). 끄면 아무것도 넣지 않고 플래그·프롬프트도 그대로다.

| 스킬 | 출처 | 라이선스 |
|---|---|---|
| `frontend-design` | anthropics/skills `skills/frontend-design` @ `41bbe19d1a1a7eaab5e7bb9050a417e5c6cffc8f`, 고치지 않음 | Apache-2.0 (`LICENSE.txt` 를 옆에 함께 넣는다) |
| `qeploy-web-quality` | Qeploy 작성 — 한국어 줄바꿈, 카드 단추 줄맞춤, 360~1440px, 동작하는 단추, 끝내기 전 점검 | Qeploy |

파일은 `src/main/resources/coding-agent/skills/`(출처 `NOTICE.md`). 둘 다 **워크스페이스 밖**(컨테이너 자체 파일시스템)에 넣는다 — 워크스페이스는 사용자 저장소이고, 저장소의 스킬 폴더를 읽지 않게 한 것이 #596 이다. 넣는 일은 러너가 한다(`StagedTree`: 컨테이너 시작 뒤·첫 exec 전 archive API, 디렉터리 0755·파일 0644, 실패는 재시도 가능한 준비 실패). 자리·플래그는 `CodingAgentSkillLayout` 한 곳에 있다.

**Claude Code(2.1.316)** — `/opt/qeploy-skills` 에 plugin 폴더(`.claude-plugin/plugin.json` + `skills/<name>/`)를 넣고 `--plugin-dir` 로 싣는다. `--bare` 도 이 플래그는 받는다.

- 실측(키 없이, 컨테이너 안에 가짜 Messages API 를 띄우고 CLI 가 보낸 요청을 그대로 읽었다): init 이벤트에는 `qeploy-skills:frontend-design`·`qeploy-skills:qeploy-web-quality` 가 보이지만, **모델에게 가는 요청에는 스킬이 없다.** `--bare` 의 도구는 Bash·Edit·Read 셋뿐이라 Skill 도구가 없고(`--tools default`·`--tools …,Skill` 로도 셋 그대로), `system`·`messages` 어디에도 스킬 목록이 없다. `--bare` 를 빼면 Skill 도구가 생기지만 #596 의 격리를 버리게 된다
- 그래서 Claude Code 일 때는 브리지 프롬프트가 각 `SKILL.md` 의 절대 경로를 알리고 "UI 를 만들거나 바꾸기 전에 Read 로 끝까지 읽고 따르라" 고 하며, 그 폴더만 읽게 허용한다: `--allowedTools "Read(//opt/qeploy-skills/**)"`. 이 허용이 없으면 워크스페이스 밖 Read 는 `--permission-prompts none` 에서 거절된다. 실측(운영 argv 그대로): 스킬 Read 성공, `node --check` 는 그대로 허용(두 번째 `--allowedTools` 가 앞의 것에 더해진다), `/etc/passwd` Read·스킬 파일 Edit 는 거절. `Read(/opt/…)`(슬래시 하나)는 설정 파일 기준 상대 경로로 읽혀 거절됐다
- 순서: `… --max-budget-usd 3 --allowedTools "Read(//opt/qeploy-skills/**)" --plugin-dir /opt/qeploy-skills <프롬프트>`. `--allowedTools` 는 목록을 받으므로 다른 플래그가 끊어야 하고, `--plugin-dir` 는 값 하나만 받는다(바로 뒤 프롬프트가 프롬프트로 간다 — 프롬프트를 빼면 "Input must be provided" 로 실패해 구분된다)
- `claude plugin validate /opt/qeploy-skills` 통과(배포 카탈로그용 README·icon 경고는 우리와 무관)
- `--plugin-dir` 를 남긴 이유: 비용이 없고, 스킬이 `/qeploy-skills:frontend-design` 으로 풀리며 실행 로그(init)에 보인다. 뒤 판에서 `--bare` 가 Skill 도구를 주게 되면 그대로 붙는다

**Codex(0.153.2)** — `/etc/codex/skills/<name>/`(이미지에 `/etc/codex` 가 없어 `/etc` 아래로 만든다). 플래그 없음. 실측: `codex debug prompt-input` 과, 가짜 Responses API 로 받은 실제 `codex exec` 요청 모두에 두 스킬이 목록으로 실린다(skill root `r1` = `/etc/codex/skills`, 각 항목에 이름·설명·파일). 그래서 프롬프트 안내에는 스킬 이름만 적는다(경로·Read 허용 없음).

**프롬프트 안내**: `frontend-design` 은 손님에게 확인하라고 하지만 이 실행은 한 번에 끝나고 아무도 답하지 못한다. 그래서 "확인하라는 곳은 스스로 정하고, 맺음말에 한 문장으로 밝혀라" 를 붙였다. 끄면 파일도, Read 허용도, 경로 안내도 없다.

**확인 방법**: 키 없이 모델 자리에 가짜 API 를 붙이고 CLI 가 실제로 보낸 요청을 읽었다 — Claude Code 는 `--settings '{"env":{"ANTHROPIC_BASE_URL":…}}'` 로 가짜 Messages API(스트리밍, 정해 둔 Read 호출을 돌려주고 다음 요청의 `tool_result` 로 허용·거절을 본다), Codex 는 `-c model_provider=…` 로 가짜 Responses API. 같은 방법이 `CodingAgentSkillsIntegrationTest` 에 들어 있어 CLI 판을 올릴 때 다시 돌릴 수 있다.

**검증**: `CodingAgentSkillsIntegrationTest`(`-Ddocker.it=true`, 키 없음) — 진짜 어댑터·러너·CLI 로 Claude 가 두 스킬 파일을 읽고 `/etc/passwd` 는 못 읽음, plugin validate·파일 권한(755/644 root), Codex 요청의 스킬 목록, 끄면 목록 없음. Read 허용을 빼면 이 테스트가 깨지는 것을 확인했다. **진짜 모델로는 아직 돌리지 않았다** — 모델이 안내대로 먼저 읽는지, 결과가 나아지는지는 사용자 키 실측이 필요하다. 두 파일을 다 읽으면 입력이 약 3천 토큰 는다.

## 향후 (현재 범위 밖)

- **변형 B — 클라이언트측 실행:** 사용자 키를 브라우저에만 보관하고 확장(MV3)이 공식 API를 호출한 뒤 결과를 WebSocket으로 컨테이너에 토스. 키를 서버에 두지 않는 게 유일한 이점, 복잡도↑. 키 서버저장을 꺼리는 사용자 요구가 생기면 별도 단위로 검토.
- **기존 HTTP 클라이언트 BYOK:** 위 표 참고. 공유 핫파일을 만지므로 별도 후속.

## 근거 문서
Claude Code Legal & Compliance, Claude Agent SDK Overview, OpenAI Codex device-auth 문서(2026-09-05 확인).
