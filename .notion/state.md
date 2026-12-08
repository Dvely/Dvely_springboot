# Qeploy 개발 상태

> 기준일: 2026-10-20 · 기준 커밋: 02a2240 · 코드 실측 기반

## 1. 기준

- 기준일: 2026-10-20
- 기준 커밋: `02a2240` (PR #475 플래너 instruction 언어 반영, develop). 2026-09-28 이후 커밋의 반영 내역은 §4.22·§4.23·§3.15와 §4.33~§4.36 참고
- 제품 기준: `.notion/prd.md` (§15.2는 2026-07-18 사용자 확정으로 예외 개정, §2.23 참고)
- 구현 기준: 현재 Spring Boot 코드, Flyway migration, 테스트
- 테스트 결과: **이번 갱신(2026-10-20)에서는 전체 테스트를 다시 집계하지 않았다.** 마지막 집계는 PR #114 머지 시점(2026-08-15)의 통합 main 737/737이다(직전 기준 710 대비 +27 — §2.30 게이트웨이 인가(+16)·§2.31 서브리소스 인가·CORS 수정(+5)·§2.32 빌드 base 흡수(+5)·§2.33 CDN beacon 차단(+1) 신설분). Flyway는 V1~V66 연속(`ls src/main/resources/db/migration | sort -V`, 2026-10-20 확인 — V66은 §4.36)
- 현재 공개 API: 136개(2026-11-30 재집계 — 코딩 에이전트 기본 스킬 `GET·PUT /agent/skills` +2 #725, §4.89. 나머지 +10 은 11-12 이후 이 줄에 반영되지 않았던 것). 그 전 124개(2026-11-12 — 내 기기 프리뷰 공유 +3 #652, §4.60). 그 전 121개(2026-11-09 재집계, 방식은 `api.md` §1과 동일 — 회원 탈퇴 +2 #613, 결과 승인 반영 범위 +1 #532). 직전 기록 94개(PR #104 시점) 이후의 증가분과 모듈별 내역은 `api.md` §1에 있다
- **운영 상태(2026-10-31): 서비스 일시 중단.** 2026-10-30 AWS 지원 종료로 FE 는 GitHub Pages 로 옮겼고(Dvely_FE #194) 백엔드는 어디에서도 서비스되지 않는다. `qeploy.com/api/v1/...` 는 Pages 의 HTML 404(쓰기는 405)라 이 문서의 "한 것" 은 **코드 기준**이며 지금 운영에서 동작하지 않는다. agent-tools 는 `status.json` 의 중단 안내를 오류로 보인다(#604). 경과와 다음 할 일은 `ROADMAP.md` 1절 2026-10-31 항목
- 단위 작업 백로그와 우선순위 SSOT는 `.notion/ROADMAP.md`이다. 이 문서는 기능별 완료 여부를, ROADMAP.md는 다음에 무엇을 어떤 순서로 할지를 다룬다.

이 문서는 항목을 세 종류로 구분한다.

- **한 것**: 현재 코드에서 핵심 동작이 실제로 이어지는 기능
- **해야 할 것**: PRD에 있으나 대응 구현이 없는 기능
- **수정해야 할 것**: 구현은 있으나 PRD와 다르거나 운영/보안상 보완이 필요한 기능

---

# 2. 한 것

## 2.1 인증과 사용자

- GitHub OAuth 로그인 URL/callback
- 사용자 생성/갱신
- 서비스 JWT와 Refresh Token rotation (토큰은 SHA-256 해시로만 저장, 회전은 조건부 UPDATE 로 원자적 — #506)
- 로그아웃과 Access Token blacklist
- GitHub App 설치 callback
- GitHub App User Token 저장과 재인증 URL
- 내 프로필 및 GitHub App 연결/만료 상태 조회
- 회원 탈퇴와 탈퇴 가능 여부 조회 — 사용자 AWS 에 자원이 남으면 409 와 목록, 없으면 런 취소·컨테이너 정리·데이터 삭제·토큰 폐기·감사 한 줄(#613, §4.52)
- GitHub token과 주요 secret의 AES-GCM 암호화 저장

## 2.2 프로젝트와 GitHub 저장소

- GitHub 저장소 없이 DRAFT 프로젝트 생성
- 프로젝트 생성은 프로젝트 행만 만든다 — 초기 CODE task 제출 경로는 제거됨(제출돼도 실행된 적이 없었다). 첫 코드는 사용자의 첫 요청 때 CODE Agent 가 만든다
- `startMode=template` 이면 `templateType` 을 템플릿 카탈로그와 대조한다(§4.22). 없는 ID 는 400
- 프로젝트와 저장소를 분리해 관리
- 새 GitHub 저장소 생성 후 연결
- 기존 GitHub 저장소 접근 확인 후 연결
- 접근 가능한 GitHub 저장소 목록 조회
- `preview` 브랜치 준비
- 프로젝트 목록 최신 수정순 조회
- 프로젝트 상세/이름 수정
- 프로젝트 soft delete
- 선택 시 연결 GitHub 저장소 포함 삭제
- 저장소 health와 최근 커밋 조회
- 프로젝트 Chat 승인 정책 조회/수정 (`settings/chat`)
- 프로젝트 Infrastructure(CloudConnection) 선택 조회/설정/해제 (`settings/infrastructure`)
- 프로젝트 Repository 설정 조회, GitHub 저장소 연결 해제 (`settings/repository`, `DELETE /repository`) — §2.17 참고

## 2.3 Chat 데이터

- 프로젝트별 대화 생성/조회
- 사용자 메시지 저장/조회, 저장 즉시 Decision Agent 실행 연결(2.4 참고)
- 첫 메시지 기반 대화 제목 자동 생성(80자 제한)
- 대화 soft delete와 계정 휴지통(7일 보관)
- 삭제 대화 복구
- 휴지통 대화 즉시 영구 삭제 API
- 매시간 주기(`ChatTrashCleanupScheduler`, 기본 3600000ms) 만료 대화 자동 영구 삭제
- 삭제 프로젝트의 동일 저장소 재연결 시 복구 대상 프로젝트 탐색
- 메시지 응답에 큐잉된 Agent task의 `taskId`(nullable) 노출 — §2.14 참고

## 2.4 AI Agent 기본 골격과 영속화

- Claude/OpenAI provider routing
- 자연어를 `CODE`, `DEPLOY`, `DOMAIN_BIND`, `CHAT` step으로 분류
- 여러 intent를 순서 있는 plan으로 생성
- 비동기 task 시작과 상태 polling, event polling/SSE
- 추가 입력이 필요한 task의 입력 대기/재개(blank/중복 입력 방어 포함)
- 기존 프로젝트 저장소 clone/pull
- `agent_runs`/`agent_run_events`에 task/plan/step/입력/retry/lease/이벤트 영속화
- DB claim과 worker lease/heartbeat로 다중 인스턴스 중복 실행 방지, 만료 lease `RETRY_WAIT` 복구
- Agent 제출 흐름을 `AgentFacade`로 분리해 conversation/approval 결과 유지(PR #33)
- 실패 task 수동 retry, task/Approval 동시 cancel
- CHAT step은 `ChatAgentService`가 실제 LLM 응답을 생성한다(더 이상 미구현이 아니다) — §2.14 참고

## 2.5 Docker Preview와 PreviewSession

- `node:20-alpine` container 생성
- LLM tool을 통한 파일 읽기/쓰기/command 실행
- npm 의존성 설치와 build
- `dist`, `build`, `out` 결과물 감지
- 정적 preview server 실행
- task마다 격리된 `preview_sessions`(container/port/TTL/access token) 영속화
- token 기반 backend gateway URL 응답, TTL 만료/명시적 종료 시 container 자동 제거
- 사용자 단위 `UserContainerRegistry` 제거, Docker 포트 바인딩 누락·컨테이너 제거 예외 흐름 보강(PR #33)
- 사용자 session container 종료 API
- 컨테이너 상태/로그 조회 API와 자원·권한 격리 정책(BI-194), `docker-java` 3.7.1 업그레이드 — §2.16 참고

## 2.6 Change와 build 실패 복구

- Code step 성공 시 `project_changes`에 task/preview session/summary/diff 저장
- 프로젝트 Change 목록/상세/diff 조회 API
- 배포 완료(workflow 성공 webhook) 시 Change를 `DEPLOYED`로 전환
- build 실패를 사용자용 설명, 로그 일부, 최선의 수정안으로 저장
- 기본 승인 정책에서는 복구용 CHANGE Approval 생성, 승인 후 자동 재build
- 승인 정책이 꺼진 프로젝트는 제한된 횟수 안에서 자동 retry
- **task 응답의 `retryable`·`pendingApprovalId` 정합(Issue #57, PR #65, 2026-07-19 병합)**: `GET /agent/tasks/{taskId}` 응답에 `pendingApprovalId`(nullable) 필드를 추가하고, `retryable`을 `POST /tasks/{taskId}/retry`가 실제로 검사하는 것과 **동일한 기준**("PENDING 승인이 하나도 없음 AND `attempt < maxAttempts`")으로 재정의했다. 이전에는 `retryable`이 `attempt < maxAttempts`만 보고 계산되어, `BuildFailureRecoveryService`가 만든 "자동 수정 및 재build" 승인이 아직 PENDING인 상태에서도 `retryable:true`를 반환해 FE가 `/retry`를 호출하면 항상 409가 나는 결함이 있었다(수동 재시도와 승인 기반 재실행이라는 두 경로가 응답에서 구분되지 않았음). `pendingApprovalId`가 채워져 있으면 그 승인을 먼저 `POST /approvals/{id}/approve`로 처리해야 하며(승인 자체가 재실행을 트리거), 승인 대기가 없을 때만 `/retry`를 사용한다

## 2.7 Approval

- `Approval` 모델과 조회/승인/거절 API
- `CHANGE`, `DEPLOYMENT`, `DOMAIN_BINDING`, `INFRA_OPERATION`, `RESULT` 승인 유형(RESULT는 Issue #56, §2.23 참고)
- 프로젝트별 승인 On/Off 정책(Chat Settings API, `resultApprovalRequired` 포함 5필드)과 연동
- 필요한 승인이 모두 완료된 뒤에만 Agent plan 실행, 거절 시 task `CANCELLED`
- 승인은 실행 **전** 계획을 승인하는 1단계(CHANGE/DEPLOYMENT/DOMAIN_BINDING/INFRA_OPERATION)와, 실행이 **끝난 뒤** 결과를 승인하는 2단계(RESULT)로 나뉜다 — 후자는 이미 실행된 CODE 결과를 main에 반영할지 결정하는 게이트다
- 승인 결정에는 비관적 잠금이 걸려 있다(U7 이후 공통)

## 2.8 GitHub Pages 배포

- `preview`와 `main` 비교
- PR 생성/조회와 merge
- main HEAD 순차 tag 생성
- framework/package manager/node version 감지
- GitHub Actions workflow 생성/갱신과 실행
- GitHub Pages 활성화/source 변경
- 배포 이력 저장, 요청 시 `PENDING` Job 선저장 후 202 응답, DB worker가 lease로 실행
- workflow run ID/correlation ID 기반 정확한 매칭과 상태 갱신
- 배포 상태/이력/로그 조회
- `workflow_run` webhook으로 LIVE/FAILED 갱신
- 특정 tag 배포와 과거 LIVE 버전 후보 조회

## 2.9 Webhook 완성

- `X-GitHub-Delivery` GUID PK 기반 중복 처리 방지, 서명 검증 후 큐 저장, 즉시 202 응답
- DB claim/lease, 만료 lease 복구로 다중 인스턴스 중복 실행 방지
- 실패 시 backoff 후 최대 5회 재시도, 상태/오류 기록(`PENDING/PROCESSING/RETRY_WAIT/COMPLETED/IGNORED/FAILED`)
- push(기본 브랜치/태그), pull_request(merge), installation(삭제/중단/복구) 반영

## 2.10 도메인

- 관리형 서브도메인 검색과 중복 확인
- Cloudflare CNAME 생성/삭제
- GitHub Pages custom domain 설정/해제
- 사용자 커스텀 도메인 연결
- A/CNAME DNS 가이드
- DNS와 Pages 설정 재검증
- 도메인 상태 저장, HTTPS 강제 적용/인증서 상태 조회
- 연결/해제 모두 Agent task 제출 + Domain Approval 정책 연동

## 2.11 CloudConnection

- AWS/GCP 연결 CRUD
- AWS Access Key/Role ARN 입력 모델. **임시 자격(`ASIA` 접두사)은 등록 시점에 거부한다**(#429 A안) — 세션 토큰은 만료되고 갱신되지 않아 연결이 검증을 통과한 뒤 조용히 죽는다. 장기 키(`AKIA`)에 붙은 `sessionToken` 도 거부한다(조용히 버리면 왜 안 쓰이는지 알 길이 없다)
- GCP Service Account Key/Email 입력 모델
- provider별 입력 형식 검증, 민감 credential 암호화 저장, secret 비노출 응답
- `cloud_connection_verification_jobs` 발급과 worker claim/lease 기반 비동기 실제 검증
- AWS STS `GetCallerIdentity`/`AssumeRole`, GCP OAuth/`projects.get`, IAM impersonation 실제 호출
- 실제 검증 성공 시에만 `CONNECTED`, `GET health`는 저장된 결과만 조회
- 프로젝트별 Infrastructure 설정에서 `CONNECTED` connection 선택/해제(연결 또는 프로젝트 삭제 시 자동 정리)
- **실제 AWS 작업이 자격 오류로 실패하면 연결 상태를 `INVALID_CREDENTIAL` 로 되돌린다**(`AwsCredentialFailureReporter`, #429). 전에는 검증을 사용자가 직접 누를 때만 상태가 갱신됐고, 저장된 임시 자격이 만료되면 연결이 영원히 "연결됨" 으로 남은 채 배포가 전부 403 으로 죽었다. 지금은 고아 스윕(CloudFront 1시간·EIP 1시간)이 자격 실패를 만나면 그 사실을 상태로 남긴다
  - 반영 대상은 **재시도로 풀리지 않는 것이 확실한 경우만** — `ExpiredToken`·`InvalidClientTokenId`·`SignatureDoesNotMatch` 등. 스로틀링·5xx·`AccessDenied`(= 권한 부족, 별개 문제)로는 바꾸지 않는다
  - **배포 경로에도 같은 보고가 걸려 있다** — `BackendDeployRunner`(사용자가 기다리는 자리)와 `ProvisionedServerStatusWorker`(프로비저닝 중 20초 주기). 배포 실패 분류에 `INVALID_CREDENTIAL` 이 생겨 FE 가 "권한 부족" 과 구분해 안내할 수 있다
  - 주기적 **재검증은 여전히 없다**. 자격이 상한 것을 알아채는 경로는 스윕(1시간)과 위 두 자리뿐이다 — 아무 작업도 하지 않는 연결은 다음 스윕까지 모른다

## 2.12 API/응답/브랜드 정합성

- 공통 `status/code/message/data` envelope 자동 변환, 공통 오류 계약 통일
- CORS origin을 `qeploy.cors` profile 환경설정으로 분리(dev/local 기본 제공, prod 환경변수 명시)
- Spring application name/Swagger/README/Agent prompt/commit 작성자를 Qeploy로 통일, `QEPLOY_AI_*` 우선 + 기존 `ANTHROPIC_API_KEY`/`OPENAI_API_KEY` fallback

## 2.13 FE 회귀 검증 및 결함 수정 — ROADMAP U1 (PR #38, 2026-07-17 병합)

- FE 정본(`/Users/otter/Dvely_FE_test`) 기준 회귀 검증: 테스트 143/143 기준선, 58개 엔드포인트 중 41개 실측(~71%). QA 리포트 `Dvely_springboot/.agent-team/11-qa/fe-regression-report.md`
- 경로 변수/쿼리 파라미터 타입 불일치 시 500 → 400 (`GlobalExceptionHandler`에 `MethodArgumentTypeMismatchException` 핸들러 + 로그 새니타이즈 + 회귀 테스트 3건, 최종 146/146)
- Chat `POST /conversations/{id}/messages` Swagger 설명을 실동작(Decision Agent 동기 실행·Agent task 큐잉 포함)에 맞게 정정 — 동작 변경 없음
- FE 측 정합화는 Dvely_FE_test PR #4로 병합(타입 보강, `API_TEST_FLOW.md` 휴지통 7일 정정)
- 이관: `MessageResponse.taskId` 노출 검토는 U2(`danto/agent-chat`)로 → §2.14에서 완료

## 2.14 Agent CHAT 스텝 + 메시지 taskId 노출 — ROADMAP U2 (PR #40, 2026-07-17 병합)

- `ChatAgentService` 신설: Decision Agent가 CHAT으로 분류한 대화형 요청에 LlmRouter 경유 실제 LLM 응답 생성. 대화 맥락 주입 시 재작성 instruction과 중복되는 최근 user 턴 제거 + Anthropic user-first 턴 계약 방어
- `AgentPlanExecutor.handleChat` null 스텁 해소 — 응답이 CodeResult.summary로 실행기 흐름에 탑승, 완료 시 assistant 메시지로 기록
- `MessageResponse`에 nullable `taskId` 추가(큐잉 성공 시 값·판단 실패 시 null·GET messages는 null) + Swagger를 폴링 안내로 갱신 — U1 D-DOC-1 이관분 해소
- FE 반영: Dvely_FE_test PR #5 (타입 + Agent task 폴링 자동 연동)
- 테스트 155/155 (ChatAgentServiceTest·ChatMapperTest 등 +9), 코드리뷰 APPROVE

## 2.15 Environment / Secrets 도메인 — ROADMAP U3 (Issue #41 / PR #44, 2026-07-18 병합)

- `environment` 도메인 신설(V22): `environment_variables`, `environment_variable_histories` 2개 테이블
- 엔드포인트 5개: `GET/POST /projects/{id}/environment-variables`(목록·생성), `PATCH/DELETE /projects/{id}/environment-variables/{variableId}`(수정·삭제), `GET /projects/{id}/environment-variables/history`(이력)
- 스코프는 `PREVIEW`/`PRODUCTION` 두 가지만 존재(설계상 `COMMON` 없음 — 두 환경 모두 필요하면 두 번 생성)
- 값은 `secret` 여부와 무관하게 전체 AES-256-GCM 암호화 저장(`env_value` 컬럼)
- `secret=true`인 변수는 목록/생성/수정 응답 어디에서도 평문이 노출되지 않는다(`value=null` 고정, `EnvironmentVariableQueryService.toResult`에서 `secret ? null : plaintext`로 마스킹)
- `secret`은 `true → false`로 되돌릴 수 없음(400)
- 변경 이력은 값 자체를 저장하지 않고 CREATED/UPDATED/DELETED 액션과 `valueChanged` 플래그만 append-only로 기록(secret 값을 이력에서 유추할 수 있는 경로 차단)
- 동일 (프로젝트, scope, key) 조합 중복 생성은 409
- `EnvironmentValueResolver`는 애플리케이션 내부 port로 존재하며 HTTP로 노출되지 않는다. 당시에는 Preview/Deployment 어디에도 연결되지 않았다 — **그 뒤 프리뷰·배포 주입 모두 완료됐다** — 프리뷰는 `PreviewEnvComposer`, 배포는 `BackendDeployRunner.assembleEnv`(§3.0 참고)
- 리뷰에서 확정된 5건 수정 완료(값 미저장 이력 설계로 secret 값 유추 경로 차단 포함)

## 2.16 Preview 운영 API + 컨테이너 격리 정책 — ROADMAP U4 (Issue #42 / PR #47, 2026-07-18 병합)

- `GET /preview-sessions/{sessionId}/status`: 컨테이너 실행 여부, OOM 여부, exit code, 시작/만료 시각, 리소스 사용량(메모리 사용량/한도/퍼센트, CPU 퍼센트)을 반환. 종료된 세션도 404가 아닌 200 + `containerRunning=false`로 응답. stats one-shot 샘플링 특성상 CPU 델타 계산에 ~1초가 필요해 이 API의 p95 지연은 약 1.5초(FE 폴링 주기 5초 이상 권장), stats 조회가 3초를 넘기면 `resources`만 null로 degrade
- `GET /preview-sessions/{sessionId}/logs`: 컨테이너 stdout/stderr를 타임스탬프 포함 텍스트로 반환. `tail` 기본 200, `[1, 2000]` 범위로 클램프(에러 아님). `sinceSeconds`는 "최근 N초" 상대값. 로그는 비영속(컨테이너 제거 시 소멸, 다운로드/스트리밍 미지원). 컨테이너가 이미 제거된 세션은 404가 아닌 `containerRunning=false, logText=""` 200 응답
- BI-194 컨테이너 격리 정책(`DockerContainerService`): 메모리 1GiB(`MEMORY_LIMIT_BYTES = 1<<30`) + swap도 동일 상한(추가 스왑 없음), CPU 1.0 vCPU(`NANO_CPUS = 1_000_000_000`), `pidsLimit` 256(fork bomb 방지), `capDrop(ALL)` 후 `capAdd(CHOWN, SETUID, SETGID)` 3개만 재부여(npm 라이프사이클 스크립트의 권한 강등/파일 소유권 변경용), `no-new-privileges` 보안 옵션, 전용 브리지 네트워크 `qeploy-preview`(`enable_icc=false`로 프리뷰 컨테이너 간 통신 차단). 네트워크가 기존에 이 옵션 없이 존재하면 경고 로그만 남기고 계속 진행(수동 재생성 필요)
- `docker-java` 3.3.6 → 3.7.1 업그레이드: 최신 Docker Engine의 capability 응답 역직렬화 결함을 해소하기 위함이며 버전 하한을 회귀 테스트로 고정. DB 스키마 변경 없음
- 리뷰 확정 결함 수정: 네트워크 존재 확인의 substring 매칭 오류(정확한 이름 매칭으로 수정), 상태/로그 조회 트랜잭션 분리, 로그 수집 안전화

## 2.17 Repository Settings — ROADMAP U5 (Issue #43 / PR #46, 2026-07-18 병합)

- `GET /projects/{id}/settings/repository`: 연결된 GitHub 저장소 정보와 `defaultBranch`를 조회. 저장소 미연결 프로젝트도 200 + `connected=false`로 응답. `defaultBranch`는 매 요청마다 GitHub에서 실시간 조회하므로 GitHub 왕복 지연(p95 약 500ms)이 추가되며, 조회 실패 시 null로 degrade
- `DELETE /projects/{id}/repository`: 프로젝트에서 GitHub 저장소 연결 정보만 제거(비파괴). GitHub 저장소·workflow·Pages는 삭제하지 않으며, 배포 이력/도메인 연결 등 다른 도메인 상태도 별도 정리하지 않는다(자연 단절). 해제 후 `POST /repository`로 동일하거나 다른 저장소를 다시 연결 가능
- V23: `projects.repository_connected_at` 컬럼 추가(연결 시각, 해제 시 NULL, 레거시 행은 백필 없이 NULL)
- 과거 알려진 한계였던 동시 쓰기 lost-update(webhook head-sync와의 경합)는 Issue #45(§2.20 참고)에서 `projects.version` + `@Version` 2겹 잠금으로 해소했다. 경합 시 `409`를 반환한다
- 리뷰 후속 반영: V23 마이그레이션 번호 재조정, 설정 매핑 테스트 실효화

## 2.18 배포 실패 복구 — ROADMAP U6 (Issue #48 / PR #50, 2026-07-18 병합)

- `deployment_failure_analyses` 테이블 신설(V24, 이력당 최대 1건)과 `deployment_histories.retried_from_history_id` 컬럼 추가
- `POST /deployments/{id}/failure-analysis`: FAILED 배포만 대상(아니면 409). 이미 저장된 분석이 있으면 다시 분석하지 않고 그대로 반환(멱등, 리뷰 확정으로 중복 호출 차단)
- 분석 로그는 GitHub Actions job/step 로그에서 최대 12,000자만 발췌하고, 시크릿으로 보이는 패턴은 정규식으로 레닥션(`***REDACTED***`)
- ⚠️ **LLM 경로는 2026-09-21 제거됐다(§4.32).** 지금은 룰 기반이 유일한 분석이고 `analysisSource`는 항상 `RULE_BASED`다. 아래 서술 중 LLM 호출·타임아웃·fallback 부분은 그 시점 이전의 기록이다
- `GET /deployments/{id}/failure-analysis`: 저장된 결과만 반환(부작용 없음). 분석 이력이 없으면 404
- `POST /deployments/{id}/retry`: FAILED 배포만 대상(아니면 409), `201` 응답. 원본과 동일한 `deployTargetType`(VERSION이면 동일 버전)으로 새 `DeploymentHistory`를 생성하고 `retriedFromHistoryId`로 원본과 연결한다. 원본 이력은 되돌리지 않고 감사 목적으로 보존
- 재시도는 직접 Deployment API와 동일하게 Approval 없이 즉시 큐잉된다(대칭적 동작, 의도적 설계)
- 리뷰에서 확정된 7건 수정 완료(분석 중복 호출 차단, 시크릿 레닥션, LLM timeout degrade 등)

운영 한계:

- 배포 취소 API와 동일 프로젝트 queue 직렬화는 아직 없다(§3.9 참고).

## 2.19 인프라 설정 저장 + INFRA_OPERATION Standalone 승인 — ROADMAP U7 (Issue #49 / PR #51, 2026-07-18 병합)

- `project_infrastructure_settings`(적용된 설정, PK=project_id), `project_infrastructure_setting_changes`(변경 이력 + 승인 대기) 테이블 신설(V25)
- 4개 provider-중립 enum: `deploymentArchitecture`(SERVER/CONTAINER/SERVERLESS), `computeTier`(MICRO/SMALL/MEDIUM/LARGE), `storageType`(NONE/OBJECT_STORAGE), `networkAccess`(PUBLIC/PRIVATE). 오토스케일링/로드밸런서/DB 설정(BI-125~127)은 `BACKLOG_STATUS.md` Removed 지침에 따라 이번 단위 범위에서 명시적으로 제외
- `GET /projects/{id}/settings/infrastructure/configuration`: CONNECTED 클라우드 연결이 없는 프로젝트도 200 + `configurable=false`로 응답
- `PUT /projects/{id}/settings/infrastructure/configuration`: CONNECTED 연결이 선택되어 있어야 함(아니면 409). Chat 설정의 `infraApprovalRequired`(기본 true)가 켜져 있으면 즉시 적용하지 않고 `INFRA_OPERATION` 승인을 생성하며 응답은 기존 값 유지 + `pendingChange`로 대기 건을 함께 반환. 꺼져 있으면 즉시 적용. 현재 값과 완전히 동일한 요청은 이력·승인 생성 없이 no-op으로 현재 상태만 반환. 프로젝트당 `PENDING_APPROVAL` 변경은 1건만 허용(이미 있으면 409)
- `GET /projects/{id}/settings/infrastructure/configuration/history`: `limit` 기본 50/최대 200, PENDING_APPROVAL·REJECTED를 포함한 모든 상태를 최신순으로 반환(감사 목적)
- `approvals.task_id`를 NULL 허용으로 변경해 **standalone 승인**(Agent task 없이 API 요청에서 직접 생성되는 승인, task_id=NULL)을 도입. `StandaloneApprovalHandler` SPI(`supports`/`onApproved`/`onRejected`)를 `ApprovalCommandService.approve/reject`의 기존 트랜잭션 경계 안에서 호출하도록 연결하고, `InfrastructureChangeApprovalHandler`가 INFRA_OPERATION 타입을 구현해 승인 시 설정 적용/거절 시 변경 폐기를 처리
- Approval 승인/거절 결정에 `@Lock(PESSIMISTIC_WRITE)` 비관적 잠금을 적용해 동시 승인 요청 경합을 방지
- 리뷰에서 확정된 7건 수정 완료(승인 결정 비관적 잠금, 저장 전 전제조건(CONNECTED 연결·PENDING 유무) 재검증, dispatch 테스트 보강 등)

운영 한계:

- 실제 AWS/GCP 프로비저닝(EPIC 15 Cloud-Ops)과는 아직 연결되어 있지 않다. 이 설정은 "적용을 원하는 desired state"를 저장할 뿐, 실제 클라우드 리소스를 바꾸지 않는다.
- tier-to-instance(예: MEDIUM ↔ AWS t3.medium/GCP e2-medium) 매핑은 아직 없다.

## 2.20 Project 동시 쓰기 lost-update 해소 (Issue #45, PR #52, 2026-07-18 병합)

- `projects.version` 컬럼 추가(V26)와 JPA `@Version`으로 낙관적 잠금을 도입하되, 방어를 2겹으로 겹쳤다:
  1. `@Transactional` 경로(`ProjectCommandService`, `WebhookEventHandler.handle`, `deploy()`): 같은 트랜잭션 안에서 처음 읽은 영속성 컨텍스트의 엔티티를 재사용하므로 Hibernate `@Version`의 flush 시점 `UPDATE ... WHERE version=?` 검사만으로 경합을 감지한다.
  2. 무tx 경로(`DeploymentCommandService.execute()`, 비동기 worker): 매 저장이 새 auto-commit 트랜잭션이라 `findById`가 항상 최신 행을 가져와 `@Version` 검사가 사실상 항상 통과해버린다. `ProjectRepositoryAdapter.save()`가 호출자가 들고 있던 `project.getVersion()`과 DB의 현재 `version`을 명시적으로 비교해 이 구멍을 막는다.
- 두 경로 모두 동일한 `ObjectOptimisticLockingFailureException`(OOLFE)을 던지도록 통일해 처리 코드가 하나로 수렴한다.
- `GlobalExceptionHandler`의 OOLFE 응답을 기존 `404` → `409`로 전환. 과거(U3 시점)엔 `@Version`이 없어 OOLFE의 사실상 유일한 발생 원인이 "동시 삭제"였으나, `@Version` 도입 이후로는 "행은 존재하며 버전이 경합했다"가 지배적 원인이 되어 404가 부정확해졌다. 삭제 경합도 클라이언트가 재조회하면 자연스럽게 404로 수렴하므로, 전 도메인 공용 핸들러이기 때문에 environment 등 다른 도메인의 "수정 중 동시 삭제" 응답도 함께 404→409로 바뀐다(재조회 흐름은 동일하게 유지).
- 경로별 정책:
  - 사용자 직접 요청 경로: `409`를 그대로 반환하고 클라이언트 재조회/재시도에 맡긴다.
  - 백그라운드 워커 경로(`DeploymentCommandService.handleExecutionFailure` 등): 새 재시도 장치를 만들지 않고 기존 배포 retry/backoff 머신에 그대로 편입시킨다.
  - Agent 경로(`DeployAgentService`): 버전 경합 시 인라인 1회 재시도(재조회 후 재저장) 후, 그래도 실패하면 기존 Agent task 실패 처리로 전파한다.
- `DeploymentCommandService.execute()`의 자기 유발(self-inflicted) 경합 제거: 기존에는 `execute()` 시작 시점에 읽은 오래된 `Project` 스냅샷으로 배포 상태를 저장했는데, 같은 메서드의 GitHub I/O(`ensureWorkflow`/`prepareRelease`가 유발하는 push)가 트리거한 webhook이 그 사이 먼저 버전을 갱신해버리는 통상적인(드물지 않은) 경합이 있었다. 저장 직전에 프로젝트를 다시 조회하도록 바꿔 경합 창을 "execute() 전체 GitHub I/O 구간"에서 "수 밀리초"로 축소했다.
- `ProjectRepositoryAdapter.save()`의 삭제 경합 재삽입 버그 봉합: 저장 대상 행이 동시에 삭제된 경우 과거에는 `orElseGet`이 이를 새 행으로 재삽입해 프로젝트가 중복 생성될 수 있었다. 이제는 다른 버전 경합과 동일하게 OOLFE를 던져 저장을 거부한다.
- 리뷰에서 확정된 결함 수정 완료(자기 유발 경합 제거, OOLFE 정책 완결 등)
- 테스트 366/366. 신규 공개 엔드포인트는 없다(내부 동시성 제어만 변경).

## 2.21 Cost & Budget (Issue #53, PR #58, 2026-07-18 병합)

- `project_budget_settings`(V27, 월 예산 금액+통화만 영속) 테이블 신설
- `GET/PUT/DELETE /projects/{id}/settings/cost-budget` 3개 엔드포인트
- 비용 추정은 저장하지 않고 매 요청마다 온더플라이로 계산한다(`InfrastructureCostEstimator`가 코드 상수 정적 가격표를 사용, 외부 API 호출 없음 — 실시간 클라우드 요금이 아니라 가정 기반 추정치임을 응답 설명에 명시)
- U7 `ProjectInfrastructureSetting`(architecture/tier/storage/network)과 선택된 CONNECTED CloudConnection의 provider를 읽어 계산. 인프라 미구성이거나 CONNECTED 연결이 없어도 `200` + `costAvailable=false`(추정 필드 null/빈 배열)로 응답
- 통화는 `USD` 고정
- `budgetStatus` 4상태: `NO_BUDGET`/`NOT_EVALUABLE`/`OVER_BUDGET`/`WITHIN_BUDGET`. 판정은 `BigDecimal.compareTo`(엄격한 `>`이어야 OVER_BUDGET, 같으면 WITHIN)로 비교하며 `equals`는 쓰지 않는다(스케일이 달라도 값이 같으면 동일하게 취급하기 위함)
- `PUT`은 upsert(멱등)이며, 인프라가 아직 구성되지 않은 프로젝트도 예산을 먼저 설정할 수 있다(design D5). 저장 직후 재계산된 비용/예산 상태를 `GET`과 동일한 shape로 함께 반환해 FE가 즉시 갱신할 수 있게 한다
- `DELETE`는 미설정 상태에서 호출해도 `204`(멱등)
- 오토스케일링/불필요 리소스 정리 등 고급 비용 최적화(BI-148~151)는 범위 밖(`BACKLOG_STATUS.md` Removed 참고)

## 2.22 Cloud Ops Agent (Issue #54, PR #59, 2026-07-18 병합)

- `AgentType.INFRA_OPERATE` 신설. 신규 HTTP 엔드포인트 없이 기존 Chat(`/conversations/{id}/messages`)과 Agent 직접 호출(`/agent/decision`) 흐름만으로 접근한다
- `InfraOpsAgentService`가 실행을 담당하며, 다루는 대상은 항상 `(projectId, ownerUserId)`로 DB에서 재조회한 결과다 — LLM이 넘겨주는 값은 `operation` 이름 문자열뿐이며, 리소스 식별자(컨테이너 ID, 배포 이력 ID 등)를 LLM에서 직접 받는 경로는 없다(프롬프트 인젝션 방어, design D3)
- `InfraOperation` 화이트리스트: `STATUS_CHECK`, `LOG_VIEW`, `FAILURE_ANALYSIS`, `RESTART`(이상 지원) / `RESOURCE_SCALING`, `AUTOSCALING_CHANGE`, `RESOURCE_CLEANUP`(미지원, BI-174/175/PRD §21.2 — 감지·설명만 하고 실행하지 않음)
- `STATUS_CHECK`: 배포/Preview/클라우드 연결/인프라 설정 4개 행을 고정 템플릿으로 응답(LLM이 요약하지 않음 — 환각된 "정상입니다" 방지). 각 행은 독립적으로 조회하며 한 항목이 실패해도 "확인 불가"로만 표시하고 나머지는 정상 응답(리뷰 후속 수정으로 확정)
- `STATUS_CHECK` 응답에는 항상 "저장된 인프라 설정의 실 클라우드 리소스는 아직 프로비저닝되지 않았습니다"라는 고정 문구가 포함된다 — 실제 프로비저닝된 서버가 없다는 사실을 숨기지 않는다
- `LOG_VIEW`: ACTIVE preview 컨테이너의 stdout/stderr를 tail 50줄/최대 2000자로 잘라 chat 말풍선에 맞게 축약(§2.16의 Preview 운영 API tail=200보다 훨씬 작음)
- `FAILURE_ANALYSIS`: U6의 `DeploymentFailureAnalysisService`를 그대로 재사용(로직 중복 없음)
- `RESTART`: 유일한 변경(mutating) 작업. 대상은 항상 DB에서 재조회한 **ACTIVE** preview 세션으로 한정되며, `serviceImpact=true`이므로 프로젝트 승인 정책이 켜져 있으면 `INFRA_OPERATION` Approval을 요구한다 — U7과 같은 `ApprovalType`을 재사용하지만 이 승인은 Agent task 흐름에서 생성되므로 `taskId`가 채워진 Agent 기반 승인이다(U7의 standalone과 출처가 다름)
- 지원되지 않는 작업(`RESOURCE_SCALING`/`AUTOSCALING_CHANGE`/`RESOURCE_CLEANUP`)은 승인을 만들지 않고 즉시 감지·설명 후 거부한다 — 실행 경로가 없는데 승인만 만드는 것은 "정직하지 않다"는 설계 원칙(design)
- `Approval` 생성 여부는 `InfraOperation.approvalRequired()`(지원되며 serviceImpact 또는 costImpact가 있는 작업만) 규칙 하나로 결정된다
- `@Transactional`이 아님(STATUS_CHECK/LOG_VIEW가 Docker+GitHub Actions I/O로 fan-out하므로 커넥션 풀 점유를 피함) — `PreviewContainerOpsService`/`DeploymentFailureAnalysisService`와 동일한 설계 선택

## 2.23 결과 승인 2단계 게이트 (Issue #56, PR #61, 2026-07-18 병합)

제품 모델(4단계): 컨테이너/preview 서버 → ①git preview 브랜치 → ②git main(**결과 승인**의 대상) → ③GitHub Pages 공개(**배포 승인**의 대상). git 반영(②)과 Pages 배포(③)는 서로 다른 단계이며, main에 merge되어도 라이브 사이트는 자동으로 바뀌지 않는다(Pages는 별도 workflow 산출물을 서빙).

- V28: `project_approval_policies.result_approval_required`(기본 `true`) + `project_changes`에 `approval_id`/`pr_number`/`merge_commit_sha`/`merged_at` 컬럼 추가
- `ApprovalType.RESULT` 신설 — 다른 4개 타입(CHANGE/DEPLOYMENT/DOMAIN_BINDING/INFRA_OPERATION)은 모두 "실행 전 계획"을 승인하지만, RESULT는 유일하게 "이미 실행된 결과"를 승인한다
- `ResultApprovalGate`(agent 도메인): plan의 **마지막 CODE step**이 끝난 직후 1회만 평가한다. 발동 조건: 프로젝트가 GitHub 저장소에 BOUND && `resultApprovalRequired` 정책이 켜져 있음. 신규/미연결 프로젝트(BOUND 아님)는 게이트 대상에서 제외되어 기존 DEPLOY step 흐름 그대로 첫 배포를 진행한다(반영할 저장소가 아직 없으므로)
- 게이트 발동 시: `PreviewBranchPushService`(DeployAgentService와 공유하는 신규 서비스)로 CODE 결과를 preview 브랜치에 push → task를 새 상태 `WAITING_RESULT_APPROVAL`로 전환(`TaskStore.RUNNABLE_STATUSES` 밖이라 워커가 절대 claim할 수 없음, 오직 사람의 승인/거절/취소로만 벗어남) → `RESULT` Approval 생성 → "미리보기와 변경 내역을 확인해 주세요" assistant 메시지 발송
- 여러 CODE step이 있는 plan(예: build 실패 후 재시도)도 RESULT 승인은 1번만 열린다 — 마지막 CODE step 완료 시점까지의 누적 결과 전체를 대상으로 한다
- 승인(`ApprovalCommandService.approve`, RESULT 분기) → `ResultApprovalService.reflect`(같은 트랜잭션 안): `preview`에 main 대비 새 커밋이 있으면 PR 생성+merge, 없으면(멱등 재시도·순수 no-op) main HEAD SHA만 기록 → `Change`를 `MERGED`로 전환(`approvalId`/`prNumber`/`mergeCommitSha`/`mergedAt` 기록) → `AgentOrchestrator.resumeAfterResult`로 task를 이어서 진행(남은 step이 있으면 계속, 없으면 DONE)
- 거절 → `Change`를 `REJECTED`로 전환(merge 없음), task는 `CANCELLED`. 거절된 커밋은 preview 브랜치에서 지우지 않고 그대로 남긴다(**누적 시맨틱**) — 다음 작업은 그 위에 이어서 커밋되고, 다음 RESULT 승인은 "그 시점 preview 브랜치 전체 상태"를 main에 반영한다(거절분이 자동으로 함께 포함될 수 있음, 사용자가 되돌리는 수정을 다시 요청하지 않는 한)
- `ChangeStatus`에 `MERGED`/`REJECTED` 2종 추가(기존 `PREVIEW_READY`/`DEPLOYED`에 더해)
- 직접 Deployment API(`DeploymentCommandService.prepareRelease`)의 자동 merge 규칙 변경: `resultApprovalRequired` 정책이 켜져 있으면, 프로젝트가 "한 번도 배포된 적 없고(`currentVersion == null`) RESULT 게이트를 거친 적도 없는" 경우에만 예외적으로 자동 merge를 허용한다(신규 프로젝트 첫 배포용 예외 — D9 게이트가 아직 적용된 적 없는 프로젝트의 초기 공개까지 막으면 안 되므로). 그 외에는 merge 권한이 RESULT 승인으로 완전히 이관되어, 직접 배포 요청은 **main의 현재 상태만 공개**할 뿐 preview를 끌어오지 않는다. 정책이 꺼져 있으면 기존 동작(배포 시 자동 merge) 유지 — 회귀 없음
- `hasResultGateHistory`(project가 REJECTED 또는 MERGED Change를 하나라도 가졌는지)로 "한 번도 게이트를 거치지 않은 신규 프로젝트"인지 정확히 판별한다 — 이 값이 없으면 사용자가 명시적으로 거절한 내용을 직접 배포가 실수로 merge할 위험이 있었음(리뷰에서 확정된 결함, BLOCKING-1)
- 프로젝트 Chat 설정(`GET/PATCH .../settings/chat`) 응답에 `resultApprovalRequired` 필드 추가(4필드 → 5필드). `PATCH`에서는 이 필드만 예외적으로 nullable(null이면 현재 값 유지, 나머지 4필드는 여전히 필수)
- 리뷰에서 확정된 결함 수정(PR #61 후속 커밋): 거절된 변경이 다음 배포 시 자동 merge로 우회되지 않도록 차단, 취소된 task의 게이트 상태 복구, 게이트 진입 직전 취소 여부 재확인(느린 preview push 직전 두 번째 취소 체크), merge의 비가역성을 고려한 상태 전이 순서 재조정(승인 상태 저장 → merge 실행 → task 재개, 이 순서가 뒤바뀌면 merge 실패 시에도 승인이 이미 확정된 것처럼 보일 위험)
- **신규 HTTP 엔드포인트 없음.** 기존 `POST/GET /agent/tasks/{taskId}`(상태에 `WAITING_RESULT_APPROVAL` 추가), `GET/POST /approvals/...`(타입에 `RESULT` 추가), `GET .../changes`(`MERGED`/`REJECTED` 상태와 병합 메타데이터 추가) 위에서 동작한다
- **PRD 정합화**: 이 기능은 사용자 확정 의도에 따라 PRD §15.2 문구도 함께 개정했다("배포 요청 시점에 merge" → "결과 승인 시점에 merge"). §15.2 외 PRD는 정본으로 유지된다

## 2.24 오케스트레이션 동시성/복구 하드닝 (Issue #55, PR #63, 2026-07-18 병합)

Approval/Change/PreviewSession 등 승인 파이프라인이 커지면서 드러난 감사(orchestration-audit) 결함을 구조적으로 해소했다. DDL 변경 없음, 신규 HTTP 엔드포인트 없음.

- **D1 write-skew 고착 해소(ADR-Y1, 락 계층 통일)**: 같은 task의 승인 2건이 동시에 결정되면(예: 두 명이 거의 동시에 승인 클릭) 각자 "다른 승인은 아직 PENDING"으로 잘못 판단해 실행을 트리거하지 못하고 task가 `WAITING_APPROVAL`에 영원히 멈추는 write-skew 버그가 있었다. `ApprovalCommandService.approve/reject`가 이제 **항상 먼저 `taskStore.lockTask`로 해당 task 행을 선점(비관적 잠금)한 뒤에** 그 task에 속한 승인들을 잠금 상태로 재조회한다 — task 단위 mutex가 같은 task의 모든 승인 결정을 완전히 직렬화하므로, 두 결정이 동시에 "형제 승인이 아직 PENDING"이라고 착각할 여지가 구조적으로 사라진다. 결과 승인(#56)·인프라 설정 standalone 승인(#62 B3)도 같은 락 순서를 따르도록 통일했다.
- **D1 복구(방어 심층화)**: `StuckApprovalSweeper`가 기본 60초 주기(`qeploy.agent.approval.sweep-interval-ms`, 환경변수 `QEPLOY_AGENT_APPROVAL_SWEEP_INTERVAL_MS`)로 "모든 승인이 이미 APPROVED인데 여전히 WAITING_APPROVAL인 task"를 찾아 `AgentOrchestrator.recoverStuckApprovedTask`로 재검증·복구한다. ADR-Y1 이후에는 이 상태가 새로 발생할 수 없으므로, 정상 운영에서는 매 스윕마다 후보가 0건이어야 한다 — 이 스윕은 (a) 배포 이전에 이미 고착돼 있던 것을 1회성으로 배출하고 (b) 향후 회귀가 재도입될 경우의 영구 안전망 역할만 한다.
- **D2 RUNNING 좀비 해소**: worker가 task를 claim했지만 실행자 풀이 포화 상태라 dispatch가 거부되면, 그 task를 `RETRY_WAIT`로 되돌린다. `AgentExecutionRegistry`(JVM 로컬, 실행자에 실제로 제출한 taskId만 등록)를 도입해 heartbeat 갱신 대상을 "이 worker가 실제로 실행 중인 task"로만 한정한다 — 이전에는 claim된 모든 task의 lease를 갱신해, 실행자 큐에 갇혀 실제로는 돌고 있지 않은 task도 계속 살아있는 것처럼 보여 `recoverExpiredLeases`가 만료 lease를 절대 회수하지 못하는(중복 실행 위험) 버그가 있었다. 등록은 실행자 제출 **직전**에 이루어져(실행 스레드 시작 시점이 아님) 큐 대기 구간도 보호한다.
- **부수 수정**: 거절 시 같은 task의 형제 `PENDING` 승인도 함께 `CANCELLED`로 전환(이전에는 거절만 취소되고 형제는 방치되는 비대칭이 있었음, 감사 G6). Build 실패 복구의 dedupe 요약 조회 로직 병합.
- 신규 통합 테스트(`OrchestrationConcurrencyIntegrationTest`, `ResultApprovalCancelRaceIntegrationTest`)로 동시 승인 결정·취소 경합 시나리오를 재현/검증.

## 2.25 감사 로그(Audit Log) 도메인 신설 (Issue #74, PR #75, 2026-07-25 병합)

BACKLOG EPIC 17 잔여(BI-188~192) 완료. `audit` 도메인 4계층 신설(V30, `audit_logs` 테이블 1개, 기존 테이블 무변경) + 서비스 10곳에 기록 훅 삽입. 설계서 `.agent-team/04-architecture/ad-audit-log-design.md`, 구현 노트 `.agent-team/08-impl-notes/backend.md` §26~27, 리뷰 `.agent-team/10-review/ad-audit-review.md`(Thomas, **APPROVE**, Blocking/High 0건) 참고.

- **모델(BI-188)**: `audit_logs`(V30) — `category`(GITHUB/DEPLOYMENT/DOMAIN/INFRA) · `action`(16종 고정 카탈로그, `AuditAction`) · `outcome`(SUCCEEDED/FAILED) · `actor_type`(USER/AGENT/SYSTEM) · `actor_user_id`/`project_id`/`resource_type`/`resource_id`/`task_id`/`approval_id`(전부 nullable, **FK 0개** — 삭제된 리소스에도 감사 행이 생존하고, 락 계층(#55 ADR-Y1)의 완전한 리프가 되도록 하는 의도적 설계) · `detail`(호출부 화이트리스트 조립, 최대 1000자) · `error_summary`(레닥션+500자 절단) · `created_at`. 인덱스 3개(`project_id[,category], id desc` 조회용 2개 + `created_at` retention 삭제용 1개).
- **기록 지점(BI-189~192, 훅 12곳·서비스 10개)**: 기존 이력 테이블(`deployment_histories` 등)을 대체하지 않고 횡단 보완한다 — "누가·무엇을·무엇에·언제·어떤 결과로"만 담고 도메인 상세는 `resource_id`로 참조만 한다.

  | 카테고리 | 기록 지점(서비스) | 액션 |
  |---|---|---|
  | GITHUB | `ProjectCommandService`(레포 생성/연결/해제/삭제) · `DeployAgentService`(Agent preview push) · `ResultApprovalGate`(게이트 preview push) · `ResultApprovalService`(RESULT 승인 집행 merge) | `REPOSITORY_CREATED/CONNECTED/DISCONNECTED/DELETED`, `PREVIEW_BRANCH_PUSHED`, `RESULT_MERGED` |
  | DEPLOYMENT | `DeploymentCommandService`(요청/재시도 큐잉, 워커 실패 확정) · `WebhookEventHandler`(workflow 성공/실패 확정) | `DEPLOYMENT_REQUESTED/RETRY_REQUESTED/SUCCEEDED/FAILED` |
  | DOMAIN | `DomainBindingCommandService`(연결/해제) | `DOMAIN_BOUND/DELETED` |
  | INFRA | `InfraOpsAgentService`(Cloud Ops RESTART, 실패도 기록) · `ProjectInfrastructureConfigurationService`(즉시 적용/승인 요청) · `InfrastructureChangeApprovalHandler`(승인/거절 집행) | `PREVIEW_RESTARTED`, `INFRA_CONFIG_CHANGE_REQUESTED/APPLIED/REJECTED` |

  읽기 작업·폴링·비터미널 실패(RETRY_WAIT 등)·승인 결정 자체(`approvals`가 정본)·환경변수 변경(U3 자체 이력으로 충분)은 의도적으로 기록하지 않는다(카탈로그는 닫힌 경계 — 확장은 코드 리뷰를 거친 카탈로그 개정으로만).
- **기록 메커니즘·비차단 계약(설계 ADR-A2)**: `AuditRecorder.record(event)`(공개 API 1개) → `AuditLogWriter.write`(`@Transactional(REQUIRES_NEW)`, 이 메서드는 SELECT 0회·INSERT 1회만 수행) 순서의 2-빈 구조. `AuditRecorder`가 `writer.write()` 호출을 try/catch로 감싸 **REQUIRES_NEW 커밋 실패까지 포함해 삼키고** `AUDIT_FALLBACK` 로그로 폴백한다 — 감사 기록 실패가 원래 요청(레포 연결, 배포, 도메인 연결 등)을 절대 실패시키지 않는다. 리뷰가 `REQUIRES_NEW→REQUIRED` 뮤테이션 실험으로 "외부 tx 롤백에도 감사 행 생존" 계약이 실제로 이 설정에 의존함을 직접 검증했다(원본 3 tests 0 failed → 뮤테이션 1 failed, 정확히 그 계약을 검증하는 테스트만 빨갛게 됨).
- **락 계층 정합(#55 ADR-Y1)**: `audit_logs`는 FK 0개 + `AuditLogWriter.write`가 SELECT 없이 INSERT 1회만 수행해 락 계층의 리프다. `git diff main..danto/audit-log`로 `approval/**`·`agent/infrastructure/store/**`(TaskStore)·오케스트레이터 락 경로 변경 0줄을 리뷰가 직접 확인했다. task 락 보유 중 호출되는 훅은 `ResultApprovalService.reflect`(RESULT 승인 집행) 1곳뿐이며, 추가 락 보유 시간은 INSERT 1회 왕복(≈1ms) 수준이라 기존 상한(reflect p95 <10s)에 무시 가능하다.
- **민감정보 정책**: `detail`은 호출부가 조립한 화이트리스트 텍스트만(자유 입력·외부 응답 원문 이어붙이기 금지). `error_summary`는 저장 계층(`AuditLog.from`)에서 **무조건** `common/security/SecretRedactor.redact()`(U6 `DeploymentFailureAnalysisService`의 `SECRET_PATTERN`을 이관해 공용화, GitHub PAT·AWS AKIA/ASIA·Slack xox·JWT eyJ·Bearer) + 500자 절단을 거친다. 토큰/시크릿/환경변수 값/로그·webhook payload 원문은 절대 저장하지 않는다.
- **조회 API(설계 §6, 리드 확정)**: `GET /api/v1/projects/{projectId}/audit-logs` 1개 신설(공개 API 90→91, `api.md` §15 참고) — 소유자 404, `category`/`limit`(기본 50/최대 200) 필터, `audit_log_id desc` 고정, offset 페이징 없음. 신규 `ErrorCode` 없음.
- **retention(설계 ADR-A7, 제안값)**: `AuditLogRetentionScheduler`가 `qeploy.audit.retention-days`(기본 180일) 이전 행을 `qeploy.audit.retention-sweep-interval-ms`(기본 3600000ms=1시간) 주기로 500행씩 반복 삭제. `AuditLogRepositoryAdapter.deleteBatch`에 설계서에 없던 `@Transactional`을 실 DB 테스트로 보완(Spring Data 커스텀 `@Modifying` 쿼리는 `@Scheduled` 메서드 자체엔 암묵적 트랜잭션이 없어 최초 구현이 매번 실패했던 지점).
- **BI-195(권한 최소화) 분할**: 이번 단위는 ①감사 로그 접근 최소화(소유자 404, 관리자/전체 조회 표면 없음) ②감사 데이터 최소화(레닥션·화이트리스트) ③권한 사용의 가시화(카탈로그 16종이 PRD §11.4가 열거한 GitHub 권한 사용 작업과 파괴적 작업을 사후 열람 가능하게 함)까지만 **부분 완료**했다. GitHub App 설치 권한 재검토·G5(컨테이너 `/tmp/.git-credentials` 평문 개선)는 보안 성격의 별도 후속으로 분리되어 아직 이슈 미신설이다(`ROADMAP.md` "이후 백로그" 참고).
- **리뷰 후속 정리(PR #75, 7840821)**: Thomas 리뷰의 Medium 1건(`AUDIT_FALLBACK` 폴백 로그에 `errorSummary`가 빠져 있던 결함 — 감사 자체가 실패했을 때 원인을 알 수 있는 유일한 경로였던 만큼 우선 수정, 로그 노출 전 레닥션 적용)과 Low 3건(주석의 존재하지 않는 줄 번호/테스트클래스 참조 정정, `AuditLog`의 restore 생성자를 `private`+`restore()` 팩토리로 강화)을 커밋 1개로 정리. 641/641.
- **설계서와 다르게 구현한 지점(보수적 선택, 구현 노트 §26.2)**: H4(`DeployAgentService`)는 3개 push 분기 각각이 아니라 공통 `if (sourceChanged)` 합류 지점 1곳에서 기록(분기당 1회 보장은 동일). H10(`DomainBindingCommandService.bindDomain`)도 두 사설 메서드 내부가 아니라 공개 메서드 1곳에서 기록. `AuditLogRetentionScheduler`/어댑터에 설계서에 없던 `@Transactional` 보완. H9는 `isLatestProjectDeployment` 가드와 무관하게 감사 기록을 독립시킴.
- **테스트**: `./gradlew test` → **641 tests, 0 failures**(기존 594 + 신규 47). Flyway V1~V30 연속.

## 2.26 Preview 컨테이너 호스트 포트 외부 노출 차단 (Issue #76, BI-081/G1, PR #78, 2026-07-25 병합)

BACKLOG BI-081(외부 공개 URL 차단) 중 G1 — 컨테이너 호스트 포트가 게이트웨이·accessToken·Spring Security를 전부 우회해 외부에 직접 노출되던 결함을 해소했다. §2.16 BI-194(컨테이너 간 격리) 정책과 같은 계열이며, BI-194가 컨테이너↔컨테이너 통신을 막는 것과 달리 이번 단위는 호스트→외부 방향의 노출을 막는다. DDL 변경 없음, 신규 엔드포인트·프로퍼티 없음.

- 결함: `DockerContainerService`가 호스트 포트를 `Ports.Binding.bindPort(0)`(HostIp 미지정)으로 바인딩해, Docker가 이를 `0.0.0.0` + IPv6 `::` 전체 인터페이스에 퍼블리시했다. 게이트웨이(`/api/v1/previews/{sessionId}/{accessToken}/**`)를 거치지 않고 호스트의 동적 포트에 직접 접속하면 인증 로직이 없는 컨테이너 내부 정적 서버(`npx serve`)에 그대로 도달할 수 있었다(감사 `.agent-team/01-reverse/preview-exposure-audit.md` G1).
- 수정: 바인딩을 `Ports.Binding.bindIpAndPort("127.0.0.1", 0)`으로 전환해 HostIp를 loopback으로 명시(포트는 여전히 0=동적 할당). 컨테이너 내부 포트(3000)와 포트 퍼블리시 자체는 유지 — `PreviewGatewayService`가 이미 `127.0.0.1:hostPort`로만 프록시하므로 정상 경로(게이트웨이 접근)는 무영향.
- 범위: G1(컨테이너 포트 노출)만. 게이트웨이가 accessToken 일치 검사 하나로만 인가하고 세션 소유권·JWT를 검증하지 않는 **G2**, accessToken 회전·폐기가 없어 유출 시 TTL 동안(접근할 때마다 touch로 연장) 재사용 가능한 **G4**는 **Issue #77**로 분리해 당시에는 미착수로 남겼다 — 무헤더 accessToken이 iframe 임베딩을 위한 의도된 설계라 수정 시 FE 조율이 필요했다. **그 뒤 #77 은 완료·종료됐다**(소유권 쿠키 G2 + accessToken 회전 G4, §2.30).
- 검증: 실 Docker 통합 테스트 2건(최초 생성 시 단일 loopback 바인딩 / restart로 포트가 재할당된 뒤에도 loopback 유지 + 포트 변경 자체를 단언) + mock 단위 테스트 1건 신설. 리뷰(Thomas, **APPROVE** — `.agent-team/10-review/ae-preview-exposure-review.md`)가 뮤테이션 실험(수정을 되돌려 신규 테스트 3건 모두 red 확인)과 별도 실 Docker 재현(loopback 접속 성공/호스트 LAN IP 접속 거부, `docker exec` 경유 npm install 등 아웃바운드·bridge egress NAT 무영향)으로 회귀 가드 실효성과 정상 경로 무회귀를 재확인.
- 운영 전제: 게이트웨이(Spring)와 Docker 데몬이 **동일 호스트**여야 한다는 기존 전제(`PreviewGatewayService`가 이미 `127.0.0.1`로 프록시)를 이번 변경이 코드로 명시적으로 강제하게 되었다(신규 제약 아님). 멀티호스트/원격 Docker로 전환할 경우 이 loopback 바인딩과 게이트웨이 프록시 대상을 함께 재검토해야 한다.
- 테스트: **644 tests, 0 failures**(기존 641 + 신규 3). Flyway V1~V30 연속(스키마 변경 없음).

운영 한계:

- ~~G2(게이트웨이 소유권·JWT 미검증 + `permitAll`)·G4(accessToken 회전·폐기 없음)~~ → **Issue #77 로 완료·종료**(§2.30). 이 절이 쓰인 시점의 한계이고 지금은 해소됐다.

---

## 2.27 프로젝트 단위 프리뷰 — 작업 지시 없이 현재 상태 보기 (Issue #94, PR #92, 2026-08-14 병합)

프리뷰 세션을 만들 수 있는 주체가 Agent CODE 스텝뿐이라(`PreviewSessionService#acquire(taskId)`의 유일한 호출처), 프로젝트에 진입하거나 저장소를 막 연결한 시점에는 볼 수 있는 화면이 없었다. 배포 전에 "지금 이 프로젝트가 어떻게 보이는지"를 확인할 경로를 열었다.

- 엔드포인트 2개: `GET /projects/{id}/preview-session`(있으면 200, 없으면 204), `POST /projects/{id}/preview-session`(살아 있는 세션에 붙으면 200, 새로 준비 시작하면 202, 저장소 미연결이면 409). 컨테이너를 새로 띄우는 비용 때문에 생성은 사용자의 명시적 행동(버튼)에만 묶여 있다.
- 세션 종류 구분은 `task_id` NULL 여부다(V31: `task_id` NOT NULL → NULL 허용, FK 유지). NULL이면 프로젝트에 매달린 "현재 상태" 프리뷰, 값이 있으면 그 작업이 만든 결과 프리뷰이며, 조회는 둘 중 가장 최근에 접근된 하나를 돌려준다 — 작업 이후에는 자연스럽게 그 결과가 보인다.
- 준비 절차(clone → npm install → build → serve)를 `PreviewWorkspaceService`로 분리해 CODE 스텝과 공유한다. 각자 들고 있으면 한쪽만 고쳐졌을 때 두 프리뷰가 서로 다른 브랜치·디렉터리를 서빙하게 된다.
- 준비는 수 분이 걸려 `previewExecutor`(core 2 / max 3)에서 비동기로 돈다. 이를 위해 세션 상태에 `PROVISIONING`·`FAILED`를 추가했고, 실패 사유는 빌드 로그 꼬리와 함께 `failure_reason`(V31)에 남긴다 — 실패한 컨테이너는 즉시 제거되어 `/logs`로는 원인을 볼 수 없기 때문이다. 준비 중 앱이 재시작되어 남은 세션은 만료 청소기가 `FAILED`로 회수한다.
- 조회는 ACTIVE 행이어도 컨테이너 생존(`inspect` 1회)을 확인한 뒤에만 URL을 준다. 세션 행은 컨테이너보다 오래 살 수 있어(데몬 재시작 등) 행만 보고 답하면 FE가 죽은 주소를 iframe에 걸고 502를 본다.
- 동시 요청(버튼 더블클릭)은 잠금 대신 저장 후 중재로 푼다: 준비 중인 세션 중 가장 먼저 만들어진 하나만 남고 진 요청은 컨테이너를 즉시 반납한다.
- 테스트: **700 tests, 0 failures**. Flyway V1~V31 연속(V31 신설).

운영 한계:

- 이미 서빙 중인 세션은 갱신하지 않는다. 외부에서 repo에 push한 뒤라면 붙은 프리뷰가 구버전일 수 있고, 현재는 `DELETE /preview-sessions/{id}` 후 재요청으로 해결한다(`?refresh=true`는 미착수).
- 프로젝트 프리뷰와 작업 프리뷰가 동시에 떠 있을 수 있다(각 1 GiB · 1 vCPU). TTL 30분과 접근 시 연장 규칙은 기존과 동일하다.
- 감사 로그(`AuditAction`)에는 남기지 않는다 — 카탈로그가 설계 차원에서만 개정하는 닫힌 목록이다(§2.25).

---

## 2.28 배포 환경 프리뷰 주소 오리진·실행 환경 오류 보정 (Issue #95, PR #96, 2026-08-15 병합)

§2.27을 실제 배포 환경에서 쓰자 두 가지가 드러났다. 운영은 프리뷰 생성이 `500 서버 내부 오류`로 끝났고, 개발 서버는 성공했지만 `previewUrl`이 `http://localhost:8080/...`이라 브라우저가 연결을 거부했다. 스키마 변경 없음, 신규 엔드포인트 없음.

- 주소 원인: `qeploy.preview.gateway-base-url`의 기본값이 로컬 주소인데 `QEPLOY_PREVIEW_GATEWAY_BASE_URL`이 dev/prod yml과 `ecosystem.config.js.example` 어디에도 없었다. 이 값은 틀려도 API가 200을 주므로 잘못된 주소가 조용히 발급됐고, Agent 작업이 만드는 `previewUrl`도 같은 문제를 갖고 있었다.
- `PreviewGatewayUrlResolver` 신설: 설정값 → CORS 허용 오리진 → 로컬 기본값 순으로 기준 오리진을 정하고 결정 근거를 기동 로그에 남긴다. CORS를 두 번째 후보로 쓰는 근거는 FE와 API가 같은 오리진을 쓴다는 점과, FE가 API를 호출하고 있다는 사실 자체가 그 값이 맞다는 증거라는 점이다 — 서버에 환경변수를 추가하지 않아도 열리는 주소가 나온다. 로컬은 FE(5173)와 API(8080) 오리진이 달라 루프백은 후보에서 제외한다.
- 운영 프로파일 기준 오리진을 `https://qeploy.com`으로 명시하고 `ecosystem.config.js.example`에 키를 추가했다. `previewUrl` 생성은 작업 프리뷰·프로젝트 프리뷰가 같은 리졸버를 쓰도록 한 곳으로 모았다.
- 500 원인: Docker다. `DockerContainerService`가 첫 컨테이너 요청까지 연결을 미루므로 미설치·소켓 권한 없음 상태로도 앱이 정상 기동하고(`deploy/README.md` §4의 기존 경고), 컨테이너를 띄우는 순간 처음 실패한 예외가 catch-all 500으로 뭉개져 원인이 사라졌다.
- `PreviewEnvironmentUnavailableException` → **503 `PREVIEW_ENVIRONMENT_UNAVAILABLE`**로 갈라내 원인 메시지를 응답에 싣고, `PreviewEnvironmentHealthLogger`가 기동 직후 데몬 핑을 한 번 넣어 설치·권한 명령이 담긴 경고를 남긴다. 서버에 붙어 `docker ps`를 치는 확인을 앱이 대신하게 하는 것이 목적이다.
- 테스트: **707 tests, 0 failures**(기존 700 + 신규 7). 스키마 변경 없음(Flyway V1~V31 유지).

운영 한계:

- 이 단위는 500의 **원인을 드러낼 뿐 원인을 없애지는 못한다.** 운영 서버에 Docker가 없거나 앱 계정이 `/var/run/docker.sock`에 접근하지 못하는 상태라면 `deploy/README.md` §4의 설치·권한 절차가 필요하며, 이는 코드가 아닌 운영 조치다.

---

## 2.29 프리뷰 문서의 오리진 격리 (Issue #102, PR #103, 2026-08-15 병합)

프리뷰 문서가 서비스 본체와 같은 오리진(`https://qeploy.com/api/v1/previews/...`)에서 실행되고 있었다. FE(`Dvely_FE` `dcef18f` 실측)는 이 문서를 `sandbox` 속성 없는 iframe으로 띄우고 서비스 JWT를 `localStorage`에 두며, 게이트웨이 응답에도 격리 헤더가 없었다. 그 조합에서 프리뷰로 서빙되는 사용자·Agent 작성 코드가 `parent.localStorage.getItem('accessToken')` 한 줄로 부모 창의 토큰을 읽어갈 수 있었다 — #77의 G2(URL을 아는 자 = 접근 허가)보다 심각하며, URL 유출조차 필요 없다.

- 프록시 응답에 `Content-Security-Policy: sandbox allow-scripts allow-forms allow-popups allow-modals; frame-ancestors 'self'` 추가. `allow-same-origin`을 넣지 않아 문서가 불투명 오리진을 갖게 되는 것이 핵심이며, 이 조건을 회귀 테스트로 고정했다.
- HTML뿐 아니라 모든 프록시 응답에 적용한다 — 프리뷰 앱이 자기 JS를 어떤 Content-Type으로 내보내든 실행 컨텍스트는 같아야 한다.
- 서버 헤더만으로 닫히므로 FE 배포를 기다리지 않는다. FE는 iframe `sandbox` 속성을 따로 걸 필요가 없다.
- 테스트: **710 tests, 0 failures**(기존 707 + 신규 3). 스키마 변경 없음.

운영 한계:

- 불투명 오리진이므로 **프리뷰 앱 자신의** `localStorage`·쿠키도 동작하지 않는다. 정적 빌드 미리보기 용도에서는 수용 가능한 대가로 판단했고, 그 기능이 필요해지면 프리뷰 전용 오리진 분리가 정답이다.
- 이 단위는 **격리**만 다룬다. 게이트웨이 인가(#77 G2)와 accessToken 회전(#77 G4)은 여전히 열려 있다.

---

## 2.30 프리뷰 게이트웨이 인가 — 소유권 쿠키 + accessToken 회전 (Issue #77, PR #104, 2026-08-15 병합)

§2.26에서 Issue #77로 분리해 두었던 G2·G4를 해소했다. 게이트웨이(`GET /api/v1/previews/{sessionId}/{accessToken}/**`)의 인가가 URL 안 accessToken 일치 검사 하나뿐이라 "URL을 아는 자 = 접근 허가" 모델이었고(G2), accessToken은 세션 생성 시 한 번 만들어진 뒤 회전·폐기 경로 없이 접근할 때마다 touch로 만료가 연장되어, 유출된 주소가 세션 수명 내내 살아 있었다(G4).

- **G2 — 소유권 쿠키**: iframe은 헤더를 실을 수 없으므로 소유권 증명을 쿠키로 옮겼다. 인증된 요청 `POST /preview-sessions/{sessionId}/access`(신규)가 소유자를 확인하고 `HttpOnly` 쿠키(`qeploy_preview_access`)를 발급한다. 값은 `sessionId:ownerUserId:exp`를 HMAC-SHA256으로 서명한 문자열(`OAuthStateManager`와 같은 방식·같은 키)이라 DB 컬럼을 늘리지 않았고, 검증(`PreviewAccessCookies`)이 서명·만료·대상 세션·소유자 일치를 전부 보므로 A 세션 쿠키로 B 세션을 열 수 없다. `Path=/api/v1/previews/{sessionId}/`로 좁혀 다른 세션·다른 API 경로로 새지 않으며, `Secure`는 게이트웨이 오리진이 https일 때만 붙이고(로컬 http 개발 보호), `SameSite=Lax`는 FE·게이트웨이가 같은 사이트라는 현재 배치를 전제로 한다. 게이트웨이는 쿠키가 없거나 불일치하면 **401** — 세션 없음/토큰 불일치의 404와 구분되는, FE가 재발급으로 복구할 수 있는 신호다.
- **G4 — 토큰 회전**: 같은 발급 호출이 accessToken을 회전시킨다(32hex 랜덤 재생성 + `publicUrl` 갱신). 호출자가 곧바로 새 주소를 화면에 걸기 때문에, 채팅 기록·브라우저 히스토리로 흘러나간 예전 주소의 수명이 "소유자가 다음에 프리뷰를 여는 시점"으로 제한된다. 응답은 `{ sessionId, previewUrl, expiresAt }` — 이전 주소(작업 응답의 `previewUrl` 포함)는 즉시 404가 된다.
- 남의 세션은 404로 통일(존재 여부 은닉 — close/status와 같은 계약), 종료·만료·PROVISIONING 세션은 409. 쿠키 maxAge는 세션 잔여 수명과 TTL 중 짧은 쪽 — 쿠키가 세션보다 오래 살 이유가 없다.
- **호환 스위치**: `qeploy.preview.require-access-cookie`(기본 **true**). FE가 발급 호출을 아직 배포하지 못한 환경만을 위한 임시 스위치로, false면 예전 "URL을 아는 자 = 접근 허가" 모델로 되돌아가므로 기본값이 안전한 쪽이어야 한다.
- **FE 연동**: `Dvely_FE` **PR #30 머지·배포 완료**(`feature/preview-access-grant`, main `1717c69`, 2026-08-15 Deploy to EC2 성공) — 세션 ACTIVE 시 iframe 표시 직전 access 발급 호출(`usePreviewAccessQuery`)로 전환, 회전된 `previewUrl`만 사용, 자동 refetch(포커스·재연결)는 전부 차단(떠 있는 iframe의 주소가 뒤에서 무효화되는 것 방지), 발급 실패 시 세션 재동기화 + 재시도 진입점 유지. 회전 모델과 상충하는 미사용 헬퍼 `getPreviewProxyPath`는 제거했다.
- 문서: `docs/FRONTEND_API_GUIDE.md` §4.10에 "표시 직전 권한 발급(④)" 필수 흐름과 회전 주의를 추가.
- 테스트: **726 tests, 0 failures**(기존 710 + 신규 16). DDL 변경 없음(V1~V31 연속) — 쿠키가 자체 서명 방식이라 컬럼 추가가 없다.

운영 한계:

- 배포 순서: 백엔드만 먼저 배포되면 구 FE는 쿠키 없이 401을 본다. FE 배포 전까지 임시로 `require-access-cookie=false` 경로가 있으나, 끈 동안 G2 갭이 그대로 열린다. (2026-08-15 후속: 운영 서버 Docker 권한 문제는 `ops-restart-pm2-daemon.yml` 워크플로로 해소했고, FE PR #30도 같은 날 머지·배포 완료 — 배포 순서 공백 없이 전 구간이 운영 반영됐다. ROADMAP §1 참고.)
- `SameSite=Lax`는 FE·게이트웨이 동일 사이트 배치 전제 — 프리뷰를 전용 오리진으로 분리하면(§2.29 운영 한계) `None` 전환이 필요하다.

---

## 2.31 게이트웨이 서브리소스 인가·CORS 수정 — 프리뷰 백지 해소 (Issue #108, PR #109 + PR #110, 2026-08-15 병합)

전 구간 배포 후 첫 운영 스모크에서 프리뷰 iframe이 백지로 떴다. §2.29(CSP `sandbox` → 불투명 오리진)와 §2.30(소유권 쿠키)의 상호작용으로, 두 단위 모두 운영 프리뷰가 Docker 권한 문제로 미기동인 기간에 머지되어 실브라우저 조합이 이번에 처음 검증됐다.

- 원인 1: 불투명 오리진 발 서브리소스 요청은 cross-site 판정이라 `SameSite=Lax` 소유권 쿠키가 실리지 않음 → 게이트웨이 401(`vite.svg`). 문서 자체(iframe 탐색)는 FE 페이지가 시작한 same-site 요청이라 쿠키가 실려 200 — 그래서 "문서는 열리는데 안이 백지"가 된다.
- 원인 2: Vite 빌드의 `<script type="module">`은 항상 CORS 모드로 로드되는데 프록시 응답에 `Access-Control-Allow-Origin`이 없어 메인 번들 차단. `SameSite=None`으로도 해결 불가 — module script는 credentials 자체를 보내지 않는다.
- 원인 3(PR #110에서 발견): 전역 CORS(`/**` — FE 오리진 목록 + `credentials=true`)가 `Origin: null` 요청을 **컨트롤러 도달 전에 403**으로 거절. PR #109가 프록시에 단 ACAO는 살아 있었지만 요청이 거기까지 가지 못했다 — 운영 curl 재현으로 확정(`Origin: null` → 403, Origin 없음 → 200+ACAO). 1차 스모크에서는 서브리소스 401과 겹쳐 이 층이 보이지 않았다.
- 수정(PR #109): 쿠키를 **문서 탐색에만** 요구한다(`Sec-Fetch-Dest`가 `document/iframe/frame/embed/object`이거나 **헤더 부재** 시 — curl 등 비브라우저는 안전측으로 쿠키 게이트 유지). 서브리소스는 URL의 회전 accessToken이 자격.
- 수정(PR #110): `/api/v1/previews/**`에 **credentials 없는 전체 허용 CORS**를 `/**`보다 먼저 등록(`SecurityConfig`) — `null` 오리진은 누구나 sandbox iframe으로 만들 수 있어 목록으로 좁혀도 효과가 없다. 프록시가 직접 달던 ACAO는 제거 — CorsFilter의 것과 중복되면 브라우저가 "multiple values"로 거절하므로, **안 다는 것**을 테스트로 고정했다. 다른 API 경로의 FE 오리진·credentials 정책은 불변.
- 운영 재검증(배포 후 curl): 서브리소스(`Origin: null`+`Sec-Fetch-Dest: script`) 200 + ACAO 단일 값 / 문서 탐색(쿠키 없음) 401 / 무헤더 curl 401 — G2 게이트 유지 확인.
- 테스트: **731 tests, 0 failures**(기존 726 + 신규 5: 서브리소스 무쿠키 200 / 탐색 무쿠키 401 유지 / 프록시 무ACAO 계약 / previews 경로 CORS `checkOrigin("null")=="*"` / 타 경로 credentialed 정책 유지). FE 변경 없음, DDL 없음.

운영 한계:

- `Sec-Fetch-Dest`는 브라우저 신호라 위조 가능 — **현재 유효한** 토큰 URL 보유자는 다음 회전 전까지 서브리소스를 읽을 수 있다(의도적 수용). 문서 탐색 게이트 + 매 열람 시 회전이 노출 창을 소유자의 다음 열람 시점까지로 제한하며, 완전한 해소는 프리뷰 전용 오리진 분리(백로그, §2.29부터 예고)다.
- 운영 프리뷰 HTML에 Cloudflare가 `/cdn-cgi/rum` 비컨을 주입해 콘솔에 CORS 에러가 남는다 — 무해한 소음이며, 거슬리면 Cloudflare 대시보드에서 RUM을 끄면 된다.

---

## 2.32 프리뷰 빌드 base 흡수 — 배포용 base로 구운 앱의 백지 해소 (Issue #111, PR #112, 2026-08-15 병합)

§2.31로 CORS·인가 층을 뚫자 그 아래 층이 드러났다. 앱이 GitHub Pages 배포용 base(`/my-todo-app/` — repo명)로 빌드되면 index.html이 `{prefix}my-todo-app/assets/...`를 참조하는데, 컨테이너는 빌드 산출물 **루트**를 서빙하므로 그 경로에 파일이 없다. `serve -s`는 없는 경로에 200 + index.html을 주기 때문에 브라우저가 스타일시트·모듈 자리에서 HTML을 받아 MIME을 거부하고 화면이 백지가 됐다.

- **base 자체는 잘못이 아니다**: 배포 워크플로는 Vite에 `vite build --base=${{ steps.base.outputs.path }}`를 주어 커밋된 값을 덮어쓰고(`DeployWorkflowTemplate:362`), CRA는 빌드 전 `package.json`의 homepage를 강제로 다시 쓴다(:188-195). 즉 커밋된 base는 **배포 결과에 영향이 없고** 순수 `npm run build`인 프리뷰 빌드(`PreviewWorkspaceService:132-134`)에만 반영된다 — 배포와 프리뷰가 갈리는 지점이 정확히 여기다. CODE 스텝 프롬프트에는 base 지시가 없어(`CodeAgentService:65-99`) LLM이 Pages 관행으로 넣은 값이며, preview 브랜치에 커밋되어 고착된다.
- **수정은 빌드가 아니라 프록시에서**: 확장자 있는 자산 요청에 `text/html`이 돌아오면 경로 어긋남의 신호로 보고 선행 세그먼트를 벗겨 재요청한다(최대 2단계, 실패 시 원래 응답 유지). base를 감지·저장하지 않아 모든 툴체인·모든 base 형태에 동작하고, **JS 번들에 인라인된 동적 import 청크 경로까지 본문을 건드리지 않고 살아난다**. 확장자 없는 SPA 라우트는 자산으로 보지 않아 `serve -s`의 index.html fallback이 유지된다(딥링크 새로고침 경로).
- **재빌드 안을 버린 이유**(다중 에이전트 적대 심사): `--emptyOutDir`를 휴리스틱으로 찾은 디렉터리에 겨누면 `vite.config`에 `root`나 `outDir: 'docs'`를 쓰는 프로젝트에서 **사용자 소스가 삭제된 채 `git add -A` → preview 브랜치로 push**되는 경로가 확인됐다. 상대경로 base(`./`) 안은 현재 절대 prefix 치환이 갖는 문서 깊이 독립성을 파괴해 SPA 딥링크에서 자산이 깨진다. JS 본문 치환 안은 대용량 번들 String 왕복이 게이트웨이 힙을 크게 쓰는데 프록시에 크기·동시성 상한이 없다.
- 테스트: **736 tests, 0 failures**(기존 731 + 신규 5). 뮤테이션 실험(호출 제거 시 base 관련 2건 red, 보존 가드 3건 green 유지)과 실제 `serve@14 -s` 실측(`/my-todo-app/assets/app.js` → 200 `text/html` 확인)으로 트리거 전제까지 고정. DDL 없음, FE 변경 없음.

운영 한계:

- 앱이 `basename={import.meta.env.BASE_URL}`(React Router)을 쓰면 자산이 전부 로드돼도 라우터가 빈 화면을 렌더한다 — 프리뷰 URL과 basename이 구조적으로 불일치하기 때문이며, 이 수정의 범위 밖이다(관측된 앱은 번들에 base 문자열이 없어 해당 없음). **Issue #117**로 분리.
- 조사 중 확인된 별개 결함 2건도 분리했다: **Issue #115**(`pkill -f 'npx serve'`가 실제 프로세스를 못 잡아 낡은 산출물이 계속 서빙 + `exec` 종료코드 미확인으로 빌드 실패가 조용함), **Issue #116**(Next/SvelteKit/Gatsby/Astro/Nuxt는 커밋된 config의 base가 이겨 커스텀 도메인에서 자산 404).

## 2.33 프리뷰 콘솔의 CDN beacon CORS 에러 제거 (Issue #113, PR #114, 2026-08-15 병합)

프리뷰가 정상 동작하게 된 뒤 콘솔에 `/cdn-cgi/rum` CORS 에러 하나만 남았다. Cloudflare가 이 zone의 HTML 응답에 자기 RUM beacon을 자동 주입하는데(`curl https://qeploy.com/` 응답에서 확인), 프리뷰 문서는 §2.29의 CSP `sandbox`로 불투명 오리진이라 beacon의 POST가 cross-origin이 되고 엣지가 `Origin: null`에 ACAO를 주지 않아 차단된다. 우리 서버에 닿지도 않는 요청이라(엣지가 404 처리) 기능 영향은 없지만, 프리뷰를 여는 사람에게는 자기 앱의 에러처럼 보인다.

- 수정: 프리뷰 **HTML 응답에만** `Cache-Control: no-store, no-transform`. Cloudflare는 `no-transform`이 있으면 payload를 변형하지 않아 주입 자체가 일어나지 않는다. 주입은 HTML에만 일어나므로 자산 응답은 `no-store`만 유지해 CDN 압축을 잃지 않는다. 프리뷰는 불투명 오리진이라 RUM이 지금도 아무것도 수집하지 못해 잃는 데이터가 없고, 헤더가 프리뷰 응답에만 붙으므로 본 사이트 Web Analytics는 그대로다.
- 테스트: **737 tests, 0 failures**(신규 1건 — 문서에는 `no-transform`, 자산에는 미부착, `no-store`는 양쪽 유지). DDL·FE 변경 없음.

## 2.34 요청 경로 성능 U10 (Issue #345, **PR #348 머지**)

인증 요청마다 붙던 미세 비용을 걷어냈다. 개별로는 작지만 **모든 인증 요청**에 붙고, 커넥션 풀이 마를 때 인증까지 함께 죽는 결합이 있었다.

- **JWT 파싱 1회**(10-1): 인증 필터가 `getUserId`/`getJti`를 따로 불러 요청마다 HMAC 키 생성 + 파서 빌드 + 서명 검증이 **두 번** 돌았다. `TokenPort.parseClaims`로 한 번에 받는다. 서명 키와 `JwtParser`는 시크릿이 바뀌지 않으므로 생성자에서 1회만 만든다. 로그아웃 경로(jti + 만료시각)도 같은 이유로 1회로 줄였다. 클레임 하나만 쓰는 `AuthController`를 위해 단건 getter는 남겼다.
- **폐기 토큰 캐시**(10-2): `revoked_access_tokens` 조회가 인증 요청마다 1회씩 나가고 있었다. `RevokedTokenCache`(Caffeine)를 앞에 뒀다. **캐시는 정답의 출처가 아니라 DB 앞의 단축 경로다** — 항목이 없으면 반드시 DB를 본다. 그래서 재기동으로 캐시가 비거나 크기 상한에 밀려도 폐기된 토큰이 되살아나지 않는다. "폐기됨"은 토큰 만료까지 붙잡고, "폐기 안 됨"만 짧은 TTL(기본 60초, `qeploy.auth.revoked-token-cache.not-revoked-ttl`)로 흘려보낸다. 폐기를 수행한 인스턴스는 반대편 항목을 즉시 지우므로 지연이 없고, 이 TTL은 **다중 인스턴스에서의 로그아웃 전파 지연 상한**이다. `0`을 주면 부정 캐시가 꺼져 이전 동작으로 돌아간다.
- **AES 컨버터 재사용**(10-3): `Cipher.getInstance`를 매 호출, `new SecureRandom()`을 매 암호화 하던 것을 각각 ThreadLocal 재사용·인스턴스 공유로 바꿨다. `UserEntity`의 GitHub 토큰 2개가 컨버터라 `userRepository.findById` 한 번마다 복호화가 2회 돈다. **암호문 형식은 그대로다** — 이전 구현으로 만든 실제 암호문을 상수로 박아 복호화되는 것을 테스트로 고정했다.
- **감사 로그 비동기**(10-4): 동기 `REQUIRES_NEW`는 쓰기 요청 하나가 자기 커넥션과 감사용 커넥션을 동시에 쥐게 했다. 전용 **단일 스레드** 실행기로 넘겨 감사 쓰기가 쓰는 커넥션을 앱 전체 통틀어 최대 1개로 묶었고, INSERT 순서도 호출 순서를 유지한다. 큐 포화 시엔 버리지 않고 호출 스레드에서 동기 실행한다. **`afterCommit`으로 미루지 않았다** — `REQUIRES_NEW`는 "바깥 트랜잭션이 되감겨도 감사 기록은 남는다"(ADR-A2)도 함께 뜻하고, `RepositoryProvisioningService`처럼 이미 일어난 외부 효과를 기록하는 훅이 있어 미루면 되돌릴 수 없는 효과의 유일한 증거가 사라진다. 비동기가 **새로 만드는 것은 가시성 지연**이다 — 쓰기 직후 `GET /audit-logs`를 부르면 아직 안 보일 수 있어 `api.md` §15.2에 명시했다(노출되는 조회 경로는 이 하나뿐이며, FE 가이드에는 감사 로그 조회 절 자체가 없다). 테스트는 `AuditLogExecutor.awaitDrained`로 이 경계를 확정적으로 넘는다(`Thread.sleep`·폴링 없음).
- **요청 상관관계 ID**(10-6): `RequestIdFilter`가 요청마다 ID를 MDC에 심고 응답 `X-Request-Id`로 돌려준다. 필터를 가장 앞에 둬 보안 필터 체인이 남기는 로그(인증 거부 등)까지 같은 ID를 단다. 클라이언트가 준 값은 `[A-Za-z0-9._-]{1,64}`일 때만 받는다 — 개행이 섞인 값을 MDC에 넣으면 로그 줄을 위조할 수 있다(로그 인젝션).
- 테스트: **1440 tests, 0 failures, 12 skipped**(신규 22건). 새 의존성 `com.github.ben-manes.caffeine:caffeine`(Spring Boot BOM 관리, 전이 의존성 없음). DDL·FE 변경 없음.
- 이슈의 10-5(`PreviewWorkspaceService` 빌드 로그 전문 출력)는 #332 구역이라 제외했다.

---

# 3. 해야 할 것

> **2026-09-30 전면 대조.** 이 절의 절반이 **이미 끝난 일을 미구현으로 적고 있었다**(Issue #411). 이 문서를 믿고 착수하면 있는 것을 다시 만든다. 그래서 항목마다 **어떻게 확인했는지**를 함께 적었다 — 다음 사람이 문서만 믿지 말고 대조할 수 있게.
>
> 실행 우선순위와 단위 분할은 `.notion/ROADMAP.md` 를 따른다. 사람 손이 필요한 것과 막힌 지점은 `docs/pending-actions.md` 가 따로 관리한다.

## 3.0 환경변수 스코프 — 수정 완료 (#415)

> **여기에 내가 틀린 것을 적었다가 고쳤다.** 2026-09-30 감사(#411)에서 "`PRODUCTION` 주입이 아예 없다"고 썼다. `resolve()` 호출을 grep 했더니 프리뷰 한 곳뿐이어서 그렇게 결론냈다. **틀렸다** — 배포에도 주입은 있었고, port 를 우회해 리포지토리를 직접 부르기 때문에 그 grep 에 안 걸린 것이다.
>
> 실제 버그는 더 나빴다. `BackendDeployRunner` 가 `findByProjectIdOrderByScopeAscKeyAsc` 로 **전 스코프**를 가져와서, 사용자가 프리뷰용으로만 둔 값(테스트 키·mock 주소·`DEBUG`)이 **운영 서버에 주입**됐다. 오류가 나지 않아 조용히 일어나는 종류다 — 사용자는 스코프를 나눠 저장했으므로 분리됐다고 믿는다.
>
> **교훈**: "연결 안 됨"과 "연결됐지만 잘못 연결됨"이 같은 관측값(`resolve()` grep 0건)을 냈다. port 를 우회한 것이 버그를 숨겼다.

지금 상태:

| 경로 | 스코프 | 구현 |
|---|---|---|
| 프리뷰 컨테이너 | `PREVIEW` | `PreviewRuntimeLauncher` → `PreviewEnvComposer` → `resolve(projectId, PREVIEW)` |
| 배포(EC2 백엔드) | `PRODUCTION` | `BackendDeployRunner.assembleEnv` → `resolve(projectId, PRODUCTION)` → SSM SecureString → 호스트 `.env` |

양쪽 모두 **DB 자동값·포트를 먼저 깔고 사용자 값으로 덮는** 같은 우선순위를 쓴다. 회귀 테스트가 스코프를 **인자로 단정**한다 — 반환값만 보면 "resolve 를 부르긴 한다"까지만 알 수 있고 어떤 스코프인지는 모르기 때문이다.

## 3.1 프로젝트 Import — **미구현 (범위 밖)**

ZIP 업로드/검사/해제/유형 분석, GitHub 레포 가져오기 진행 상태, import Job.

**확인**: `ZipInputStream`·zip-slip 관련 코드 0건. `BACKLOG_STATUS.md` 에서 현재 제품 흐름(GitHub App + Agent 생성/수정) 기준 **Removed** 로 정리돼 있고 ROADMAP 단위로도 편성되지 않았다. 되살릴 때 재설계가 필요하다.

## 3.2 Change와 승인 확장 — **대부분 완료, 남은 것은 범위 미정**

- ~~승인 On/Off 정책~~ → **완료.** 플래그 5개(`change`·`deployment`·`domain`·`infra`·`result`ApprovalRequired). `GET`/`PATCH /{projectId}/settings/chat`
- ~~승인/거절 이력 노출~~ → **완료.** `GET /projects/{id}/approvals`, `GET /approvals/{approvalId}`
- 남은 것: "UI 연동 마감 범위", "노출 방식 확장" 은 **무엇을 더 할지 문서가 말하지 않는다.** 범위를 적지 않으면 착수할 수 없다 — FE 와 계약을 맞출 때 정한다

## 3.3 영속 Job 확장 — **미구현**

Import·deployment·domain health 를 AgentRun 과 같은 **공통 Job 모델로 통합**하는 것.

**확인**: 도메인별 Job 만 있다(`CloudConnectionVerificationJob`). 공통 모델은 없다. 다만 워커 리스 규율은 이미 도메인별로 확립돼 있어(멱등이면 claim 불필요, 비멱등 AWS 면 status-CAS/행리스) **통합의 이득이 무엇인지 먼저 적어야** 한다.

## 3.4 AI Workspace 백엔드 연결 — ROADMAP U2

CHAT Agent 와 `ChatAgentService` 는 완료(§2.14). 남은 것:

- **프로젝트별 Chat 지침 — 미구현.** `ChatAgentService.SYSTEM_PROMPT` 가 `static final` 고정이고 `projectId` 를 받지 않는다

## 3.5 Preview 운영/실행 확장 — ROADMAP U4

완료분: 컨테이너 상태/로그 API, BI-194 격리(메모리/CPU/pids/capability/네트워크), 호스트 포트 외부 노출 차단(BI-081 G1, #76), 게이트웨이 인가(G2 소유권 쿠키·G4 accessToken 회전, #77).

- ~~정적 사이트 외 backend/fullstack/API/DB 실행~~ → **완료.** `RUNTIME_SETUP`·`BACKEND_DEPLOY` AgentType, `PreviewRuntimeDetector`/`PreviewRuntimeConfigService`/`PreviewRuntimeLauncher`, DB 프로비저닝 워커
- ~~Environment 값의 **프리뷰** 주입~~ → **완료.** `PreviewRuntimeLauncher` → `PreviewEnvComposer` 가 DB 자동값을 깔고 사용자 `PREVIEW` env 로 덮고 `PORT=3000` 을 강제한다. 값은 명령 문자열이 아니라 exec 의 env 로만 전달된다(`execWithEnv`) — 그래야 `DB_PASSWORD` 가 로그·예외에 안 남는다
- ~~Environment 값의 배포 주입~~ → **완료.** `BackendDeployRunner.assembleEnv` → `resolve(projectId, PRODUCTION)` → SSM SecureString. 스코프 누출은 #415 로 수정(§3.0 참고)
- **dependency/build/image cache 정책 — 미구현**

## 3.6 Environment / Secrets 런타임 연결 — ROADMAP U3 이후

모델·CRUD·이력·암호화·마스킹 완료(§2.15). **프리뷰·배포 주입 모두 완료** — §3.0 의 표 참고. 남은 항목은 없다.

## 3.7 Repository Settings 후속 — **남은 항목 없음**

조회·연결 해제 API 완료(§2.17), 동시 쓰기 lost-update 해소 완료(#45, §2.20). `GET /{projectId}/settings/repository` 있다.

## 3.8 Project Settings 나머지 영역 — **일부 완료**

- ~~Cost & Budget Settings API~~ → **완료.** `GET`/`PUT`/`DELETE /{projectId}/settings/cost-budget`
- **Domain Settings API — "미구현" 이 아니다.** 프로젝트 설정 경로에는 없지만 도메인 관리 자체는 `DomainBindingController`(`GET`/`POST /projects/{id}/domains`, `GET`/`DELETE /domains/{id}`, 검증 가이드·검증 실행)와 `DomainTlsController` 로 있다. 남은 것은 **설정 화면용 계약을 따로 둘지**의 결정이다
- **Version & Release Policy Settings API — 미구현.** `settings/` 경로에 0건
- **Deployment Defaults Settings API — 미구현.** `settings/` 경로에 0건
- General "설명 등 추가 필드", Danger Zone "전체 정책" — `PATCH /{projectId}`·`DELETE /{projectId}` 가 이미 있고 **무엇이 더 필요한지 문서가 말하지 않는다.** 범위부터 적어야 한다

## 3.9 배포 실패 복구 후속 — ROADMAP U6 이후

원인 분석·재시도 API 완료(§2.18). 남은 것:

- **배포 취소 API — 미구현.** `cancelled` 는 GitHub workflow 의 결과값으로만 등장하고 취소 엔드포인트는 없다
- **동일 프로젝트 동시 배포 직렬화 — 미구현.** 락·큐 없음

## 3.10 인프라 설정 후속 — ROADMAP U7 이후

설정 저장(4개 provider-중립 enum)과 INFRA_OPERATION standalone 승인 완료(§2.19).

- ~~실제 AWS/GCP 프로비저닝 연결~~ → **완료.** §3.11 참고
- ~~tier↔인스턴스 매핑~~ → **AWS 완료(#597).** `AwsComputeTierTable` 한 곳에 `MICRO`→t3.micro, `SMALL`→t3.small, `MEDIUM`→t3.medium, `LARGE`→t3.large 를 둔다. 서버 생성에서 `instanceType` 을 비우면 적용된 인프라 설정의 등급으로 띄우고(요청값이 우선, 설정이 없거나 웹 전용 서버면 t3.micro), 승인 요약에 출처(요청 지정·인프라 설정 등급·기본값)를 적는다. 비용 추정의 AWS SERVER 행도 같은 표에서 읽어 둘이 갈라지지 않는다(테스트로 묶음)
  - GCP 매핑과 ARM(Graviton, #580)은 미구현. 아키텍처·스토리지·네트워크 설정은 여전히 비용 추정에만 쓰인다
  - 실행 중 서버의 사양 변경은 범위 밖(§3.12)
- 오토스케일링/로드밸런서/DB 설정(BI-125~127)은 `BACKLOG_STATUS.md` Removed 에 따라 범위 밖

## 3.11 AWS/GCP 실제 배포 — **대부분 완료**

> **이 절이 가장 크게 틀려 있었다.** "인프라 설정과 비용 추정은 완료했지만 이 둘을 실제 클라우드 리소스로 만드는 프로비저닝 자체는 아직 없다" 고 적혀 있었다. **아니다.**

**확인 — 프로비저닝 워커 9개가 돈다.**

```
RdsProvisionStatusWorker          ProvisionedDatabaseExpiryWorker
BackendDeployWorker               DockerDbProvisionStatusWorker
ProvisionedServerStatusWorker     OrphanCloudFrontSweeper
ServerHealthMonitorWorker         OrphanElasticIpSweeper
CdnDeletionReaper
```

- ~~AWS deployment adapter~~ → **완료.** `Ec2Provisioner`, `BackendDeployRunner`, `ServerProvisioningCommandService`, S3+CloudFront+ACM
- ~~cloud 기본 URL 수집~~ → **완료.** `Ec2Provisioner`
- ~~배포 로그와 장애 상태~~ → **완료.** `DeploymentLogsResult`, `DeploymentFailureAnalysisService`
- **GCP adapter — 미구현** (AWS 만 있다)
- **IaC plan/apply 와 상태 저장 — 미구현.** terraform·cloudformation 0건. 지금은 SDK 직접 호출이다
- 오토스케일링/로드밸런서/DB 설정(BI-125~127) — Removed, IaC 설계 단계에서 재정의

## 3.12 비용/운영 확장 — **미구현 (선행 조건은 이미 충족됐다)**

- **provider 가격 API 연동 — 미구현.** 지금은 정적 코드 상수 가격표(§2.21)
  - 정적 가격표는 근사치다. 실제 가격은 사용자가 연결한 계정의 리전마다 다르며, 리전별 가격은 별도 과제다
  - AWS SERVER 행은 #597 부터 서버 생성과 같은 표(`AwsComputeTierTable`)에서 읽는다. 금액(8.50/17/34/68)과 `priceTableVersion` 은 바꾸지 않았다
- **예산 초과 알림/경고 발송 — 미구현.** `BudgetStatus` 로 상태만 계산하고 알림 채널이 없다
- **서버 스펙 변경(RESOURCE_SCALING/AUTOSCALING_CHANGE) 실행 — 미구현.** §2.22 에서 감지·거부만
- **미사용 리소스 정리(RESOURCE_CLEANUP) 실행 — 미구현.** 같음

> 이전 문서는 "위 모두 실제 프로비저닝(§3.11)이 선행되어야 의미가 생긴다" 고 적었다. **그 선행 조건은 이미 충족됐다** — §3.11 참고. 이제 이 항목들은 스스로의 이유로 착수 가능하다.

## 3.13 도메인 확장 — **일부 완료**

- ~~AWS deployment target 연결~~ → **완료.** `GET /api/v1/domains/hosting-targets`, S3+CloudFront(`S3CdnProvisionWorker`), EC2 백엔드
- **도메인 변경 API — 미구현.** `POST`(연결)·`DELETE`(해제)만 있고 변경 경로가 없다
- **www/apex redirect 정책 — 미구현**
- **registrar 구매 연동 — 미구현**
- **HTTPS 인증서 갱신 모니터링 — 범위 확인 필요.** ACM 은 자동 갱신하므로 "무엇을 모니터링할지" 가 먼저다. 관리형 서브도메인 쪽은 Cloudflare 프록시 때문에 GH Pages 가 자기 인증서를 못 받지만, 그것은 **설계로 수용됐다**(#154, PR #220) — 실제 https 프로브로 `httpsEnforced` 를 보정하고 `certificateStatus` 는 GitHub 관점으로 남긴다. 즉 여기서 모니터링할 인증서는 ACM 쪽뿐이다

## 3.14 운영 지표 (EPIC 18) — **미구현**

Docker preview 성공률, 배포 성공률, build 실패 해결률, Agent intent 정확도, 도메인 연결 성공률, 비용 예측 오차, 그리고 이 지표를 담을 event/metric 저장.

**확인**: Micrometer·`MeterRegistry` 0건. 지금은 로그만 있다.

> **의사결정 품질을 재는 장치가 없는 것이 여기 걸린다.** "되묻기(CLARIFY)가 옳게 떴는지", "계획이 맞았는지" 를 재는 것이 없어서, decision 모델이나 프롬프트를 바꿔도 **좋아졌는지 알 방법이 없다.**

## 3.15 보안 — ROADMAP U-sec — **대부분 완료**

- ~~실 API 키 등 민감정보의 env 이관~~ → **완료(#365).** `application-{dev,prod}.yml` 에 벤더 `api-key` 가 없다(남은 `--with-api-key` 는 codex CLI 의 argv 이고 키가 아니다). AI 실행은 BYOK 전용이고 `getApiKey()` 호출은 전부 `aiaccount` 안에 있다
- ~~추적/로그 민감정보 정리~~ → **대부분 완료.** `common/security/SecretRedactor`, 비밀 담는 엔티티에 `toString` 금지, docker-java 명령 덤프를 WARN 으로 고정(`com.github.dockerjava.core.command: WARN`). 그 핀은 `DockerJavaLoggerPinTest` 가 지킨다 — 상위 로거를 DEBUG 로 내려도 자식이 조용한지 확인하므로, 핀을 풀면 테스트가 깨진다(#425)
- **BI-195 후속 두 개 — 이슈는 둘 다 종료** (`BACKLOG_STATUS.md` BI-195 후속분, 2026-09-30 이슈 신설 · #414 2026-10-15 종료 · #413 2026-10-18 종료):
  - **#414** GitHub App 설치 권한 확인·최소화 — **종료.** `docs/github-app-permissions.md` 에 호출하는 엔드포인트 전부와 그것에서 도출한 필요 최소 권한(Contents·Metadata·Pull requests·Actions·Pages·Workflows)을 적었고, 호출이 없는 것(Issues·Secrets·Packages·Deployments 등)도 줄일 후보로 명시했다.
    현재 요구 수준은 대시보드가 아니라 **API 로 받는다**(`GithubAppPermissionProbeIntegrationTest`, `-Dgithubapp.it=true` 일 때만 — `GET /app`·`GET /app/installations` 읽기 전용). App 등록이 둘(dev `dvely-test-app` / 운영 `dvely-github-app`)이고 권한·이벤트 설정이 같음을 확인했다. `checks` 권한 + `check_run` 구독은 호출·처리 0건이라 2026-10-05 두 등록 모두에서 뗐다.
    앞서 적은 "축소는 기존 설치의 재승인을 요구한다"는 **방향이 거꾸로였다** — 제거는 재승인 없이 즉시 적용되고 재승인이 필요한 것은 추가다. 다만 과거의 추가를 승인하지 않은 설치는 옛 범위에 얼어 있어 제거도 전파되지 않는다(dev 설치 1개가 그랬고 2026-10-15 재승인 후 probe 결과 `어긋난 설치 0개`).
    **남은 것**: `administration` 은 아래 #413 의 토큰 폴백 정리 뒤 다시 본다. dev 웹훅이 `http://` 인 것은 호스트명·인증서 비용을 받아들일지의 판단이다(`docs/github-app-permissions.md` "순서").
    ⚠️ `getRepositoryAccessToken` 이 **사용자 토큰 우선 · installation 폴백**이라, 사용자 토큰 경로가 살아 있는 한 App 권한 축소만으로는 상한이 안 내려간다 — `#413` 의 "installation 토큰으로 좁히기" 가 선행이어야 효과가 있다
  - **#413** 프리뷰 컨테이너의 `/tmp/.git-credentials` **평문** (G5) — **자격 파일을 없앴다.** `credential.helper` 를 git 의 `!` 셸 헬퍼로 두고 토큰을 **exec env 로만** 넘긴다(`ContainerGitCredentials`). 파일이 없으므로 컨테이너에 남을 것도 없고, `npm install` 에는 토큰이 닿을 경로가 없다.
    **실측으로 확인했다**: `node:20-alpine` + git 2.52 에서 `git credential fill` 이 env 만으로 `username`/`password` 를 해석하는 것을 봤다(전역 helper 없는 상태). 인용·env 전파·git 의 `!` 셸 호출이 유일한 위험이었고 그것을 없앴다.
    ⚠️ `authed()` 가 `git clone` 을 `git -c credential.helper=... clone` 으로 **쪼갠다.** 명령을 문자열로 매칭하는 코드·테스트는 서브커맨드로 맞춰야 한다.
    **이슈 종료 뒤에도 남은 관찰 둘**(2026-10-20 코드 기준 그대로): 토큰이 여전히 **installation 토큰이 아니라 사용자 OAuth 액세스 토큰**이다(`GithubProjectClient.getRepositoryAccessToken`, #414 와 함께 볼 것). 그리고 `qeploy.preview.egress.enabled` 가 **기본 `false`** 다(코딩 에이전트 쪽은 `true`) — 의도인지 누락인지 미판단


---

# 4. 수정해야 할 것

## 4.1 P0: 데이터와 권한 보호

상태: 완료 (2026-06-08)

적용:

- 배포 상태, 이력, 로그, 버전, 후보 조회에서 인증 사용자와 Project 소유권 확인
- DeploymentHistory 단건 조회 후 연결된 Project 소유권 확인
- Agent task에 `ownerUserId`, `projectId`, `conversationId` 저장
- task 상태 조회, 입력 제출, 취소를 소유자에게만 허용
- `CANCELLED` 상태와 `DELETE /api/v1/agent/tasks/{taskId}` 추가
- 기존 프로젝트 Agent 작업 시 `preview` 브랜치를 기준으로 코드 준비
- Docker 결과를 요청 ID 단위 commit으로 `preview`에 non-force push
- 코드 변경이 있는 Deploy Agent는 production 배포를 실행하지 않고 승인 필요 결과 반환
- Deployment/Agent 권한 및 preview push 회귀 테스트 추가

남은 연결:

- Change/Approval 모델과 승인 후 `preview → main` merge는 4.2에서 구현
- task 영속화와 실행 worker 취소는 4.3에서 구현

## 4.2 P0: PRD 핵심 흐름 정합성

### 처리 완료: 승인 기반 Agent 실행

- `Approval` 모델과 조회/승인/거절 API 추가
- `CHANGE`, `DEPLOYMENT`, `DOMAIN_BINDING`, `INFRA_OPERATION` 승인 유형 추가
- 프로젝트별 승인 On/Off 정책과 Chat Settings API 추가
- 필요한 승인이 있으면 task를 `WAITING_APPROVAL`로 유지
- 같은 task의 승인이 모두 완료된 뒤에만 Agent plan 실행
- 거절 시 task를 `CANCELLED`로 전환하고 실제 작업 미실행
- 승인된 `CODE → DEPLOY` plan은 preview commit 후 기존 PR/merge/tag/workflow 배포 흐름 실행

### 처리 완료: Chat과 Agent 연결

- USER 메시지 저장 후 전체 conversation context로 Decision Agent 실행
- 생성된 plan을 conversation/project/owner가 연결된 task로 제출
- 승인 대기, 사용자 질문, 결과, 오류를 Assistant 메시지로 저장
- Agent 직접 요청 응답에 task 상태와 approval ID 목록 추가

남은 연결:

- task/plan 영속화와 queue 기반 재개는 4.3에서 구현
- Change/diff 영속 모델과 프로젝트 단위 PreviewSession은 4.3에서 구현
- 직접 Deployment API의 승인 정책 통합은 Deployment 운영화 단계에서 구현(ROADMAP U6)

## 4.3 P1: Agent/Preview 운영화

### 처리 완료: 영속 AgentRun과 DB queue

- `agent_runs`에 owner/project/conversation/plan/current step/입력/retry/lease 저장
- `agent_run_events`에 생성, 승인 대기, queue, 실행, 입력, 실패, 완료, 취소 이벤트 저장
- DB claim과 worker lease/heartbeat로 다중 인스턴스 중복 실행 방지
- 만료 lease를 `RETRY_WAIT`로 복구해 서버 재시작 후 실행 재개
- task 이벤트 polling과 SSE endpoint 추가
- 영속 입력 저장 후 `WAITING_INPUT → QUEUED` 재개
- 실패 task 수동 retry와 task/Approval 동시 cancel 지원

### 처리 완료: PreviewSession과 gateway

- 사용자 단위 `UserContainerRegistry` 제거
- task마다 project/conversation 문맥이 포함된 Docker container 생성
- `preview_sessions`에 container, port, TTL, access token 저장
- 응답에는 localhost port 대신 token 기반 backend gateway URL 반환
- HTML 정적 asset 경로를 gateway 경로로 보정
- TTL 만료와 사용자 종료 시 container 자동 제거
- 서로 다른 task와 프로젝트의 workspace/container 격리

### 처리 완료: Change/diff와 build 실패 복구

- Code step 성공 시 `project_changes`에 task/preview session/summary/diff 저장
- 프로젝트 Change 목록, 상세, diff API 추가
- 배포 완료 시 Change를 `DEPLOYED`로 전환
- build 실패를 사용자용 설명, 로그 일부, 최선의 수정안으로 저장
- 기본 승인 정책에서는 복구용 CHANGE Approval 생성
- 승인 후 실패한 step부터 수정안을 포함해 자동 재build
- 승인 정책이 꺼진 프로젝트는 제한된 횟수 안에서 자동 retry

### 처리 완료: Preview 운영 API와 컨테이너 격리 (ROADMAP U4)

- 컨테이너 상태/로그 조회 API 추가(§2.16 참고)
- BI-194 자원/권한/네트워크 격리 정책 적용

운영 한계:

- 실행 중인 Docker/GitHub 외부 명령은 즉시 강제 종료하지 않고 step 경계에서 취소를 반영한다.
- DB queue는 at-least-once 실행이므로 외부 adapter의 idempotency 보강이 계속 필요하다.
- gateway는 당시 정적 preview 중심이었다. **backend preview 는 그 뒤 완료됐다**(`RUNTIME_SETUP`·`BACKEND_DEPLOY`, `PreviewRuntimeDetector`/`ConfigService`/`Launcher`). websocket 은 확인하지 않았다(§3.5).
- 외부 공개 URL 차단(BI-081)은 G1(컨테이너 포트 노출, §2.26)에 이어 게이트웨이 인가 강화(G2/G4, Issue #77, §2.30)까지 완료했다.

## 4.4 P1: Deployment 정확성

### 처리 완료: 영속 Deployment Job

- 배포 요청은 `deployment_histories`에 `PENDING` Job을 먼저 저장하고 즉시 `202 Accepted` 반환
- DB worker가 조건부 claim, lease, heartbeat로 외부 GitHub 작업 수행
- 실패 시 backoff retry, 최대 횟수 초과 시 `FAILED`
- worker 재시작 시 만료 lease를 다시 queue에 투입
- Agent DEPLOY step은 task ID가 연결된 Deployment Job만 생성
- Change는 요청 시점이 아니라 workflow 성공 webhook에서 `DEPLOYED`로 전환

### 처리 완료: 버전과 release 메타데이터

- main HEAD가 이미 순차 tag된 경우 해당 commit의 가장 높은 `vN` tag 재사용
- LATEST와 VERSION 모두 `versionLabel`과 commit SHA 저장
- PR 또는 commit에서 title/description, mergedBy/avatar, PR number, mergedAt 저장
- 버전 목록, 상세, 배포 후보 API가 저장된 release 메타데이터 반환

### 처리 완료: workflow 정확 매칭

- workflow dispatch input과 run-name에 deployment correlation ID 포함
- polling은 최신 run이 아니라 correlation ID와 workflow head SHA가 일치하는 run만 선택
- webhook은 workflow run ID 우선, 미저장 시 correlation ID로 이력 조회
- 저장소와 workflow head SHA를 재검증한 뒤 해당 이력만 LIVE/FAILED 전환
- 과거 배포가 늦게 완료되어도 프로젝트 현재 상태는 최신 배포 요청만 갱신

운영 한계:

- GitHub dispatch 직후 프로세스가 종료되는 극단적 구간은 at-least-once 실행 가능성이 있어 correlation 기반 기존 run 재조회로 중복을 완화한다.
- 배포 취소 API와 동일 프로젝트 queue 직렬화는 후속 작업이다(ROADMAP U6).

## 4.5 P1: CloudConnection 의미 수정

### 처리 완료: 형식 검증과 실제 권한 확인 분리

- 등록 시 로컬 형식 검증만 수행하고 `VALIDATED` 상태로 저장
- DB 기반 `cloud_connection_verification_jobs`를 발급하고 조회/재검증 API 추가
- 연결 해제 가드(#495): 그 연결로 만든 자원(DB·서버·CloudFront 도메인·CDN 정리 큐)이 남아 있으면 `DELETE /cloud-connections/{id}` 가 409. 자원 테이블에 연결 외래키가 없어 그대로 지워지던 구멍
- 연결 가이드에 자격 종류 설명(`credentialCases`)과 기능별 권한 묶음(`policyModules`, `aws/qeploy-aws-policy-modules.json`)(#493). 전체본에 빠져 있던 RDS `iam:CreateServiceLinkedRole` 추가
- AWS 연결 자격 교체 `PUT /cloud-connections/{id}/credentials`(#491): 연결 id·리전·계정을 유지한 채 자격만 바꾼다. 자원(DB·서버·CDN)이 연결 id 에 묶여 있어 자격이 죽은 연결을 새로 만들면 기존 자원을 지울 수 없던 구멍을 막는다. 가이드의 임시 자격·sessionToken 안내 제거
- worker claim/lease로 실제 검증을 `VERIFYING` 상태에서 비동기 실행
- AWS Access Key는 STS `GetCallerIdentity` 호출
- AWS Role은 Qeploy 실행 환경 credential로 `AssumeRole` 후 STS 신원 확인
- GCP Service Account Key는 OAuth token 발급 후 Resource Manager `projects.get` 호출
- GCP Service Account Email은 실행 환경 credential로 IAM Credentials impersonation 후 프로젝트 조회
- 실제 호출 성공 시에만 `CONNECTED`, 인증/권한/외부 오류를 별도 상태로 저장
- 기존 `GET health`는 더 이상 상태를 변경하지 않고 저장된 결과만 조회

### 처리 완료: 프로젝트별 Infrastructure 연결 선택

- `project_cloud_connection_settings`에 프로젝트별 선택 connection 저장
- Project Infrastructure 설정 조회/선택/해제 API 추가
- 프로젝트와 connection 소유권을 모두 확인
- 실제 검증 상태가 `CONNECTED`인 connection만 선택 가능
- cloud deployment/operation adapter가 선택 connection만 해석하도록 공용 resolver 추가
- connection 또는 project 삭제 시 설정 자동 정리

운영 조건:

- AWS Role과 GCP Service Account Email 방식은 Qeploy 실행 환경에 source credential이 있어야 한다.
- 현재 GitHub Pages Deployment는 BYOC cloud deployment가 아니므로 선택 connection을 사용하지 않는다.
- 실제 AWS/GCP 배포/운영 adapter 추가 시 `ProjectInfrastructureSettingsService.resolveConnectedConnection`을 진입점으로 사용한다(ROADMAP U7).

## 4.6 P1: Chat 정책 정합성

상태: 완료 (2026-06-12)

적용:

- 대화 휴지통 보관 기간을 PRD 기준 7일로 통일
- 휴지통 응답에 만료 시각과 올림 기준 남은 보관일 제공
- 첫 사용자 메시지로 대화 제목을 자동 생성하고 80자로 제한
- 대화 목록, 상세, 휴지통 응답에 대화 제목과 프로젝트명 표시
- 삭제된 원본 프로젝트 대신 동일 저장소 프로젝트로 복구할 때 대체 프로젝트 정보 표시
- 휴지통 대화 즉시 영구 삭제 API 추가
- 매시간 만료 대화를 자동 영구 삭제하는 scheduler 추가
- 정확히 7일이 지난 대화는 조회/복구 대상에서 제외하고 자동 삭제 대상으로 처리
- 대화 영구 삭제 시 메시지는 함께 삭제하고 AgentRun, Approval, Change, PreviewSession 이력의 대화 참조만 해제
- 7일 정책, 만료 경계, 영구 삭제 소유권, scheduler, 응답 메타데이터 회귀 테스트 추가

코드 재확인(2026-07-17): `ChatTrashPolicy.RETENTION_DAYS = 7`, `ChatTrashCleanupScheduler`(기본 1시간 주기) 모두 실재. 과거 `api.md`/`connection.md`에 남아 있던 "30일" 표기와 "즉시 삭제/스케줄러 없음" 서술은 이번 문서 개정으로 수정했다(§api.md 7장, §connection.md 7.2).

## 4.7 P1: Overview 실제 데이터 연결

상태: 완료 (2026-06-13)

적용:

- Deployment, Change, Approval, Domain 저장 이력을 통합해 최신순 활동 로그 제공
- Overview의 `recentChanges`를 실제 이벤트 구조로 변경하고 최근 3개만 반환
- 프로젝트 생성 이벤트 외 현재 프로젝트 값으로 조립하던 placeholder 활동 제거
- 연결된 DomainBinding을 배포 URL보다 우선하고 custom, managed, purchasable 순으로 선택
- 최신 배포 상태와 가장 최근 LIVE 배포의 URL/버전을 분리해 진행·실패 중에도 현재 서비스 정보 유지
- 최신 commit 응답에 현재 시각 기준 상대시간 추가
- 프로젝트별 선택 CloudConnection의 provider, region, 검증 상태, 마지막 확인 시각 제공
- 배포, 도메인, cloud, AI Workspace, 설정, 제거 운영 조치와 현재 실행 가능 여부 제공
- PRD 제외 범위인 `trafficSummary` 응답 필드와 placeholder 제거
- Overview 이벤트 정렬, 도메인 URL 우선순위, LIVE 버전 fallback, cloud 상태, 운영 조치 회귀 테스트 추가

## 4.8 P1: 브랜드와 도메인 통일

상태: 완료 (2026-06-07)

적용:

- Spring application name, Swagger, README, Agent prompt/질문/commit 작성자를 Qeploy로 통일
- 관리형 서브도메인 예시를 `*.qeploy.com`으로 통일
- AI 설정 prefix를 `qeploy.ai`로 변경
- GitHub Actions workflow 이름/파일명과 생성 commit/PR 문구를 Qeploy로 변경
- Docker container label과 Agent 기본 저장소명을 `qeploy.*`, `qeploy-project-*`로 변경
- API 문서의 GitHub owner 예시를 `qeploy`로 변경

호환 전략:

- AI 환경변수는 `QEPLOY_AI_*`를 우선하고 기존 `ANTHROPIC_API_KEY`/`OPENAI_API_KEY`를 fallback으로 지원
- 기존 `Dvely Deploy to GitHub Pages` webhook event를 계속 처리
- 진행 중인 기존 배포는 `dvely-deploy.yml` workflow run 조회로 fallback
- 서버 재시작 시 기존 `dvely.agent`, `dvely.userId` Docker label도 복구
- 기존 DB 데이터와 Flyway migration은 변경하지 않음

별도 rename 계획(2026-07-17 재확인, 여전히 미착수):

- `com.example.dvely` package, `DvelyApplication`, Gradle root project명은 대규모 기계적 변경으로 별도 수행한다. 코드 패키지는 여전히 `com.example.dvely`이며 브랜드 문서(Qeploy)와 코드 패키지명이 의도적으로 이중 상태다. rename은 계속 의도적으로 연기한다.
- 로컬 DB명, key 파일 경로, 과거 migration comment는 운영 경로와 이력 확인 후 변경
- package/project rename 전 배포 artifact명, 로그/metric key, 외부 연동 참조를 조사하고 단계적 deprecation 기간 정의

## 4.9 P2: Domain 기능 정확성

상태: 완료 (2026-06-14)

적용:

- 실제 registrar 검색이 아닌 `.app`, `.dev` 구매형 후보를 검색 응답에서 제거
- DomainBinding에 `hostingTarget`, 실제 `httpsEnforced`, 인증서 상태와 만료일 추가
- 기존의 항상 true였던 HTTPS 값은 V20에서 미확인 상태로 초기화하고 재검증 시 실제 값 저장
- GitHub Pages API의 custom domain, `https_certificate`, `https_enforced` 상태 조회
- 인증서가 활성화되면 GitHub Pages HTTPS 강제 적용 자동 활성화
- GitHub Pages 도메인 설정과 workflow 재실행을 `DomainHostingAdapter`로 분리
- 요청의 `GITHUB_PAGES`, `AWS`, `GCP` 배포 대상을 명시적으로 저장
- 아직 cloud 배포 adapter가 없는 AWS/GCP 요청은 작업 생성 전에 미지원 오류 반환
- 직접 도메인 연결과 해제 API를 Agent task 제출 방식으로 변경
- 프로젝트 Domain Approval 정책이 켜져 있으면 연결/해제 모두 승인 후 실행
- Domain Agent task에 도메인 유형, 배포 대상, DNS 검증 방식, 삭제 operation 보존
- Domain 목록/상세와 Overview에 배포 대상, HTTPS, 인증서 상태 제공
- 검색, 승인 제출, adapter 선택, 인증서/HTTPS 갱신, migration 회귀 테스트 추가

운영 한계:

- AWS/GCP 실제 domain adapter는 해당 cloud 배포 adapter가 추가된 뒤 연결한다.
- registrar 구매와 www/apex redirect 정책은 아직 지원하지 않는다.

## 4.10 P2: Webhook 완성

상태: 완료 (2026-06-14, PR #31에서 delivery 재시도/저장소 동기화 최종 정리)

적용:

- `X-GitHub-Delivery` GUID를 PK로 저장해 동일 delivery 중복 처리 방지
- 서명 검증 후 `webhook_deliveries` queue에 저장하고 즉시 `202 Accepted` 반환
- DB claim, lease, 만료 lease 복구로 다중 인스턴스 중복 실행 방지
- 처리 실패를 오류 메시지와 시도 횟수로 기록하고 backoff 후 최대 5회 재시도
- 지원하지 않는 이벤트를 `IGNORED`, 성공 이벤트를 `COMPLETED`, 소진 실패를 `FAILED`로 기록
- 기본 브랜치 push로 repository health와 최신 commit SHA, 메시지, 작성자, 시각 동기화
- `vN` tag push로 최신 repository version 동기화하고 늦은 낮은 버전 이벤트의 downgrade 방지
- merged pull request로 기본 브랜치의 merge commit snapshot 동기화
- installation 삭제 시 사용자 installation ID와 App token 제거
- installation 중단 시 App token 제거, 삭제/중단 프로젝트 repository health를 `ACCESS_DENIED`로 갱신
- installation 생성, 복구, 권한 승인 시 installation ID 유지 및 repository health 재확인 상태로 전환
- 기존 `workflow_run` 정확 매칭 처리를 delivery worker로 통합하고 실패 예외를 retry 대상으로 전환
- GitHub API 장애 시 commit 조회는 저장된 webhook snapshot으로 fallback
- Overview에 배포 버전과 별도로 최신 GitHub `repositoryVersion` 제공
- 서명, 중복 제출, retry, push, tag, merge, installation, workflow 매칭, migration 회귀 테스트 추가

운영 한계:

- 완료 delivery 보관 기간과 정리 scheduler는 운영 보존 정책 확정 후 추가한다.
- `installation_repositories`의 저장소별 추가/제거 동기화는 현재 installation 전체 상태 범위에 포함하지 않는다.

## 4.11 P2: API와 설정 품질

상태: 완료 (2026-06-15, PR #31/#32에서 응답 계약과 프로젝트 생성 흐름 정합화)

적용:

- 일반 JSON 성공 응답을 `status`, `code`, `message`, `data` 공통 envelope로 자동 변환
- validation, 인증/인가, not found, method not allowed, conflict 오류를 공통 오류 계약으로 통일
- Project/Chat 모듈별 예외 wrapper 제거와 Agent/PreviewSession 빈 오류 응답 정리
- redirect, webhook, preview byte proxy, SSE, `204 No Content`는 프로토콜 응답을 그대로 유지
- CORS origin과 origin pattern을 `qeploy.cors` profile 환경설정으로 이동
- dev/local은 localhost origin을 기본 제공하고 prod는 환경변수로 명시하도록 분리
- Project 생성 시 blank/template과 fast/quality 값을 검증·정규화
- 생성된 Project ID에 연결된 CODE Agent task를 제출하고 task/승인 정보를 `202 Accepted`로 반환
- template은 지정 유형을 초기 생성 지시에 반영하고 quality/fast에 따라 생성 품질과 provider를 선택
- 기존 GitHub 저장소 가져오기는 repository 연결 흐름을 유지하고 ZIP import는 3.1 후속 범위로 분리
- 공통 응답 MVC, CORS, 생성 Agent plan, Auth 외부 port와 token rotation 테스트 추가
- Agent/CloudConnection/PreviewSession 소유권 및 webhook 서명 실패 회귀 테스트 확대

## 4.12 P2: Agent 도메인 모듈화와 실행 안정성 (PR #33, 2026-06-16 병합)

상태: 완료

적용(`agent/unhak` → `main` 병합, PR #31의 Approval/Change/영속 Agent 변경과 충돌 정리 포함):

- Agent 제출 흐름을 `AgentFacade`로 분리하고 conversation/approval 결과를 함께 유지
- Docker 포트 바인딩 누락과 컨테이너 제거 예외 흐름 보강(`DockerContainerService`)
- `TaskStore` 입력 제출에서 blank/중복 입력 방어
- PreviewSession/Change API 기준으로 오래된 `SessionDiffService`, `UserContainerRegistry` 등 레거시 경로 제거
- facade, Docker, TaskStore, Controller 대상 회귀 테스트 추가
- README에 Approval/Change/Preview 모듈 반영

## 4.13 P1: Environment/Secrets, Preview 운영, Repository Settings (ROADMAP U3·U4·U5)

상태: 완료 (2026-07-18, PR #44/#47/#46 머지)

적용: §2.15, §2.16, §2.17 참고.

남은 연결(§3.0·§3.5 참고):

- ~~Environment/Secrets 값의 Docker **Preview** 주입~~ → **완료**(`PreviewEnvComposer`)
- ~~Environment/Secrets 값의 **Deployment** 주입~~ → **완료**(`BackendDeployRunner.assembleEnv`, 스코프 누출은 #415 로 수정)

외부 공개 URL 차단(BI-081)은 G1(컨테이너 포트 노출, §2.26)과 게이트웨이 인가 강화(G2/G4, Issue #77, §2.30)까지 완료했다.

## 4.14 P1: 배포 실패 복구 + 인프라 설정/Standalone 승인 (ROADMAP U6·U7)

상태: 완료 (2026-07-18, PR #50/#51 머지)

적용: §2.18(배포 실패 복구), §2.19(인프라 설정+standalone 승인) 참고.

남은 연결:

- 배포 취소 API, 동일 프로젝트 queue 직렬화(§3.9) — 여전히 없다
- ~~실제 AWS 프로비저닝과 인프라 설정 연결~~ → **완료**(워커 9개, §3.11). **GCP adapter 와 IaC plan/apply 는 여전히 없다**

## 4.15 P1: Project 동시 쓰기 lost-update 해소 (Issue #45)

상태: 완료 (2026-07-18, PR #52 머지)

적용: §2.20 참고.

남은 연결: 없음. `repository` 연결/해제, webhook head-sync, 배포 상태 반영 등 Project를 쓰는 모든 경로에 낙관적 잠금이 공통 적용되었다.

## 4.16 P1: Cost & Budget, Cloud Ops Agent (Issue #53·#54)

상태: 완료 (2026-07-18, PR #58/#59 머지)

적용: §2.21(Cost & Budget), §2.22(Cloud Ops Agent) 참고.

남은 연결:

- 실제 AWS/GCP 프로비저닝(§3.11) — 비용/운영 기능 모두 "desired state를 계산/조작"하는 수준이며 실제 클라우드 리소스는 없다
- RESOURCE_SCALING/AUTOSCALING_CHANGE/RESOURCE_CLEANUP 실행(§3.12) — 현재는 감지·거부만
- Cost/CloudOps 리뷰에서 파생된 후속 이슈 #55(오케스트레이션 하드닝)는 아직 착수 전. #56(결과 승인 2단계)은 §4.17에서 완료
- Audit Log(EPIC 17 나머지)는 완료(2026-07-25, Issue #74/PR #75, §2.25/§4.20 참고)

## 4.17 P1: 결과 승인 2단계 게이트 (Issue #56)

상태: 완료 (2026-07-18, PR #61 머지)

적용: §2.23 참고. PRD §15.2도 사용자 확정에 따라 함께 개정(정본 예외).

남은 연결:

- Issue #62: 결과 승인 리뷰의 Low 등급 잔여 항목(B3 락 순서 통일은 §2.24에서 함께 해소, 나머지는 축소된 범위로 남음)
- Issue #57: E2E 결함 H1·M3는 §2.6에서 완료

## 4.18 P1: Agent 오케스트레이션 동시성/복구 하드닝 (Issue #55)

상태: 완료 (2026-07-18, PR #63 머지)

적용: §2.24 참고.

남은 연결:

- Issue #62: 결과 승인 리뷰 Low 등급 잔여(B3는 §2.24에서 해소, 나머지 축소 범위 미착수)
- Issue #64: 배포 재시도(retry) TOCTOU 경합(아직 착수 전, 세부 사항은 Issue 본문 참고)
- 🔴 `U-sec`: 실 OpenAI API 키 등 민감정보의 env 이관(사용자 승인 전까지 보류)
- Audit Log(EPIC 17 나머지)는 완료(2026-07-25, Issue #74/PR #75, §2.25/§4.20 참고)

## 4.19 P2: task 응답 retryable·pendingApprovalId 정합 (Issue #57)

상태: 완료 (2026-07-19, PR #65 머지)

적용: §2.6 참고. QA `full-api-conformance-report.md`의 H1/M3 결함을 동일 근본 원인으로 함께 해소.

남은 연결: 없음.

## 4.20 P1: 감사 로그(Audit Log) 도메인 (Issue #74, BACKLOG EPIC 17 BI-188~192)

상태: 완료 (2026-07-25, PR #75 머지, V30)

적용: §2.25 참고. 리뷰 `.agent-team/10-review/ad-audit-review.md`(Thomas, APPROVE — Blocking/High 0건, Medium 1건·Low 3건은 같은 PR 후속 커밋에서 정리 완료).

남은 연결:

- BI-195(권한 최소화)는 부분 완료 — GitHub App 설치 권한 재검토, G5(컨테이너 `/tmp/.git-credentials` 평문 개선)는 보안 성격의 별도 후속으로 분리(§2.25, `ROADMAP.md` "이후 백로그" 참고). 아직 이슈 미신설
- 계정 수준 감사(GitHub App installation 이벤트, 로그인 이력)와 `/me/audit-logs`는 이번 단위 범위 밖
- 환경변수 변경의 audit 편입은 제외 유지(`environment_variable_histories` 자체 이력으로 충분하다고 판단)
- EPIC 18 성공률 지표(BI-196~201, §3.14)는 감사 로그를 원천으로 활용할 수 있으나 별도 단위

---

## 4.21 P1: 외부 AI 코딩 에이전트 개인계정 연동 — BYOK (Issue #242)

상태: 머지 준비 완료 — PR #245, CI 성공, MERGEABLE. 브랜치 `danto/coding-agent-byok`, 커밋 10개, V45.

무엇: 사용자가 자기 공식 API 키를 등록하면(BYOK) 그 키로 Claude Code / Codex CLI 를 격리 컨테이너에서 헤드리스 실행한다. 설계 `docs/byok-coding-agent-design.md`, 요구사항 `srs.md`, API `api.md` §16.

왜 BYOK 인가: 구독(Pro·Max·Plus) 자격증명을 제3자 제품에 임베딩하는 것은 Anthropic 이 공식 금지(2026-02-20 명문화, 04-04 시행)하고 OpenAI 도 미지원이다. 구독 OAuth 토큰은 헤드리스에서 갱신되지 않아 10~15분 후 401 이 난다. BYOK 는 두 벤더 모두 명시적으로 허용·권장하며 사용량이 사용자 계정으로 직접 청구된다.

구현 요약:

- `aiaccount` 도메인 신설(`ai_provider_credentials`, V45). 키는 기존 `AesEncryptor` 로 at-rest 암호화, 조회는 전부 userId 스코프.
- `CodingAgentPort` + `agent.infrastructure.codingagent` 의 CLI 어댑터 2종(Claude Code / Codex), 전용 이미지 `docker/coding-agent/Dockerfile`.
- `AiProvider` 에 `CLAUDE_CODE`·`CODEX` 추가. `credentialVendor()` 가 실행 모드→벤더 매핑을 한 곳에 모아 "사용자당 벤더당 키 하나"를 유지한다.
- 엔드포인트 3개(`/api/v1/ai-credentials`). 평문 키는 어떤 응답에도 없다.

남은 연결:

- ~~**CODE 스텝 배선 미완**~~ **(2026-09-11 배선 완료, Issue #325)**: 원래 문제는 이랬다 — `CodeAgentService` 의 루프는 이미 떠 있는 프리뷰 컨테이너 안에서 툴을 돌리는데, 코딩 에이전트는 자기 컨테이너에 호스트 체크아웃을 마운트한다. 워크스페이스 모델이 달라 다리를 놓는 것이 별도 단위다. 그때까지 CODE 스텝은 해당 제공자를 거절한다.
- **SRS FR-4(등록 시 키 유효성 실검증) 보류**: 실검증은 사용자 키를 기존 HTTP 클라이언트에 흘려야 하는데, 그 클라이언트들은 배포 키(`AiProperties`)에 묶여 있고 병렬 작업의 핫파일이다. 설계에서 "기존 HTTP 클라이언트 BYOK" 를 후속으로 분리해 둔 것과 같은 이유로 함께 미룬다.
- ~~CLI 비대화 인자 실측 미완~~ → **실측 완료(2026-09-05)**. 이미지를 빌드해 실제로 돌려 확인했다(Claude Code 2.1.260 · codex-cli 0.153.2). `claude -p` · `codex exec` 는 맞았으나 **Codex 인증 방식이 틀려서 코드를 고쳤다** — `codex exec` 는 `OPENAI_API_KEY` 를 읽지 않고(401 Missing bearer) `codex login --with-api-key`(stdin) 선행이 필요하다. 러너에 로그인 단계 + stdin 지원을 추가하고, 로그인 실패 시 에이전트를 돌리지 않고 즉시 반환하도록 했다. `codex exec` 가 git 저장소 밖을 거부하는 것도 확인(워크스페이스가 clone 이라 자연 통과, `--skip-git-repo-check` 는 기본값에 넣지 않음).
- **Claude Code 실행 인자 정리(2026-11-04, #596)**: `claude -p` 는 저장소의 훅·env 블록·`.mcp.json` 을 신뢰 확인 없이 실행하고 쓰기를 전부 거부했다. 지금은 `claude --bare -p --permission-mode acceptEdits --permission-prompts none --setting-sources user --max-turns 40 --no-session-persistence --max-budget-usd 3`(dev·prod yml 기본값도 같게 — 예전엔 yml 이 `claude,-p` 로 덮어써 코드 변경이 배포에 안 닿았다). 이미지에 bash 추가 — 없으면 Claude Code Bash 도구가 "No suitable shell found" 로 죽는다(#242 부터 운영에서도). 실측 기록 `docs/byok-coding-agent-design.md`.
- **Codex 경로 end-to-end 검증 완료(2026-09-05)**: 사용자가 넣어준 유효 OpenAI 키로 `codex login`(stdin) → `codex exec --model gpt-5.6-luna` → exit 0, 에이전트 응답 "OK". 모델은 별도 설정(`qeploy.coding-agent.codex.model`)으로 빼고 기본값을 최저 등급 `gpt-5.6-luna`로 잡았다(같은 프롬프트 실측: luna 9,692 vs CLI 기본 sol 11,203 토큰, 답 동일).

**배선(2026-09-11)** — `CodingAgentWorkspaceBridge` 가 두 워크스페이스 모델을 잇는다. 프로젝트를 컨테이너 밖 호스트 디렉터리로 꺼내고, 에이전트가 거기서 고치고, 되돌려 넣는다.

- **`node_modules`·`.git` 은 어느 방향으로도 나르지 않는다.** 수만 개 파일이고 반대편에서 다시 만들 수 있다 — 나르면 복사가 실행 전체를 지배한다. 되돌려 넣은 뒤 컨테이너에서 `npm install` 을 다시 돌린다(에이전트가 자기 컨테이너에 깐 것은 그 컨테이너와 함께 사라졌고, `package.json` 에 새 의존성이 붙었을 수 있다).
- **되돌려 넣기 전에 컨테이너 쪽을 비운다.** Docker 의 copy 는 덮어쓸 뿐 지우지 않아, 에이전트가 지운 파일이 살아남아 "지운 줄 아는 코드" 와 함께 빌드된다. `node_modules` 만 남긴다 — 유일하게 안 나른 것이라 유일하게 지우면 안 되는 것이기도 하다.
- **실패하면 아무것도 되돌려 넣지 않는다.** 타임아웃이 특히 그렇다 — 절반만 적용된 체크아웃을 넣으면 프리뷰가 그걸 빌드해 결과인 것처럼 보여준다. 컨테이너를 그대로 두면 실패가 깨끗해 재시도가 된다.
- **egress 허용 목록에 `registry.npmjs.org` 를 더했다.** 의존성을 못 까는 에이전트는 없는 패키지를 import 해 놓고 끝났다고 말한다. 잘 알려진 호스트에 POST 할 수 있게 되는 것이 대가다.
- **제공자 목록은 사용자 키로 갈린다.** `GET /agent/ai-providers` 가 서버 키가 아니라 **호출자가 등록한** 크리덴셜을 보고 코딩 에이전트를 넣는다. 모델·thinking 은 CLI 소관이라 빈 목록으로 오고, 지정하면 400 이다.

> **`DockerClient` 는 스프링 빈이 아니다.** 브리지가 그걸 주입받게 썼다가 컨텍스트 로드가 통째로 깨져 테스트 82개가 죽었다(`NoSuchBeanDefinitionException`). `DockerContainerService` 가 자체 생성해 들고 있으므로 디렉터리 복사를 거기 붙이고 그것만 주입한다.

- **Claude Code 경로는 인증·전송까지만 검증**: 계정 잔액 부족("Credit balance is too low")으로 모델 응답까지는 미확인. 어댑터가 exit 1 을 failed 로 정확히 매핑하는 것은 확인. 유효 키 확보 시 마지막 한 단계가 남는다. `ROADMAP.md` 의 `U-sec` 과 인접. **탈출구인 `--allow-dangerously-skip-permissions` 는 root 에서 거부되므로**(실측), 필요한 것으로 판명되면 비-root 사용자 추가와 bind mount 소유권 처리가 선행되어야 한다. 휴면 인프라라 지금은 사용자에게 닿지 않으며 CODE 스텝 배선 전에 반드시 검증할 것.
- **에이전트가 파일을 쓰려면 Codex 자체 샌드박스를 우회해야 한다(실측)**: bubblewrap 이 user namespace 를 요구하는데 우리 컨테이너는 cap-drop ALL + no-new-privileges 라 뜨지 못하고 셸 툴 호출이 전부 exit 1 로 죽는다. 조용한 실패다 — exit 0 으로 성공을 보고하면서 파일을 하나도 만들지 않았다. `--dangerously-bypass-approvals-and-sandbox` 를 codex 기본 argv 에 넣어 해결(플래그 문서가 이 경우를 가리킨다: 외부에서 이미 샌드박싱된 환경 전용). bubblewrap 은 시험 후 제거 — 우리 격리 아래서는 넣어도 동작하지 않고 어느 경로에서도 쓰이지 않는다.
- **마이그레이션 번호 두 번 밀림(V43→V44→V45)**: develop 이 V43(#241)·V44(#244)를 연속 선점. git 이 잡아주지 않고 CI 의 머지 커밋에서 Flyway 만 죽는 종류라, 규칙을 "착수 시 예약"에서 "머지 직전 확정"으로 바꿈.
- **Java 경로 실측으로 잡은 결함(2026-09-05)**: 게이트형 통합 테스트(`CodexCliAdapterIntegrationTest`, `-Ddocker.it=true`+`QEPLOY_IT_OPENAI_API_KEY`)를 러너→어댑터에 그대로 통과시키자 `AsynchronousCloseException`. docker-java **OkHttp 전송이 exec stdin 하이재킹을 미지원**(수작업 `docker exec -i` 검증은 이 경로를 안 탔음). 수정: stdin 대신 archive 업로드 API 로 `/run/qeploy/stdin`(0600) 스테이징 + 상수 래퍼 `"$@" < file; rm -f file` (argv 는 위치 인자, 무보간). 통합 테스트 통과(로그인→실행→파일 생성→컨테이너 잔존 0). 이 테스트가 "exit 0 인데 아무것도 안 함" 류 조용한 회귀를 고정한다.
- 변형 B(클라이언트측 키 보관 + 확장/WebSocket)는 범위 밖.

---

## 4.22 P1: 에이전트용 개인 액세스 토큰 PAT (Issue #304)

상태: **머지 완료** (2026-09-10, develop `d8237b7`). V60 — 착수 때 V56 이었는데 develop 이 V56~V59 를 가져가는 사이 세 번 밀렸다.

무엇: 브라우저 JWT 가 1시간이라 헤드리스 클라이언트(MCP 서버·CLI·CI)가 쓸 장수명 자격이 없었다. PAT 로 채운다. MCP·CLI 단위(PRD 부록 A-2, `srs.md` §B)의 유일한 선행 요건이다.

- `apitoken` 도메인(V60). **해시만 저장**하고 평문은 발급 응답에서 1회만 노출한다 — §4.21 의 BYOK 키와 달리 벤더에 전달할 일이 없어 비교만 하면 된다.
- 기존 `JwtAuthenticationFilter` 가 `qp_` 접두사로 분기. 기존 JWT 경로는 테스트로 불변을 고정했다.
- 스코프는 HTTP 메서드로 강제(READ 는 GET 만, 변경 메서드는 403).
- **WRITE 도 모든 쓰기가 아니다(Issue #453, 2026-10-15).** PAT 로 통과하는 쓰기는 허용 목록 일곱 개뿐이다 — 배포 생성(`POST /projects/{id}/deployments`)·재시도(`POST /deployments/{id}/retry`), 환경변수 추가(`POST /projects/{id}/environment-variables`)·수정(`PATCH .../environment-variables/{variableId}`), 도메인 추가(`POST /projects/{id}/domains`), 내 기기 공유 만들기(`POST /device-shares`)·끝내기(`DELETE /device-shares/{id}`, #652). 나머지 쓰기(승인 결정, 토큰 발급·폐기, AI 키, 클라우드 연결, 삭제 등)는 403 "이 작업은 개인 액세스 토큰으로 할 수 없습니다". 브라우저 JWT 는 영향이 없다
  - 그 전에는 WRITE PAT 가 브라우저와 같은 권한이었다. "승인·삭제는 에이전트에 노출하지 않는다"가 MCP 가 도구를 안 만든 것으로만 지켜졌고, 셸이 있는 에이전트는 저장된 토큰으로 승인을 스스로 누르거나 PAT 로 PAT 를 재발급할 수 있었다
  - 거부 목록이 아니라 **허용 목록**이다(`JwtAuthenticationFilter.PAT_WRITABLE`, `METHOD 경로` 정규식). 새 엔드포인트는 누군가 열기 전까지 닫혀 있다. `agent-tools/packages/client` 의 쓰기 호출이 목록 밖으로 나가면 `JwtAuthenticationFilterTest` 가 깨진다 — 에이전트에 쓰기를 새로 열 때는 이 목록에 한 줄을 더한다
  - **미실측**: dev/운영에서 실제 WRITE PAT 로 403 을 확인하지는 않았다(사용자 토큰 필요 — `ROADMAP.md` 2026-10-20 "남은 것")
- 엔드포인트 3개(`/api/v1/api-tokens`). `api.md` §18.

**실 서버 검증 완료**: 로컬 기동 후 실제 HTTP 로 10가지 경우 전수 확인 — 발급·목록·폐기, 발급 토큰의 실제 동작, READ 토큰의 쓰기 403, 만료·폐기·미상 토큰의 401 동일화, 목록 응답에 평문 부재, 만료 상한 400. 검증용 사용자·토큰은 정리했다.

> 이 과정에서 잡은 것은 코드 결함이 아니라 **내 검증 스크립트의 오류**였다(응답 봉투를 벗겨진 형태로 파싱). 코드는 처음부터 맞았다.

---

## 4.26 P1: 성능·비용 전면 개선 — 10개 단위 (2026-09-11, Issue #335~#345)

백엔드 전체를 다섯 영역(스키마·인덱스 / 쿼리패턴·JPA / 스케줄러·스레드풀 / 외부비용 / 요청경로)으로 나눠 코드 실측 감사한 뒤, 10개 단위로 나눠 3차에 걸쳐 처리했다. 계획 원문은 `.agent-team/00-plan/perf-cost-plan.md`(gitignore).

### 대표 수치 (전부 실측, 추정 아님)

| 지표 | 전 | 후 | 단위 |
|---|---|---|---|
| 유휴 DB 쿼리(사용자 0·작업 0) | 1,904/분 | **65/분** (10단위 전부 머지 후 실측, 90초 창) | U5 (#350) 주도 |
| 프로젝트 개요의 변경 목록 200행 | 97,522,183 B / 488ms | **20,819 B / 71ms** | U6 (#353) |
| 웹훅당 `projects` 조회 | `ALL` 19,109행 | **`ref` 1행** | U3 (#347) |
| 실제로 열리는 동시 SSE 스트림 | 2 / 5 | **5 / 5** | U4 (#352) |
| SSE 스트림 1개당 SELECT | 177/분 | **10/분** | U4 (#352) |
| 프리뷰 자산 20건 로드 시 세션 UPDATE | 20회 | **0회**(스로틀 안) | U7 (#355) |
| CODE 10라운드 전송 중 캐시 접두 | — | **82.4%** | U8 (#354) |
| 120턴 대화 요청 본문 | 41,571 B | **7,131 B** | U8 (#354) |
| 외부 무응답 시 스레드 점유 | 무한 | **5~60초** | U1 (#349) |
| 스케줄러 스레드 | 1개(잡 29개 직렬화) | 6개 | U0 (#346) |

### 단위별

| 단위 | 이슈 | PR | 한 줄 |
|---|---|---|---|
| U0 설정 | #335 | #346 | 운영 SQL 로그 차단 · 스케줄러 스레드 1→6 · graceful shutdown · 응답 압축 |
| U1 HTTP | #336 | #349 | 공용 `RestClient` + 경로별 타임아웃 · GitHub App 키/토큰 캐시 |
| U2 트랜잭션 | #337 | #351 | 트랜잭션 안에서 외부 I/O 를 기다리던 8지점 분리 |
| U3 스키마 | #338 | #347 | 인덱스 13테이블 · 보존 정책 5건 · 죽은 구조 제거(V61·V62) |
| U4 SSE | #339 | #352 | 이벤트 구동 + 가상 스레드 |
| U5 워커 | #340 | #350 | 적응형 백오프 + recover/claim 트랜잭션 병합 + **행별 격리 버그 수정** |
| U6 목록 | #341 | #353 | 프로젝션 · 커서 페이지네이션 |
| U7 프리뷰 | #342 | #355 | 세션 touch 스로틀 · 해시 자산 캐시 · 스트리밍 |
| U8 LLM | #343 | #354 | **토큰 계측 신설**(V63) · prompt caching · 대화 윈도우 |
| U9 프로비저닝 | #344 | — | **unhak 인계**(STS·SDK 클라이언트 캐시, ECR lifecycle) |
| U10 요청경로 | #345 | #348 | §2.34 참조 |

### 이 작업에서 드러난 사실 (다음 사람을 위해)

1. **유휴 DB 비용의 99%는 SELECT 가 아니라 트랜잭션 의례였다.** 폴링 1회가 `SET autocommit=0` → SELECT → `COMMIT` → `SET autocommit=1` 로 왕복 4배가 된다. 워커 4종 × (recover+claim) = 폴링당 8 트랜잭션이 초당 반복됐다. 그래서 폴링 횟수를 줄이는 것이 SELECT 를 줄이는 것보다 효과가 크다.

2. **Spring Data 의 `IgnoreCase` 가 인덱스를 죽이고 있었다.** `upper(col) = upper(?)` 를 만들어 컬럼에 함수를 씌우는데, 이 저장소 컬레이션은 `utf8mb4_unicode_ci` 라 **`IgnoreCase` 없이도 대소문자를 이미 무시한다.** 즉 효과 없이 인덱스만 못 타게 하고 있었다. 인덱스만 추가하면 안 고쳐진다 — 둘 다 필요하다.

3. **`*SchemaTest` 도 `ddl-auto: validate` 도 인덱스를 검증하지 않는다.** 인덱스 마이그레이션이 틀려도 테스트는 통과한다. 검증은 `EXPLAIN` 으로 해야 한다.

4. **전송 계층이 AWS SDK 의 전이 의존으로 암묵 선택되고 있었다.** `RestClient` 에 `requestFactory` 를 지정하지 않으면 Spring 이 클래스패스에서 고르는데 1순위가 Apache HttpClient5(`apache5-client`)였고, 그 기본 풀은 라우트당 5커넥션이다. 이제 JDK 로 명시 고정한다.

5. **`ThreadPoolExecutor` 는 큐가 가득 차야 코어를 넘긴다.** `agentEventExecutor` 가 core 2 / queue 100 이라 실질 동시 SSE 스트림이 2개였고, 3번째부터 최대 5분 큐 대기 후 FE 가 폴링으로 조용히 강등됐다.

6. **Connector/J 는 기본값에서 "바뀐 행" 이 아니라 "조건에 맞은 행" 수를 돌려준다**(`useAffectedRows=false`). 보존 스윕의 `UPDATE ... WHERE x IS NOT NULL` 에서 그 조건은 장식이 아니라 **반복 종료 조건**이다 — 없으면 이미 비운 행이 계속 매칭돼 무한 루프가 된다.

7. **`SIGNAL` 은 준비문 안에서 지원되지 않는다**(ERROR 1295). 마이그레이션에서 조건부로 실패시키며 메시지를 남기려면 존재하지 않는 테이블 이름에 사유를 담는 우회가 필요하다(V62 의 안전 게이트).

8. **(#618 추가) 보존 스윕을 기본 격리(REPEATABLE READ)로 돌리면 검사한 행 전부에 next-key 잠금이 걸린다.** 실측(런 10만·이벤트 60만): 비우기 배치 하나가 agent_runs 잠금 71,814개를 쥐었고, 그동안 실행 중 태스크의 완료 UPDATE(RUNNING→DONE)가 Lock wait timeout 으로 실패했다. `AgentRunRetentionStore` 두 메서드는 이제 READ COMMITTED 로 돈다(잠금 1,001개, 같은 UPDATE 0.65ms). 전제는 binlog ROW(MySQL 8.0 기본). 이벤트 DELETE 는 `created_at < cutoff` 조건과 `idx_agent_run_events_created` 로 범위만 읽는다 — 이벤트 자신도 보존 기간을 넘겨야 지운다(경계의 몇 건은 다음 스윕).

### 되돌리는 법

전부 설정으로 되돌아간다: `spring.task.scheduling.pool.size`(U0) · `qeploy.worker.poll.max-delay-ms`(U5, 1000 이면 이전 동작) · `qeploy.auth.revoked-token-cache.not-revoked-ttl=0`(U10) · `qeploy.ai.failure-analysis.provider/model`(U8) · `qeploy.ai.code-agent.max-task-tokens=0`(U8 예산 상한 해제).

---

## 4.25 P1: 보안 감사 — 토큰 탈취·프리뷰 코드 실행 (2026-09-11)

두 위협을 코드로 감사하고 확정된 것만 고쳤다.

### 확정 결함 1 — 프리뷰 컨테이너가 Qeploy API 에 닿았다

컨테이너 간 통신은 막혀 있었지만(`enable_icc=false`) **호스트로 나가는 길은 그 옵션과 무관하게 열려 있다.** 코드 주석도 그렇게 적고 있었다. 실측으로 확인했다 — 운영과 같은 격리 설정(`cap-drop ALL`·`no-new-privileges`·`qeploy-preview` 네트워크)의 컨테이너에서 호스트 리스너에 도달했다.

그 길 끝에 무엇이 있었나: Spring 이 `server.address` 없이 `0.0.0.0` 에 붙어 있었다. MySQL 은 이미 루프백에 묶여 있었고(설치 스크립트가 강제) 앞단엔 nginx 가 `127.0.0.1:8080` 으로 프록시한다 — 앱만 열려 있었던 것이다.

**수정**: `server.address: ${QEPLOY_BIND_ADDRESS:127.0.0.1}`. 검증은 바인딩 자체를 쟀다 — 수정 후 `java 127.0.0.1:8099`, 환경변수로 되돌리면 `java *:8099`. Linux 에서 컨테이너는 브리지 게이트웨이 주소로 도달하므로 루프백 소켓은 받지 않는다.

> macOS 의 Docker Desktop 은 호스트 루프백까지 프록시로 전달해서, 그 환경에서는 컨테이너가 여전히 닿는 것처럼 보인다. 운영(Linux)의 동작과 다르므로 그 결과로 판단하면 안 된다.

### 확정 결함 2 — 쓰기 토큰이 읽기 토큰만큼 오래 살았다

READ·WRITE 가 똑같이 기본 90일·최대 365일이었다. 유출됐을 때 할 수 있는 일이 다른데 수명이 같았다 — READ 는 소유자가 이미 볼 수 있는 것을 드러내지만, WRITE 는 배포하고 환경변수를 바꾸고 도메인을 붙인다. 그것도 헤드리스 클라이언트에서, 아무도 화면을 보고 있지 않은 채로.

**수정**: WRITE 는 기본 30일·최대 90일. READ 는 그대로. 거절 메시지에 스코프를 넣었다 — 365일을 요청하는 것은 그 토큰이 배포할 수 있다는 걸 알기 전까지는 합리적이고, "1~90" 만으로는 왜 답이 달라졌는지 알 수 없다.

### 구멍이 아니었던 것 (전수 확인)

- **소유권 검증은 제대로 되어 있다.** 프로젝트 스코프 리소스는 전부 `findByIdAndOwnerUserIdAndDeletedFalse` 계열로 거른다. `deploymentId`·`serverId`·`domainId` 처럼 프로젝트 스코프가 없는 경로도 마찬가지다.
- **토큰이 로그에 남지 않는다.** PAT 는 헤더 전용이고 값을 찍는 곳이 없다. 프리뷰 게이트웨이가 남기는 경로에도 accessToken 구간이 들어가지 않는다.
- **docker socket·바인드 마운트가 없다.** 자원 상한(메모리·swap·CPU·PID)과 exec 타임아웃 10분이 걸려 있고, 게시 포트는 루프백 전용이다.

**그래서 회귀 가드를 뒀다** — `ResourceOwnershipGuardTest`. 호출자가 준 ID 로 리소스를 꺼내면서 소유자를 확인하지 않는 메서드를 소스에서 찾아 실패시킨다. 확인이 private 헬퍼로 빠져 있는 경우까지 한 단계 따라간다(실제 코드가 그렇게 생겼다 — `retryDeployment` → `resolveProject`). 지키는 것은 현재 상태가 아니라 **다음에 추가될 엔드포인트**다. 결함을 일부러 주입해 잡히는 것까지 확인했다.

### 남은 것 — Issue #332 (unhak 인계, 2026-09-11)

프리뷰 컨테이너가 **root(uid 0)로 돌고**, egress 가 제한되지 않는다.

착수했다가 되돌렸다. 처음 세운 방법(root 로 워크스페이스를 만들어 넘기고 이후 exec 를 `--user node` 로)이 **실측으로 반증됐다** — `cap-drop ALL` 이 `DAC_OVERRIDE` 를 떼서 이 컨테이너의 root 는 파일 권한을 우회하지 못한다(`CapEff: c1`). 워크스페이스를 넘기는 순간 이후 root 명령이 전부 막히므로 **주인이 하나여야 한다.** 방향이 예상과 반대였다 — 문제는 node 가 root 파일을 못 쓰는 것이 아니라(그건 우회된다) root 가 node 트리에 못 쓰는 것이다.

목표 상태는 동작한다(적대적 postinstall 이 uid 1000 으로 돌고 `/etc`·`/usr/local/bin` 쓰기와 `apk add` 는 거부, git·npm 전 과정 정상). 다만 `createAndStartContainer`·`exec` 를 프리뷰와 빌드 컨테이너가 함께 써서, 기본 사용자를 뒤집으면 AWS 가 필요해 여기서 돌려볼 수 없는 배포 경로까지 영향을 받는다.

**unhak 에게 넘겼다.** 위험한 부분이 전부 프리뷰 런타임이고 JAVA_FULLSTACK 경로는 이쪽에서 재보지 못한 유일한 곳이다. 이슈 본문을 인계 문서로 다시 썼다 — 확정 제약, 목표 상태 실측, 4단계 순서(빌드 컨테이너 분리부터), 함정 3건(컨테이너 재사용 시 root 소유 빌드 로그, 빌드가 git 자격증명을 못 물려받게 되는 것, JAVA_FULLSTACK 미검증).

---

## 4.24 P1: 발행 경로를 러너에서 확정하고, 빈 사이트를 배포하지 않는다 (Issue #330)

상태: 완료 (2026-09-11).

**조용한 실패가 문제였다.** 빌드가 산출물을 안 만들어도 404 복사는 `|| true` 로 넘어가고, custom domain 스텝의 `mkdir -p` 가 **빈 디렉터리를 만들어**, 발행 액션이 그걸 올렸다. 실패한 스텝이 하나도 없는 채로 사이트 전체가 404 가 된다 — 사용자는 어디를 볼지 알 수 없다.

- **발행 경로를 러너에서 확정한다.** `Resolve publish dir` 스텝이 `$GITHUB_OUTPUT` 에 쓰고 하류가 그걸 본다. 빌드가 어디에 냈는지는 설정과 프레임워크 판본에 달려 있어 워크플로를 만드는 시점에는 확실히 알 수 없다.
- **산출물 검증이 `mkdir -p` 보다 앞에 있다.** 순서가 반대면 검증이 보는 것은 이미 만들어진 빈 디렉터리다.
- **Nuxt 는 실물을 가리킨다.** `nuxi generate` 는 `.output/public` 에 내고 `dist` 는 호환용 심볼릭 링크다(**Nuxt 4.5.2 실측** — 절대 경로 링크). 링크는 판본·설정에 따라 없을 수 있고 발행 액션이 따라간다는 보장도 없어, 두 불확실성을 함께 없앴다. `.output/public` 이 없으면 예전 값으로 떨어져 Nuxt 2 계열도 그대로 동작한다.
- **명시적으로 받은 발행 경로는 추측으로 덮지 않는다.**

검증: 실제 `nuxi generate` 산출물 배치에 대고 생성된 스텝을 돌렸고, 링크 없음·Nuxt 2 배치·산출물 없음·빈 디렉터리·정상 다섯 경우를 확인했다. 재현은 `scripts/verify-deploy-publish-dir.sh`.

> Nuxt 4.5.2 로 확인했다. Nuxt 5 는 아직 nightly 이고 산출물 배치가 또 달라질 수 있다 — `.output/public` 을 먼저 보는 지금 구조는 그 변화에 한 겹 덜 취약하다.

---

## 4.23 P1: 에이전트 연동 — MCP 서버 + CLI (PRD 부록 A-2)

상태: **머지 완료** (2026-09-10, develop `d8237b7`). PAT 와 한 PR 로 묶었다 — MCP 는 PAT 없이는 인증 자체가 성립하지 않아 따로 머지할 실익이 없다.

무엇: 사용자의 Claude Code·Codex 가 Qeploy 를 도구로 호출한다. §4.21(BYOK)과 호출 방향이 반대라 Qeploy 는 추론하지 않고 AI 자격증명을 보지도 중계하지도 않는다 — 컴플라이언스 이슈가 없고 이 경로의 AI 비용은 0 이다.

- `agent-tools/` 워크스페이스: `@qeploy/client`(REST 클라이언트, 봉투 해제·에러 번역), `@qeploy/mcp`(stdio MCP 서버), `@qeploy/cli`(`qeploy` 명령).
- **읽기 전용 도구 11개.** 되돌리기 어려운 조작(프로젝트·서버 삭제, 승인, 비용예산)은 앞으로도 노출하지 않는다. 도구 이름 집합을 테스트로 못박아 추가가 의도적 편집이 되게 했다.
- 인증은 §4.22 의 PAT. 서버가 READ 스코프에서 변경 메서드를 403 으로 막으므로 읽기 보장이 클라이언트 규약이 아니라 서버 강제다. WRITE 스코프도 서버의 허용 목록(쓰기 5개) 밖은 403 이다(#453, §4.22).
- API 실패는 프로토콜 예외가 아니라 **에러 결과**로 반환한다. 예외면 에이전트가 읽지 못하지만 결과면 모델이 읽고 대응한다(만료 토큰이면 재발급을 안내).

**실 stdio 검증 완료**: MCP 클라이언트로 실제 서버 프로세스를 띄워 initialize → tools/list(11개) → tools/call 왕복까지 확인. 없는 프로젝트는 에러 결과, 토큰 미설정이면 종료코드 1 이고 안내가 stdout(프로토콜 채널)을 오염시키지 않는다.

**쓰기 도구 6개 추가(2026-09-08)**: deploy·retry·create_env·update_env·bind_domain·verification_guide. 방어가 세 층이다 — ① `QEPLOY_ENABLE_WRITES=true` 없이는 목록에 없다(기본값이 "시작할 수 없음") ② READ 스코프 PAT 는 서버가 403 으로 막는다(클라이언트 우회·플래그 무관, 실측 확인) ③ 기존 승인 게이트가 그대로다. MCP 표준 `destructiveHint` 를 붙여 클라이언트가 실행 전 사용자에게 묻게 했다 — 우리 산문을 에이전트가 읽어주길 바라는 대신 프로토콜 수단을 쓴다. 되돌리기 어려운 조작은 플래그와 무관하게 미노출이고 테스트가 그 부재를 못박는다.

실 stdio 검증(쓰기 포함): 기본 11개/활성 17개, READ 토큰의 배포 시도를 서버가 스코프 사유와 함께 거부, WRITE 토큰은 인가를 통과해 404 까지 도달(실제 배포는 트리거하지 않음). 검증 스크립트는 `agent-tools/e2e.mjs`.

**CLI(2026-09-08)** — MCP 를 못 쓰는 에이전트, CI, 사람용. 같은 클라이언트를 감싸므로 인증·스코프·오류 문장이 MCP 와 같다. 읽기 8개 + 쓰기 3개(`deploy`·`retry`·`env:set`).

- **종료 코드가 실질적 인터페이스다.** 0 성공 · 1 실패 · 2 사용법 · 3 인증. 인증을 따로 뺀 것은 토큰이 만료된 파이프라인과 빌드가 깨진 파이프라인이 서로 다른 대응을 요구하기 때문이다.
- **비대화형에서는 확인을 묻지 않고 거절한다.** CI 로그의 프롬프트는 답할 사람이 없어 러너 타임아웃까지 매달린다.
- **stdin 이 닫혀도 매달리지 않는다.** 종료된 스트림에서 `readline.question()` 이 resolve 도 reject 도 하지 않는 것을 실측하고, close 이벤트를 함께 기다려 "아니오" 로 떨어뜨렸다.
- **`env:set` 은 API 에 없는 upsert 를 만든다.** 중복 (프로젝트, scope, key) 생성은 409 라, 목록을 먼저 보고 생성·수정을 고른다. scope 는 필수다 — COMMON 스코프가 없으므로 기본값을 두면 의도하지 않은 환경에 쓰게 된다.
- **토큰을 옵션으로 받지 않는다.** 명령행 인자는 셸 히스토리와 `ps` 에 남는다.
- 표는 응답 모양이 어긋나면 원본 JSON 으로 물러난다. 이름이 바뀐 필드를 대시로 채운 표는 변화를 감춘다.
- `bind_domain` 은 CLI 에 넣지 않았다. 비동기이고 중간에 사용자가 DNS 레코드를 넣어야 끝나므로 한 번 실행하고 끝나는 명령의 모양이 아니다.

> **실 서버 검증이 mock 이 통과시킨 결함을 잡았다.** 배포 확인 프롬프트가 프로젝트 이름을 보여주도록 개요 응답의 `name` 을 읽었는데, `ProjectOverviewResponse` 에는 `name` 도 `projectId` 도 없다. 테스트 mock 이 없는 필드를 지어내 통과시키고 있었다. 이름은 목록 응답에만 있어 그쪽으로 고쳤고, mock 을 실제 응답 모양에 맞췄다.

재현: `agent-tools/e2e-cli.sh`(CLI), `agent-tools/e2e.mjs`(MCP). JS 테스트 60개.

**`qeploy login`(2026-09-10)** — 발급 창구를 CLI 안에 만들어 FE 의존을 끊었다. 도구를 다 만들어 놓고 열쇠만 없는 상태였다.

- 브라우저 JWT 를 한 번 받아 PAT 로 바꾸고 `~/.config/qeploy/config.json`(0600)에 저장한다. **CLI 와 MCP 가 같은 파일을 읽는다** — 에이전트는 `npx @qeploy/mcp` 로 실행되어 환경변수를 받을 자리가 없다.
- 환경변수가 파일을 이긴다(CI 가 설정한 토큰을 로그인 파일이 조용히 덮어쓰면 안 된다).
- 붙여넣은 것도 발급한 것도 화면에 찍지 않는다. ~~`qp_` 로 시작하는 값을 붙여넣으면 거절한다~~ → **#471(2026-10-20)부터 받는다**(아래).
- `logout` 은 로컬 파일만 지우고 그 사실을 말한다. 토큰 폐기는 PAT 로는 할 수 없고(#453 — 토큰 폐기는 허용 목록 밖) 웹에서만 된다.

**웹에서 발급한 PAT 를 그대로 받는다(Issue #471, 2026-10-20)** — 이 명령을 안내하는 곳이 PAT 를 발급하는 웹 화면인데, 거기서 "개발자도구에서 브라우저 토큰을 복사하라"고 하는 것은 우회로이고 피싱처럼 읽혔다.

- 붙여넣은 값이 `qp_` 로 시작하면 교환 없이 저장한다. 저장 전에 한 번 읽기 호출(`listProjects`)로 확인해, 오타·폐기된 토큰이 에이전트의 첫 호출이 아니라 여기서 실패하게 했다
- 그때 `--scope`·`--expires-in-days` 를 함께 주면 사용법 오류로 거절한다 — 스코프·만료는 발급할 때 정해졌고, 받아 놓고 무시하면 WRITE 를 받은 줄 알게 된다
- `qp_` 가 아니면 예전처럼 브라우저 JWT 로 보고 `--scope` 의 PAT 를 새로 발급해 저장한다. 토큰 옵션(`--token`)은 여전히 두지 않는다
- 코드 `agent-tools/packages/cli/src/commands.js`(`savePastedToken`), 테스트 `agent-tools/packages/cli/test/login.test.js`

> **브라우저 왕복이 아닌 이유(실측)**: `redirect_uri` 를 authorize 에도 토큰 교환에도 보내지 않아 GitHub 이 등록된 콜백 한 곳으로만 돌아온다. 기존 웹 콜백에 얹는 방법은 FE 가 `state` 를 검증해 브라우저에 남은 이전 state 하나로 튕긴다. #327 로 분리했다. `GITHUB_OAUTH_REDIRECT_URI` 는 선언만 되고 아무도 읽지 않는 죽은 설정이라는 것도 이때 드러났다.

실 서버 검증: 실제 HS256 JWT 로 로그인 → PAT 발급·0600 저장 → **환경변수 하나 없이** CLI 와 MCP(도구 11개, 실 API 왕복) 양쪽 동작 → logout 후 종료코드 2. JS 테스트 77개.

남은 것: FE 의 PAT 발급 화면(`Dvely_FE` #76)은 여전히 웹 사용자를 위해 필요하다. 다만 **개발자는 이제 FE 없이도 쓸 수 있다.** ~~npm 배포는 오픈소스 공개를 결정할 때~~ → **npm 공개 완료(Issue #451, 2026-10-19~20).** 공개 저장소 분리는 여전히 오픈소스 공개 결정 시점의 일이다(`agent-tools/README.md`).

**npm 공개(Issue #451)** — `@qeploy/client`·`@qeploy/mcp` 0.1.0, `@qeploy/cli` 0.1.1(각 `package.json`, cli 는 #471 로 올렸다). `npx @qeploy/cli`·`npx -y @qeploy/mcp` 가 레지스트리 실물로 동작한다(`ROADMAP.md` 2026-10-20). 스코프 없는 npm `qeploy` 는 남의 패키지라 어디에도 안내하지 않는다.

- 다음 버전부터는 GitHub Actions **Publish agent-tools to npm**(`.github/workflows/agent-tools-publish.yml`)으로 올린다. `workflow_dispatch` 로 사람이 누를 때만, `main`·`develop` 에서만 돈다. 인증은 npm Trusted Publishing(OIDC)이라 저장소에 npm 토큰이 없다. client → mcp → cli 순서로 올리고 이미 있는 버전은 건너뛴다
- Trusted Publisher 는 세 패키지 모두 등록됐고 2026-10-22 첫 실배포에 성공했다(provenance 포함, `ROADMAP.md`). npmjs.com 설정의 **"Allow npm publish" 를 켜 둬야 한다**(기본은 staged publish 만 — 꺼져 있으면 403 `OIDC permission denied for this action`). 새 버전은 패키지마다 레지스트리 반영이 몇 분 늦을 수 있다(mcp·cli 가 client 를 정확한 버전으로 고정하므로 그동안 `npx` 가 ETARGET). 손으로 올릴 때는 일반 터미널에서 한다(에이전트 셸에서는 `EOTP` 로 실패)
- `agent-tools/.gitignore` 가 lock 파일을 빼고 있어 워크플로는 `npm ci` 가 아니라 `npm install` 이다

---

# 5. 권장 구현 순서

`.notion/ROADMAP.md`가 단위(Unit) 단위 실행 순서의 SSOT다. 아래는 지금까지 진행해 온 Phase 이력이며, U1~U7·Issue #45·Cost & Budget·Cloud Ops Agent·Issue #56·Issue #55·Issue #57·Issue #74(Audit Log)·Issue #76(Preview 외부 노출 차단, BI-081/G1)·Issue #77(게이트웨이 인가, G2·G4)이 모두 완료된 이후 신규 작업은 ROADMAP의 "이후 백로그"(`BI-163~165` Project Settings 나머지)와 U-sec 단위를 따른다.


## 4.29 퍼블리싱 템플릿 — 카탈로그 + 씨딩 (Issue #318, PR-1~4)

**되는 것**

- 템플릿 저장소 `Dvely/qeploy-templates` 가 GitHub Pages 로 셋을 발행한다 — `catalog.json`(카탈로그 정본) · `t/<id>/`(데모) · `src/<id>.tar.gz`(씨앗). main 머지가 곧 발행이다
- 데모는 iframe 임베드 가능(2026-09-10 실측: 정상 문서에 `X-Frame-Options`·`CSP frame-ancestors` 없음)
- `GET /api/v1/templates`, `GET /api/v1/templates/{id}` — 인증 불필요. 서버는 카탈로그를 읽어 나를 뿐 **소스를 들지 않는다**
- 카탈로그는 10분 주기로 갱신하고, 갱신 실패 시 직전 목록으로 계속 응답한다(stale-while-error). 한 번도 읽지 못한 경우에만 `503 TEMPLATE_CATALOG_UNAVAILABLE`
- 프로젝트 생성 시 `templateType` 을 **정규화 후 카탈로그와 대조**한다. 없는 ID 는 400
- 참조 템플릿 3종: `landing-minimal` · `portfolio-grid` · `shop-single` (전부 vanilla·자기완결·외부 자산 없음)
- **씨딩**: 첫 CODE 스텝에서 씨앗 tarball 을 `/workspace/app` 에 푼다. 작업 디렉터리가 비었을 때만 — 두 번째 요청이나 저장소를 clone 해온 프로젝트는 건너뛴다(덮으면 사용자 작업물이 사라진다)
- 씨딩되면 CODE 지시문 앞에 템플릿 맥락이 붙는다: "이미 깔려 있다 · 스캐폴더를 돌리지 마라 · 이 부분이 내용이다(contentHints)". 시스템 프롬프트가 "프로젝트 없으면 스캐폴드" 로 시작하므로 그 판단을 추측에 맡기지 않는다
- 씨딩 실패는 조용히 넘어가지 않는다 — 실패하면 태스크를 실패로 닫는다. 그냥 진행하면 고른 것과 다른 결과물이 "성공" 으로 나온다
- 카탈로그의 `sourceUrl` 은 셸에 들어가기 전 형식 검증을 거친다(https + `.tar.gz`, 안전 문자만)

**아직 안 되는 것**

- FE 템플릿 갤러리 UI (별도 담당)
- 썸네일 자동 생성
- 실 사용자 e2e — 템플릿 선택 → 생성 → 프리뷰까지는 아직 실측 전이다

**배경**

이전에는 `startMode`/`templateType` 이 검증·저장되기만 하고 읽는 코드가 없었다. 사용자가 템플릿을 골라도 조용히 무시되고 백지 생성됐다. 설계는 `docs/template-architecture-design.md`.


## 4.27 프리뷰 게이트웨이 프록시 타깃을 컨테이너 IP 로 (Issue #358)

**되는 것**

- 프리뷰 컨테이너가 **호스트 포트를 발행하지 않는다.** 게이트웨이는 `preview_sessions.container_ip` 로 `http://{ip}:3000` 에 프록시한다
- 포트 할당·충돌·재할당 문제가 사라졌다 — 포트가 고정 3000 이고 주소로 가른다. #278(host_port 재할당)이 막던 자리가 원인째 없어졌다
- 배포 시점에 열려 있던 세션도 끊기지 않는다. `container_ip` 가 비어 있으면 게이트웨이가 첫 요청에서 컨테이너를 조회해 채운다(지연 해석)
- 컨테이너 재시작 후 주소 갱신은 `rebindContainerIp` 로 이어진다(#71 과 같은 경로, 원인만 포트 → IP 로 바뀜)

**노출면**

호스트에 열리는 포트가 하나도 없다. 브리지 대역은 호스트에서만 라우팅되고 컨테이너 사이는 `enable_icc=false` 가 막는다. 루프백 발행(BI-081/G1)보다 강한 상태다.

**왜 했나**

#332 4단계(egress 허용목록)가 이 구조에 막혀 있었다. egress 를 실제로 차단하려면 `--internal` 네트워크가 필요한데 **거기서는 포트 발행이 동작하지 않는다**(실측: 매핑이 생기지 않음). 반면 호스트는 컨테이너 IP 로 닿는다(200).

egress 와 한 PR 로 묶지 않은 이유는 게이트웨이가 #274(회수/self-heal)·#278(포트 재할당)·#281(레디니스 게이트)이 쌓인 자리여서다 — 함께 바꾸면 무엇이 깨졌는지 가려낼 수 없다.

**아직 안 되는 것**

- egress 허용목록 자체 (#332 4단계). 이 단위가 그 선행 조건을 푼 것이고, 네트워크를 `--internal` 로 바꾸는 것은 다음이다



## 4.28 프리뷰 egress 허용목록 (Issue #332 4단계) — 기본 비활성

**되는 것 (켰을 때)**

- 프리뷰마다 전용 `--internal` 네트워크. 프록시는 **컨테이너 하나**가 그 전부와 `bridge` 에 붙어 허용목록만 통과시킨다
- 격리가 `enable_icc=false` 보다 **강하다** — 서로 다른 네트워크라 라우팅 경로 자체가 없다(TCP·ICMP 모두 차단 확인)
- 게이트웨이는 무영향. `--internal` 네트워크의 컨테이너에도 호스트에서 IP 로 닿는다(#358 이 선행 조건이었다)
- 프록시 경유로 동작 확인: `apk`(root) · `curl` · `git clone` · `npm install`
- **프록시 컨테이너 안에서 tinyproxy 프로세스는 세션마다 하나씩 뜬다(Issue #466).** 프로세스마다
  그 세션 네트워크 쪽 프록시 자신의 IP 에만 `Listen` 하고(별칭 `qeploy-egress` 는 네트워크마다
  그 IP 로 풀리므로 프리뷰 쪽 환경변수는 그대로다), **`MaxClients` 도 세션마다 따로** 받는다
  (`qeploy.preview.egress.per-session-max-clients`, 기본 16 — ACK 2026 논문 KIPS_C2026B0295 에
  보고한 값과 같다). 접속 상한이 더는 전역이 아니다.

**왜 세션마다 프로세스를 가르는가 — 상한이 전역이면 가용성이 격리되지 않는다 (실측 E7, 2026-10-19)**

바뀌기 전에는 tinyproxy 프로세스도 하나뿐이라 `MaxClients` 가 **프록시 전체**에 걸렸다. 프리뷰 A 가
아무것도 보내지 않는 TCP 연결만 상한만큼 열어두면(권한·도구 불필요), 그동안 다른 모든 프리뷰의
설치 요청이 막혔다:

| 프리뷰 A 의 유휴 연결 | B 의 설치 요청(5회) |
|---|---|
| 0(기준선) | 5/5 |
| 50~60(상한 점유) | **0/5**(10초 타임아웃) |
| 해제 후 | 5/5 |

세션 간 **접근**은 네트워크 분리와 허용목록으로 이미 막혀 있었지만(프록시 경유 우회 10가지 전부 403), **가용성**은
격리돼 있지 않았다 — 접속 상한을 세션마다(프로세스를 나눠) 걸어 고쳤다. pids·메모리 상한의 산식·
기본값(실측 E8 기준)은 `PreviewEgressProperties` 의 `proxyPidsLimit`/`proxyMemoryMb` 문서를 참고.

프록시 컨테이너에는 모양 라벨(`qeploy.egressProxy.shape` = 세션별 모양 + pids·메모리 상한)이 붙는다.
떠 있는 컨테이너의 라벨이 다르면 재사용하지 않고 새로 만든다 — #466 이전 코드가 남긴 컨테이너는
`0.0.0.0:8888` 에 전역 tinyproxy 를 띄워 두고 있어서, 그대로 쓰면 세션 프로세스의 `IP:8888` bind 가
실패해 모든 프리뷰 생성이 막힌다(실측). 그래서 이 변경이 배포된 직후 첫 프리뷰가 컨테이너를 한 번
다시 만들고, pids·메모리 설정을 바꿨을 때도 같은 경로로 반영된다.

**왜 공유 네트워크가 아닌가 (실측)**

| | `icc=false` | `icc=true` |
|---|---|---|
| 허용 호스트(프록시 경유) | **000 막힘** | 200 |
| 컨테이너 간 | 차단 | **도달됨** |

`icc=false` 는 앱→프록시까지 막는다. 공유 네트워크로는 egress 필터링과 멀티테넌시 경계 중 하나만 된다.

**함께 바뀐 것 — 씨딩이 `wget` → `curl`**

busybox `wget` 은 프록시 CONNECT 터널링을 하지 않는다. egress 를 켜면 요청을 보내지도 않고 소켓을 닫아 tinyproxy 로그에만 흔적이 남는다. **모드에 따라 도구를 가르지 않고** 양쪽 다 `curl` 을 쓴다 — 조용히 갈라지는 경로를 만들지 않는다. 이 변경은 플래그와 무관하게 적용된다.

**아직 안 되는 것**

- **기본이 꺼짐이다.** 허용목록이 좁으면 빌드가 깨지고 그 실패는 사용자 프로젝트마다 다르게 나타난다 — dev 에서 정적·Node·JAVA_FULLSTACK 을 실제로 태워 목록을 확인한 뒤 켠다
- 고아 네트워크 정리는 컨테이너 회수에 얹혀 있다(`removeContainer` 가 라벨로 세션을 찾아 되돌린다). 컨테이너가 이미 사라진 뒤 남은 네트워크를 거두는 주기 작업은 없다
- 프록시 컨테이너가 죽어 `ensureProxyRunning` 이 재생성하면, 그 시점에 살아 있던 세션들의 tinyproxy 프로세스도 컨테이너와 함께 사라진다. 재연결(살아 있는 세션에 새 프로세스를 다시 붙이는 것)은 범위 밖이다 — 바뀌기 전과 같은 제약이다



## 4.30 프리뷰 컨테이너를 node 로 돌린다 (Issue #332 1~3단계)

**되는 것**

- 프리뷰 컨테이너의 기본 사용자가 `node`(uid 1000)다. 여기서 도는 것은 **사용자가 연결한 저장소의 코드**이고(`npm install` 의 postinstall·빌드 스크립트), 그것이 root 로 돌던 것을 내렸다
- 워크스페이스는 생성 시점부터 `node` 소유다. `HOME=/home/node` 를 함께 준다 — 없으면 npm 캐시와 `git config --global` 이 root 홈을 쓰려다 죽고, **빌드가 아니라 설정 파일 때문에 실패해 원인이 로그에 안 남는다**
- root 가 필요한 것만 표시한다: `installPackages`(apk 전용, root 고정) · nginx 기동/종료 · 생성 직후 `mkdir`+`chown`
- **빌드 컨테이너는 그대로 root** 다. `ContainerRole` 로 역할을 가른 이유가 이것이고, 덕분에 배포 파이프라인은 한 줄도 바뀌지 않았다

**확정된 제약 — 이것이 설계를 결정했다**

`cap-drop ALL` 이 `DAC_OVERRIDE` 를 뗀다. 그래서 이 컨테이너의 root 는 **파일 권한을 우회하지 못한다.** 워크스페이스 주인은 하나여야 하고, 중간에 넘기면 그 뒤의 root 명령이 전부 막힌다 — 절반만 옮기는 설계는 없다.

**방향이 요점이었다**

워크스페이스를 만지는 40곳을 하나씩 바꾸면 빠뜨린 곳만 조용히 깨진다. 기본을 뒤집고 root 가 필요한 짧은 목록만 표시했다. `docker exec -u root` 가 `no-new-privileges` 와 무관하게 동작하는 것(데몬이 정하는 값이라 setuid 경로가 아니다)을 착수 전에 실측해 이 방향이 가능함을 확인했다.

**실측 (dev, 실제 컨테이너)**

```
저장소 코드 uid        1000 (root 아님)
/etc/shadow 읽기       거부      apk (node)      거부
워크스페이스 쓰기      허용      gradle 빌드     exit=0 · 캐시 /home/node/.gradle
nginx(root) 기동       exit=0 · node 소유 파일 서빙 · node 는 못 끄고 root 는 끈다
```

**인계 문서에 없던 root 필요 지점 2곳을 채웠다** — 템플릿 씨딩(#321)과 diff 기준 커밋(#324)이 `apk` 를 명령 체인 안에 품고 있었다. 그대로 두면 체인 전체가 root 로 돌아 작업 트리에 root 소유 파일이 섞이고, 그 뒤 node 명령이 막힌다.

**기존 컨테이너는 재생성 없이 이어진다** — 사용자 설정이 없어 그대로 root 로 돌고 `execAsRoot` 도 같은 결과다.

## 4.31 AI 모델 설정 어긋남을 기동 때 드러낸다 (Issue #332, PR #362)

`model` 과 `thinking-models` 는 독립된 스위치인데 함께 맞아야 의미가 생긴다. 어긋나도 **기동은 성공하고**, 요청이 들어와 thinking 을 달라고 할 때에야 400 으로 나타난다 — 설정을 바꾼 사람과 증상을 보는 사람이 다른 시점에 있는 형태다.

운영 설정을 손보다 실제로 났다(2026-09-18). GLM 의 `model` 을 기본값에서 바꾸면서 `thinking-models` 를 그대로 뒀다.

기동 때 두 가지를 본다:

| 조건 | 뜻 |
|---|---|
| 기본 `model` 이 `thinking-models` 에 없음 | 그 모델로는 thinking 을 못 쓴다 |
| `thinking-models` 에 `model` 도 `allowed-models` 도 아닌 항목 | 아무도 지정할 수 없는 죽은 설정 |

`thinking-models` 가 **비어 있는 것은 경고하지 않는다** — "이 제공자는 thinking 을 받지 않는다" 는 분명한 선언이고 `gpt-4o` 가 그렇다. **기동을 막지는 않는다**: 어긋남이 의도인 배포가 있을 수 있다(기본은 싼 모델, thinking 은 `allowed-models` 의 다른 모델로만).

## 4.32 AI 실행을 사용자 본인 키로만 (Issue #364, PR #365)

> 이 절은 다른 작업자(Inseong Kim)의 머지분을 **코드 실측으로** 정리한 것이다 — PR 이 문서를 갱신하지 않았다.

**무엇이 문제였나**

공개 운영 중에 로그인한 누구나 운영자 계정에 과금할 수 있었다. `aiProvider` 를 생략하거나 벤더를 직접 지정하면 배포에 설정된 **서버 키**로 실행됐고, 사용량 상한도 사용자별 할당도 없었다. FE 가 화면에서 서버 키 제공자를 걷어냈지만 서버는 여전히 받았다 — 브라우저 JWT 만 있으면 `curl` 로 그대로 부를 수 있었다.

**바뀐 것 (코드 실측)**

- 키를 구하는 경로가 `UserAiKeyResolver` 하나로 모였다. `src/main` 의 `getApiKey()` 호출은 전부 `aiaccount`(사용자 자격증명) 안에 있고, **배포 설정으로 떨어지는 갈래가 없다**
- `application-prod.yml`·`application-dev.yml` 에서 벤더 `api-key` 가 사라졌다. `AiProperties` 에 남은 것은 **모델 카탈로그**이고 비밀이 아니다
- 제공자 목록(`GET /api/v1/agent/ai-providers`)도 서버 키가 아니라 **사용자가 등록한 키**를 근거로 낸다

**⚠️ 깨뜨리는 변경**

`POST /api/v1/conversations/{id}/messages` 의 `aiProvider` 가 **필수**가 됐다(`@NotNull`). 키를 등록하지 않은 사용자는 `AI_CREDENTIAL_NOT_REGISTERED` 로 떨어진다.

**배포 설정에 미치는 영향**

`QEPLOY_AI_ANTHROPIC_API_KEY` · `QEPLOY_AI_OPENAI_API_KEY` · `QEPLOY_AI_GLM_API_KEY` 는 **이 릴리스가 나간 뒤 읽히지 않는다.** 모델·thinking 설정(`*_MODEL`, `*_THINKING_MODELS`)은 모델 카탈로그라 계속 쓰인다.

## 4.33 채팅에 남는 승인·마감 안내 (Issue #457·#461, 2026-10-15·18)

**승인 안내에서 카드와 겹치는 줄과 원시 enum 을 뺐다(#457).** 승인 카드 바로 위 채팅 메시지가 카드 설명을 글자 그대로 되풀이하고 `[49] REPOSITORY_BINDING: ...` 처럼 ID·원시 enum 을 찍고 있었다.

- 계획 승인: `- [48] CHANGE` → `- 변경 사항 승인`. 이름은 `approval/domain/value/ApprovalTypeLabel` 이 정하고 FE `approvalCopy.ts` 의 카드 제목과 같다. switch 에 `default` 가 없어 승인 유형이 늘면 컴파일이 깨진다 — 이름 없이 원시 값이 다시 새지 않게
- 결과 승인(`ResultApprovalGate`): 마지막 `- [ID] RESULT: ...` 줄을 지웠다
- 저장소 연결 승인(`RepositoryBindingGate`): 기록 한 줄(제안 저장소 이름 포함)과 프리뷰 만료 경고만 남긴다. 카드는 결정하면 사라지므로 채팅에는 사람이 읽는 기록을 남긴다
- 태스크 `summary` 는 바뀌지 않았다. 승인 ID 는 승인 탭에 있다

**작업물 없이 마감한 태스크에 결과를 붙이지 않는다(#461).** 저장소 연결을 묻는 동안 프리뷰가 정리돼 스윕이 태스크를 마치면, 1초 뒤 실행기가 저장된 요약("사이트가 준비됐다")을 `AGENT_RESULT` 로 발행해 앞의 마감 안내를 뒤집었다(2026-10-15 운영).

- 시스템이 `REPOSITORY_BINDING` 승인을 `CANCELLED` 로 닫은 태스크는 결과 메시지를 내지 않는다(`RepositoryBindingGate.closedWithoutArtifact` → `AgentPlanExecutor`). 판단은 승인 상태로만 한다 — 본문도, 지금 프리뷰가 있는지도 보지 않는다
- 사용자가 직접 거절(`REJECTED`)한 경우는 프리뷰가 살아 있으므로 결과를 그대로 낸다
- 마감 안내의 `kind` 가 `TASK_CANCELLED` → 새 값 **`TASK_CLOSED`**(`ChatMessageKind`). 태스크는 취소가 아니라 `DONE` 이다. 두 경로가 이 값을 쓴다 — 프리뷰 회수(`abandonApprovalTaskWithLostPreview`)와 결정 없는 방치(`abandonStaleApprovalTask`, `qeploy.agent.approval.abandon-ttl` 기본 7일). 저장소 연결 대기가 아닌 승인 대기는 여전히 `TASK_CANCELLED` 다
- DB 변경 없음. FE 는 모르는 `kind` 를 평범한 어시스턴트 줄로 그린다(`MessageResponse.kind` 계약, `api.md` §8)

## 4.34 응답 언어를 사용자의 언어로 (Issue #469, 2026-10-20)

BYOK 모델이 한국어 요청에 대한 결과 요약을 영어로 쓰는 일이 있었다. 두 곳의 프롬프트에 언어를 적었다.

- **코딩 에이전트 결과 요약**(`CodingAgentWorkspaceBridge`, PR #470): 요약을 요청과 같은 언어로 쓰라고 지시한다(알 수 없으면 한국어). 요약은 그대로 사용자에게 보인다
- **플래너 instruction**(`DecisionAgentService`, PR #475): 스텝마다 쓰는 `instruction` 도 사용자가 쓴 언어로 쓰게 했다. 실행 에이전트는 자기 instruction 의 언어로 답하므로, 한국어 요청에 영어 instruction 을 주면 답이 영어로 돌아온다. `userSummary` 는 원래 사용자 언어였다
- 테스트는 프롬프트에 그 문장이 들어 있는지만 단정한다(`CodingAgentWorkspaceBridgeTest`·`DecisionAgentServiceTest`). **모델이 실제로 따르는지는 미실측**이다(`ROADMAP.md` 2026-10-20 "남은 것")

## 4.35 클라이언트 연결 끊김을 ERROR 로 남기지 않는다 (Issue #423, 2026-10-01)

SSE(`/agent/tasks/{id}/events/stream`)를 보던 브라우저가 떠나면 Spring 이 `AsyncRequestNotUsableException` 을 던지는데, 전용 핸들러가 없어 맨 아래 catch-all 이 `ERROR Unexpected error` + 스택트레이스로 남겼다. 실측하니 dev 의 ERROR 2건이 전부 이것이었다(운영은 3건 중 1건). ERROR 수를 배포 건강 신호로 쓰므로 정상 동작이 그 신호를 오염시키고 있었다.

- `GlobalExceptionHandler.handleClientDisconnected` 가 받아 **DEBUG 한 줄**로 남긴다(스택 없음)
- 반환형이 `void` 다 — 응답을 더 쓸 수 없다는 예외라 `ResponseEntity` 를 돌려주면 죽은 응답에 쓰려다 2차 실패가 난다
- Tomcat `ClientAbortException` 은 넣지 않았다. 이 예외의 원인 체인 안에서만 보였고 단독으로 핸들러까지 온 적이 관측되지 않았다
- 끊김이 아닌 예외는 여전히 ERROR + 500 이다. 실제 Tomcat 소켓을 RST 로 끊는 `ClientDisconnectRealSocketIntegrationTest` 가 "끊김을 감지했다 → DEBUG 를 남겼다 → ERROR 가 없다" 순서로 단정한다(PR #430)

## 4.36 #391 이전 대화의 죽은 프리뷰 링크 정리 (Issue #405, V66)

#391 이 새 승인 메시지에서 `- preview: <주소>` 줄을 뺐지만, 이미 나간 메시지는 이력에 그대로 남아 있었다. 그 주소는 `POST /preview-sessions/{id}/access` 가 accessToken 을 회전시키는 순간부터 404 다(#77 G4).

- `V66__strip_dead_preview_links_from_chat.sql` 이 `chat_messages.content` 에서 그 줄만 지운다(앞뒤 개행 포함, 개행 하나로 되돌림)
- 조건이 둘이다 — 정규식이 `https?://` 를 요구하고, `WHERE` 는 `LIKE BINARY` 로 대소문자를 구분한다. 콜레이션이 `utf8mb4_unicode_ci` 라 순진한 `LIKE '%- preview:%'` 는 상태 메시지의 `- Preview: 실행 중인 preview 없음` 같은 정상 줄까지 잡는다(운영 드라이런에서 실제로 걸렸다)
- 운영 드라이런(읽기만): 대상 8건, 제거 길이가 모두 117자로 같았다 — 행마다 정확히 한 번 매치됐다는 신호다. 표현식은 `DeadPreviewLinkStripExpressionTest` 가 지킨다
- 안내 문구로 바꾸지 않고 줄 전체를 지운다. #391 과 같은 판단이다

## 4.37 결과 승인 반영 범위와 거절 옵션 (Issue #532, V69)

결과 승인은 preview 전체를 main 에 merge 한다. 그래서 이번 작업 외의 변경(다른 작업, 이전에 거절한 작업, 사람이 직접 올린 커밋)도 함께 들어가는데, 승인 화면은 이번 작업의 diff 만 보여 줬다.

- `GET /approvals/{id}/result-scope` 가 `main...preview` 를 GitHub 비교로 계산해 파일·커밋별 출처(`THIS_TASK`·`PREVIOUSLY_REJECTED`·`OTHER`·`UNKNOWN`)와 서버 문구를 준다
- **"이번 작업의 커밋"과 "거절 REVERT 커밋"은 서버가 push 하며 남긴 기록(V70 `server_pushed_commits`)과 sha 가 맞을 때만 그렇게 본다.** 커밋 메시지는 저장소에 push 할 수 있는 누구나 쓸 수 있어서, 메시지만 믿으면 다른 변경을 "이번 작업"으로 보이게 하거나 가짜 되돌림 커밋으로 앞의 커밋을 목록에서 숨길 수 있다. 메시지의 태스크 id(트레일러 `Qeploy-Task: <taskId>` — §4.91, 그 전 커밋은 제목의 `Qeploy Agent task <taskId>`)는 경고가 커지는 쪽(다른 작업·거절된 작업)으로만 쓴다. 기록은 별도 트랜잭션의 보조 경로라 실패해도 push 를 막지 않고, 빠지면 그 커밋이 `UNKNOWN` 으로 보인다
- 그래서 서버 측 git 플래그가 꺼진 환경(컨테이너 push)에서는 이번 작업의 커밋도 기록이 없어 `UNKNOWN` 으로 보이고, 문구가 "이번 작업 외의 변경도 함께"로 과하게 경고한다. 틀리는 방향이 경고 쪽이라 그대로 둔다
- 계산 실패는 오류가 아니라 200 + `scopeState: UNAVAILABLE` 이다. 승인·거절은 막지 않는다. 재인증만 403 으로 올린다
- 결정할 때(승인은 미룬 push 뒤·merge 전, 거절은 되돌리기 전) 범위를 `project_changes.decided_scope` 에 남긴다. 결정 뒤에는 다시 계산하지 않는다. 남기기 실패는 결정을 막지 않는다(그때 `decidedSnapshot.scope = null`)
- 거절 본문 `option`: `KEEP`(기본, 이전과 같음) / `REVERT`. REVERT 는 승인 상태를 바꾸기 전에 preview 에 main 트리의 2-부모 커밋을 올린다(강제 push 아님). 두 번째 부모가 main 이라 되돌린 뒤 비교가 비고, 같은 내용이면 다시 올리지 않는다. 서버 측 git 플래그가 꺼진 환경에서는 409 `RESULT_REVERT_UNAVAILABLE`, push 실패는 502 `RESULT_REVERT_FAILED` 이며 둘 다 승인은 PENDING 이다
- 되돌린 뒤의 새 작업은 새 프리뷰 컨테이너가 origin/preview 를 새로 받으므로 되돌린 상태에서 시작한다
- `ApprovalResponse.rejectOption`(V69 `approvals.reject_option`) 추가
- 아직 dev 실측 전이다. 운영은 서버 측 git 플래그가 꺼져 있어 REVERT 가 비활성으로 내려간다

## 4.38 서버 측 push 가 준비 뒤 바뀐 원격을 되돌리지 않게 한다 (Issue #523)

- 작업 트리를 준비한 뒤 원격 preview 가 움직이면, 서버 push 가 새 tip 위에 옛 트리를 올려 그 변경을 되돌렸다. non-fast-forward 재시도가 base 를 다시 받으면서 생긴 PR-2 회귀다(옛 컨테이너 push 는 거부됐다). 반영 범위 화면에도 드러나지 않는다
- 준비할 때 base 를 `/workspace/.qeploy-base` 에 남기고, 서버 push 가 받은 base 가 다르면 반영하지 않고 실패한다(재시도 포함). 성공하면 표시를 올린 커밋으로 갱신한다
- 표시가 없는 컨테이너는 검사하지 않는다. 상세는 `docs/server-side-git-design.md` 4.3

## 4.39 저장소 clone·fetch 를 서버로 옮김 — 플래그 (Issue #523 PR-3)

- 플래그 `qeploy.git.server-side.clone-enabled`(기본 꺼짐). push 플래그도 켜져 있을 때만 동작한다
- 켜지면 프리뷰 작업 공간(`PreviewWorkspaceService`)과 배포 빌드(`BackendSourceClone`·태그 배포)의 소스를 서버가 받아 tar 로 넣는다. 컨테이너 안에서 인증이 필요한 git 호출이 없다
- 같은 저장소의 작업 트리가 이미 있으면 그대로 둔다(앞 CODE 스텝의 미반영 작업 보호)
- 서버가 넣는 tar 에 base 표시(넣은 커밋)를 트리와 함께 담는다(§4.38). 트리를 그대로 둘 때는 base 표시도 그대로 둔다
- 옛 경로 제거는 운영에서 이 플래그까지 켠 뒤 별도 PR. 상세는 `docs/server-side-git-design.md` 4.2
- 아직 dev 실측 전이다(특히 node 소유로 풀리는지)

## 4.40 이미지 빌드 프로세스 대기에 시간 제한 (Issue #507 PR-1)

- `ContainerImageBuilder` 의 모든 외부 프로세스 대기(buildx·docker build/save/push·kaniko·tar·login)가 `BoundedProcess` 를 거친다. 예전에는 출력을 다 읽고 `waitFor()` 를 무기한 기다려, 빌드가 멈추면 워커 스레드가 묶였다
- 상한 `qeploy.provisioning.ec2.image-build-timeout`(env `QEPLOY_PROVISIONING_EC2_IMAGE_BUILD_TIMEOUT`, 기본 30분). 정리·로그인 같은 짧은 명령은 2분
- 넘기면 자식 프로세스까지 강제 종료하고 빌드를 실패로 끝낸다. kaniko 는 이름을 붙여 띄우고 시간 초과 때 `docker rm -f` 로 지운다(CLI 를 죽여도 데몬의 컨테이너는 계속 돈다)
- 출력은 별도 스레드가 읽고 끝부분 64KB 만 남긴다(파이프 막힘과 대기를 분리)
- kaniko 이미지 digest 고정(이슈 PR-2)은 아직이다

## 4.41 이미지 빌드 격리 기본값 kaniko + 이미지 digest 고정 (Issue #507 PR-2)

- `qeploy.provisioning.ec2.build-isolation` 기본값을 BUILDX → **KANIKO** 로 바꿨다. BUILDX 는 명시할 때만 쓴다. 그 밖의 값도 KANIKO 로 본다
- kaniko 는 amd64 컨트롤 플레인에서만 빌드한다. 다른 arch 에서는 빌드를 거부하고 BUILDX 설정을 안내한다(예전처럼 엉뚱한 arch 이미지를 내보내지 않게)
- buildx 플러그인이 없을 때의 호스트 `docker build` 는 `qeploy.provisioning.ec2.allow-native-build=true` 일 때만 허용한다(기본 거부)
- kaniko 이미지: `ghcr.io/osscontainertools/kaniko` v1.29.0 을 digest 로 고정(원 프로젝트는 2025-06 아카이브)
- 운영·dev 모두 build-isolation 설정이 없어 이 변경이 나가면 KANIKO 로 빌드한다. 운영·dev 호스트는 x86_64 다

## 4.42 계획 단계가 거절·되돌림된 이전 요청을 다시 적용하지 않게 한다

- 2026-10-28 dev 실측에서 "한 줄만 추가" 요청에 의사결정 에이전트가 같은 대화의 이전 요청들을 모두 취합해 CODE 지시를 다시 썼다. 사용자가 결과를 거절하고 되돌린 요청, push 거부로 반영되지 않은 요청까지 이번 작업의 변경으로 되살아났다. 결과 승인 반영 범위(#532)는 커밋 단위라 이걸 드러내지 못한다
- 계획 입력(`AgentMessageService.getUserIntentHistory`)의 지난 요청마다 결과를 붙인다(`RequestOutcomeResolver`): 결과를 거절하고 되돌림 / 거절함 / 취소됨 / 실패해 반영되지 않음 — 이 넷은 "다시 적용하지 말 것" — 그리고 처리 완료. 거절은 태스크의 승인 기록으로(저장소 연결 거절은 작업 거절이 아니라 제외), 나머지는 태스크 상태로 판정한다
- 시스템 프롬프트가 표시의 뜻을 정의한다: [지금 처리할 요청] 만 계획한다, 이전 요청의 변경을 지시에 섞지 않는다, "다시 적용하지 말 것" 은 되살리지 않는다, 지금 요청이 명시적으로 다시 해 달라고 할 때만 예외
- 모델 행동 자체는 단위 테스트로 고정할 수 없다. 테스트는 모델에 넘기는 입력(표시·프롬프트 문구)을 고정한다. dev 실측으로 한 번 더 확인이 필요하다

## 4.43 Anthropic thinking 요청을 모델별 형식으로 (Issue #510)

- `LlmRequestOptions.applyAnthropic(body, model, options, baseMaxTokens)` 가 모델을 보고 형식을 고른다. 근거는 Anthropic 공식 thinking 문서의 모델별 표(2026-10-28 대조)
  - 4.6 이상(Opus·Sonnet 4.6, Opus 4.7·4.8·5·5.5, Sonnet 5·5.5, Haiku 5.5, Fable·Mythos): `thinking: {type: "adaptive"}` + `output_config: {effort: low|medium|high}`. 4.7 이상은 `budget_tokens` 가 400, 4.6 은 받지만 폐기 예정
  - 4.5 이하(Opus·Sonnet·Haiku 4.5, 4.1·4·3.x): `thinking: {type: "enabled", budget_tokens}` 유지. 이쪽은 adaptive 가 400
  - thinking OFF 는 어떤 모델에도 `thinking` 을 보내지 않는다(새 모델 일부가 `"disabled"` 를 400 으로 거부)
  - adaptive 도 생각을 `max_tokens` 에서 쓰므로 수준별 여유(2k/4k/8k)를 그대로 더한다
- 판별은 모델 id 의 버전(`claude-opus-4-5-20251101`, `claude-3-7-sonnet-…`, `us.anthropic.claude-…-v1:0`, `…@날짜`)으로 하고, 버전을 못 읽으면 adaptive 로 본다
- 기본 모델(`claude-opus-4-5-20251101`)·`thinking-models` 기본값은 그대로다 — 운영 동작 변화 없음

## 4.44 사용자별 동시 런·프리뷰 상한 (Issue #509 PR-1)

- 예전에는 한 사용자가 런과 프리뷰 컨테이너를 얼마든지 열 수 있었다(429 는 LLM 제공자 오류 매핑에만 있었다). 이제 넘으면 `429 ACTIVE_RUN_LIMIT_EXCEEDED` / `429 PREVIEW_LIMIT_EXCEEDED` 다(api.md §2.6)
- 런: `qeploy.limits.per-user.max-active-runs` 기본 2. PENDING·QUEUED·RETRY_WAIT·RUNNING 만 센다. 세지 않는 상태에서 세는 상태로 올리는 곳에서 건다 — 새 런(`AgentOrchestrator.savePendingTask` — 채팅 전송·`POST /agent/tasks`·도메인 제출), 사용자 재시도(`retryByOwner`), 계획 승인 완료(`executeApproved`), 되묻기 답(`supplyInput`). 사용자 행을 잠근 뒤 새 트랜잭션에서 센다 — 같은 트랜잭션에서 세면 잠금 전에 잡힌 REPEATABLE READ 스냅샷 때문에 동시 요청 둘이 다 통과한다(통합 테스트가 그 상황을 재현한다)
- 프리뷰: `max-live-previews` 기본 3. ACTIVE·PROVISIONING 을 센다. 새 컨테이너를 띄우는 두 곳(프로젝트 프리뷰 `provision`, CODE 스텝 `acquire`)에서 건다. 자리가 없으면 끝난(DONE·CANCELLED) 작업의 프리뷰를 오래 안 본 순서로 먼저 닫는다. 저장 뒤 다시 세어 동시 요청의 초과를 되돌린다
- CODE 스텝이 프리뷰 상한에 걸리면 태스크는 FAILED, 대화에 상한 문장이 접두 없이 남고 로그는 WARN 이다(#541 과 같은 처리)
- 결과 승인·저장소 연결 승인 뒤의 재개, 빌드 실패 자동 복구, 멈춘 승인 복구 스윕은 상한을 보지 않는다. 앞의 둘은 승인 처리 중 토큰 갱신이 별도 트랜잭션에서 사용자 행을 잠글 수 있어 같은 잠금을 쥘 수 없다(쥐면 자기 자신을 기다린다). 그래서 결과 승인 순간 상한을 넘을 수 있는데, 넘는 폭은 결과 승인 대기 런 수 — 이 런들은 살아 있는 프리뷰를 붙들고 있어 프리뷰 상한(3)으로 묶인다(최악 런 2 + 3)
- 인증 경로 nginx `limit_req`(같은 이슈의 서버 작업)는 저장소 밖이라 이 PR 에 없다. dev·운영 둘 다 손대야 한다

## 4.45 오류 응답 message 에서 내부 식별자·상태값 꼬리를 뗀다 (Issue #554)

- FE 가 오류 응답 `message` 를 화면 문구로 그대로 쓰는데, 끝에 `taskId=…`·`status=EXPIRED` 같은 꼬리가 붙어 있었다
- `GlobalExceptionHandler` 의 400·403·404·409 가 `UserFacingMessage.of` 로 끝의 꼬리(키 목록: taskId·approvalId·sessionId·projectId·status·id 등)를 떼고 보낸다. 로그에는 원문이 남는다. 던지는 쪽 메시지는 바꾸지 않았다(로그 진단 유지, 여러 도메인 동시 수정 회피)
- 남기는 것: 목록에 없는 키(환경변수 키·저장소·브랜치)와 실패 진단(`exit=…`), 문장 가운데의 값
- 프리뷰 열람 409 는 상태별 문장이다: 준비 중 "아직 준비 중인 프리뷰입니다. 준비가 끝나면 다시 열어 주세요." / 그 밖 "종료된 프리뷰입니다. 프리뷰를 다시 띄워 주세요."
- 범위 밖: 채팅 TASK_FAILED 문구, 영어로 남은 메시지

## 4.46 프로젝트 목록에 템플릿 정보 (Issue #558)

- 목록 응답(`GET /projects`)에 `startMode`·`templateType` 이 없어, FE 목록 카드가 템플릿을 고른 프로젝트까지 전부 "빈 템플릿 · 템플릿 미설정"으로 보였다. 상세 응답과 같은 이름·값으로 추가했다
- 두 값은 `projects` 행에 있어 목록 쿼리 한 번으로 끝난다(N+1 없음). 직렬화된 JSON 에 두 필드가 실리는지 계약 테스트(`ProjectListContractTest`)로 고정했다

## 4.47 기본 사용자 자동 구성 끔 (Issue #560)

- Spring Boot 의 기본 사용자 자동 구성(`UserDetailsServiceAutoConfiguration`)이 기동할 때마다 쓰지 않는 사용자를 만들고 비밀번호를 로그에 찍었다("Using generated security password"). 인증은 JWT·GitHub OAuth 뿐이고 폼·Basic 로그인이 없어 그 사용자로 들어올 길은 없었지만, 로그에 비밀번호 모양 문자열이 남았다(운영 pm2 로그 107건)
- `@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)`. `NoDefaultUserTest` 가 사용자 빈이 없음·토큰 없는 보호 경로 401·Basic 401·정상 JWT 200 을 확인한다

## 4.48 DOCKER 배포 이미지를 대상 EC2 에서 빌드(플래그) (Issue #556)

- `qeploy.provisioning.ec2.image-build-location=CONTROL_PLANE|TARGET`(기본 CONTROL_PLANE, 그 밖의 값은 기동 실패). #545 결정의 A
- TARGET: 컨트롤 플레인은 clone·Dockerfile 확인만 하고 빌드 컨텍스트 tar(앱 `{projectId}/app-context.tar`, 웹 `web-context.tar`)를 S3 로 올린다. 대상 EC2 의 부팅 스크립트가 받아 `docker build`(빌드 상한 = image-build-timeout) 후 기존과 같은 실행 단계(docker run·compose)
- 빌드 상태 자가 보고: `/qeploy/build-status/{projectId}/{instanceId}` 에 BUILDING → BUILT 또는 BUILD_FAILED(+로그 꼬리). 인스턴스 역할에 그 경로 PutParameter 만 추가(TARGET 일 때)
- 상태 워커: TARGET 서버는 기한이 부트 20분 + 빌드 상한. BUILD_FAILED 는 바로 FAILED(빌드 로그 → 부트 진단, terminate·EIP 해제). 빌드 중 기한 초과는 "이미지 빌드가 끝나지 않았습니다"
- JVM(Gradle·Maven) 앱 + TARGET 은 nano·micro 를 실행 전에 거절(t3.small 이상). swap 안 씀
- 서버에 `image_build_location`(V71, NATIVE·이전 행 NULL)
- 운영·dev 기본값은 그대로 CONTROL_PLANE. 켜기 전에 dev e2e(비용, 사용자 승인) 필요. CONTROL_PLANE 경로 제거는 약 2주 뒤 별도 PR

## 4.49 배포 결과 확정은 이력당 한 번 (Issue #511 B10)

- 확정을 부르는 곳은 workflow_run 웹훅, `StuckDeploymentRecoveryWorker`, S3 정적 배포 세 곳이다. 지금까지는 메모리에 읽어 둔 상태로만 걸러서, 웹훅과 회수 워커가 같은 순간 들어오면 둘 다 통과해 대화 알림·감사 기록이 두 번 남을 수 있었다(단일 인스턴스에서도 드물게, 다중 인스턴스면 상시)
- `DeploymentOutcomeService` 가 확정 전에 `DeploymentHistoryRepository.settle` — `UPDATE … SET status=? WHERE id=? AND status IN (PENDING, IN_PROGRESS)` 를 부른다. 0행이면 다른 경로가 이미 확정한 것이라 이력·프로젝트·대화·감사 어느 것도 쓰지 않는다. 뒤에 온 쪽은 행 잠금에 막혔다가 앞쪽 커밋 뒤 0행이 된다(`DeploymentHistorySettleIntegrationTest` 가 실제 MySQL 로 확인)
- 같은 점검에서 `OrphanCloudFrontSweeper` 는 손대지 않았다: 겹친 스윕이 같은 배포를 두 번 큐에 넣어도 `CdnDeletionReaper` 가 "이미 없음"을 정상 처리해 결과가 같다. ShedLock 은 다중 인스턴스로 갈 때 검토한다

## 4.50 JDK 가 만든 예외 문구는 응답에 싣지 않는다 (Issue #511 B7)

- 400(IllegalArgumentException)·409(IllegalStateException) 응답 message 에 `For input string: "abc"`·`No enum constant com.example…` 같은 JDK 영어 문구가 그대로 실렸다. FE 는 message 를 화면에 그대로 보여 준다
- JDK·라이브러리 출처면 고정 문장으로 바꾼다: 400 "요청 값의 형식이 올바르지 않습니다." / 409 "지금은 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요." 상태 코드·code 는 그대로이고 로그에는 원문(예외 클래스 포함)이 남는다
- 판별(`JdkExceptionMessage`): 우리 패키지가 아닌 하위 클래스(NumberFormatException 등)이거나, 예외 자체라도 던진 자리가 JDK 클래스(`Enum.valueOf`·`UUID.fromString`·`Matcher.group`)
- 직접 쓴 한글 메시지는 그대로 보낸다(4.45 의 꼬리 떼기만 적용). 일괄 숨김은 하지 않는다

## 4.51 실행 스레드 로그에 태스크·배포 식별자 (Issue #511 B12)

- 에이전트 실행·계획 수립·배포 실행은 실행기 스레드에서 돌아 `requestId` 가 비어 있고, 그 아래 LLM·git·docker 로그는 어느 태스크·배포의 일인지 적지 않아 동시에 돌면 섞였다
- `WorkLogContext` 가 진입점(`AgentPlanExecutor.execute`·`AsyncDecisionRunner.decideAndSubmit`·`DeploymentCommandService.executeQueued`)에서 MDC `taskId`·`deploymentId` 를 심고, 닫을 때 이전 값으로 되돌린다(풀 스레드 재사용). 실패 처리 로그까지 덮도록 catch 바깥에서 연다
- 콘솔 패턴(`logging.pattern.level`): `WARN [requestId] task=… ` / `deploy=…`. 값이 없으면 아무것도 붙지 않는다
- JSON 로그는 Spring Boot 기본 기능으로 켠다: `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`(또는 `logstash`). MDC 키가 필드(`taskId`·`deploymentId`·`requestId`)로 실린다(실측). 기본은 사람이 읽는 텍스트 그대로다

## 4.52 회원 탈퇴 (Issue #613, PR #637·#638, 2026-11-09)

처리방침(Dvely_FE #201)이 약속한 "탈퇴하면 지체 없이 파기" 를 코드로 지킨다. 그 전에는 탈퇴 API 가 없었고, `users` 를 가리키는 FK 대부분에 CASCADE 가 없어 운영자가 손으로 지우는 것도 FK 위반으로 막혔다. API 계약은 `api.md` §4.2.

- **엔드포인트**: `GET /api/v1/users/me/withdrawal`(막는 자원 조회) · `DELETE /api/v1/users/me`(탈퇴). 새 패키지 `withdrawal` 에 격리했다
- **막는 자원**(`LiveResource`, 소프트 삭제한 프로젝트 것 포함): 서버(EC2·EIP) · RDS/Docker DB · CloudFront 도메인 · 끝나지 않은 CloudFront 정리 작업 · 대기·진행 중 배포. 있으면 `409 WITHDRAWAL_BLOCKED` 와 목록(`data.liveResources`)을 돌려주고 아무것도 건드리지 않는다
- **순서**(`UserWithdrawalFacade`): 자원 확인 → 끝나지 않은 런 취소 → 사용자 라벨 컨테이너·프리뷰 테스트 DB 컨테이너 제거 → 한 트랜잭션(사용자 행 잠금 → 자원 재확인 → 삭제 → 이 요청의 access jti 블랙리스트) → 컨테이너 재정리 → 감사 `USER_WITHDRAWN`
  - 런 취소가 삭제보다 먼저인 이유: 실행기는 단계마다 `TaskStore.isCancelled` 를 읽는데 런 행이 없으면 false 라, 지운 뒤에는 멈출 수 없다
  - 도커 정리는 최선 노력이다. 실패해도 탈퇴는 진행하고 회원 번호·컨테이너 id 를 WARN 으로 남긴다
  - 감사 기록은 커밋 뒤에 쓴다 — 삭제가 그 사용자의 감사 기록을 지우기 때문이다
- **삭제**(`UserWithdrawalStore`): 23개 테이블을 FK 순서로 지우고 9개는 부모의 CASCADE 로 함께 지워진다. `audit_logs`·`llm_usage` 는 익명화가 아니라 **삭제**다(`resource_id`·`detail` 에 저장소 이름 같은 식별자가 실린다). `webhook_deliveries` 는 payload 의 `repository.full_name` 으로 찾는다
- **남기는 것**: 감사 한 줄 — `ACCOUNT`/`USER_WITHDRAWN`, 회원 번호만(프로젝트·자원·`detail` 없음). 회원 번호를 사람과 잇던 사용자 행은 이미 지워졌고, 이 한 줄도 다른 감사 기록처럼 180일 뒤 지워진다. GitHub 저장소·AWS 자원·GitHub App 설치는 사용자 소유라 지우지 않는다
- **PAT 차단**: `JwtAuthenticationFilter.PAT_WRITABLE` 에 넣지 않아 필터가 403 으로 막고, 컨트롤러가 `qp_` 토큰을 한 번 더 막는다
- **⚠️ 새 테이블을 만들 때**: 사용자·프로젝트·태스크·대화·클라우드 연결을 가리키는 테이블(FK 든 같은 이름의 컬럼이든)이면 `UserWithdrawalStore.STEPS` 나 `CASCADED_TABLES` 에 넣어야 한다. 빠뜨리면 `UserWithdrawalCoverageTest` 가 실제 스키마를 읽어 실패한다. FK 가 있는데 빠뜨리면 탈퇴 자체가 FK 위반으로 실패한다
- **테스트(실 MySQL)**: `UserWithdrawalServiceTest`(두 사용자에게 32개 테이블의 행을 심고 한 사람만 탈퇴 → 그 사람 행 0건·다른 사람 그대로·같은 GitHub id 의 사용자 없음), `UserWithdrawalCoverageTest`, `UserWithdrawalFacadeTest`(순서·롤백·도커 실패·중복 요청), `UserWithdrawalEndpointTest`(보안 필터부터 — 탈퇴 뒤 같은 토큰 401, 409 본문, PAT 403)

남은 것:

- **삭제한 프로젝트의 CloudFront 도메인은 사용자가 풀 수 없다.** 프로젝트 삭제가 도메인을 정리하지 않고, `DELETE /domains/{id}` 는 `findByIdAndOwnerUserIdAndDeletedFalse` 라 404 다. AWS 콘솔에서 지워도 도메인 행이 남아 탈퇴를 계속 막는다. 서버(`POST /servers/{id}/terminate`)와 DB(`DELETE /databases/{id}`)는 소유권 확인이 삭제 여부를 보지 않아 목록의 id 로 끌 수 있다. #595 PR-1(§4.67)은 서버·DB·배포만 막으므로 이 경우는 남는다
- 다른 기기의 access 토큰은 jti 를 몰라 폐기하지 못한다. 만료(기본 1시간)까지 인증은 통과하지만 사용자 행이 없어 할 수 있는 일이 없다
- GitHub App 설치는 사용자가 GitHub 에서 직접 해제해야 한다. 그 전까지 들어오는 웹훅은 처리할 프로젝트가 없고 7일 보존 정리로 지워진다
- S3 정적 사이트 버킷은 DB 에 기록이 없어 막는 자원으로 세지 않는다
- FE 탈퇴 화면은 Dvely_FE #203. 처리방침 4·7항과 약관 제11조의 "메일로 요청" 문구는 그 화면과 함께 바꾼다

## 4.53 서버 전체 프리뷰·코딩 에이전트 상한 (Issue #624 PR-1)

- 상한이 사용자당 런 2·프리뷰 3뿐이라 사용자가 늘면 컨테이너 합이 얼마든지 커졌다. 그래서 동시성으로 서버 사양을 역산할 수 없었다(#614 진단 14번)
- `qeploy.limits.global.max-live-previews`(기본 4) — 모든 사용자의 ACTIVE·PROVISIONING 프리뷰를 센다. `PreviewCapacity` 가 사용자 상한 다음에 본다. 서버가 찼으면 끝난 작업의 프리뷰를 사용자와 상관없이 오래 안 본 순서로 닫고, 그래도 없으면 `429 PREVIEW_CAPACITY_EXCEEDED`. 저장 뒤 다시 세어 동시 요청의 초과를 되돌리는 것도 사용자 상한과 같다
- `qeploy.limits.global.max-coding-agent-containers`(기본 2) — `CodingAgentCapacity`(프로세스 안 세마포어). `CodingAgentWorkspaceBridge` 가 작업 공간을 꺼내기 전에 자리를 잡고 에이전트 컨테이너가 끝나면 바로 돌려준다. 자리가 없으면 기다리지 않고 거절한다 → CODE 스텝 FAILED + 같은 문장 `TASK_FAILED`. `CodeAgentService` 가 이 예외를 빌드 실패 분석으로 흘리지 않고 그대로 올린다
- 사용자별 코드와 나눈 이유: FE 는 `PREVIEW_LIMIT_EXCEEDED` 에 "쓰지 않는 프리뷰를 닫으면 자리가 생깁니다" 를 붙인다(`Dvely_FE src/lib/apiErrorGuide.ts`). 서버 전체 상한은 아무것도 띄우지 않은 사용자에게도 걸린다. 새 코드는 FE 가 모르는 코드라 서버 문장만 보인다
- 기본값은 #614 의 잠정 사양(RAM 8 GiB) 기준이다. 메모리 상한 합은 프리뷰 4 × 1 GiB + 코딩 에이전트 2 × 2 GiB. 서버를 바꾸면 env `QEPLOY_LIMITS_GLOBAL_*` 로 같이 고친다
- 테스트: `GlobalPreviewLimitEndpointTest`(보안 필터 + 실 MySQL, 상한 2 에서 세 번째 사용자 429·컨테이너를 띄우지 않음, 셋이 동시에 열어도 살아 있는 세션 2 이하), `PreviewCapacityTest`(서버 전체 거절·남의 끝난 작업 회수·사용자 상한 우선·confirm 되돌림), `CodingAgentCapacityTest`, `CodingAgentWorkspaceBridgeTest`(거절 시 아무것도 안 건드림·재설치 전에 반납·실패해도 반납), `CodeAgentServiceTest`
- 남은 것: 프리뷰 테스트 DB(LOCAL) 컨테이너와 kaniko 빌드 컨테이너는 서버 전체 상한에 들지 않는다. 프리뷰 SSE 프록시의 스레드 상한·타임아웃은 #624 PR-2

## 4.54 프리뷰 SSE 프록시 — 실시간 전달·5분 타임아웃·스레드 상한 (Issue #624 PR-2)

실제 톰캣과 실제 소켓으로 잰 고치기 전 상태(`PreviewEventStreamIntegrationTest` 와 같은 하네스):

- **이벤트가 실시간으로 가지 않았다.** 업스트림은 0.2초마다 보내는데 브라우저에는 스트림이 끝날 때 응답 헤더와 함께 한 덩어리로 도착했다. Spring Framework 7.0.6 부터 `ServletServerHttpResponse.getBody()` 가 `StreamUtils.nonFlushing` 으로 감싼 스트림을 주므로(`spring.http.response.flush.enabled` 를 켜지 않는 한) `StreamingResponseBody` 안의 `out.flush()` 가 아무것도 하지 않는다. 부트 4.0.5(=Framework 7.0.6)를 처음부터 썼으므로 이 프록시는 이 스택에서 실시간으로 흐른 적이 없었을 것이다. 기존 단위 테스트는 메모리 버퍼에 쓰기만 해서 드러나지 않았다
- **30.6초에 끊겼다.** `spring.mvc.async.request-timeout` 이 없어 톰캣 기본값. 끊길 때마다 `GlobalExceptionHandler` catch-all 이 `AsyncRequestTimeoutException` 을 스택과 함께 ERROR 로, `DefaultHandlerExceptionResolver` 가 WARN 두 줄을 남겼다 — 열린 프리뷰 SSE 하나가 30초마다 ERROR 하나
- **스트림마다 플랫폼 스레드가 상한 없이 생겼다.** `AsyncConfig` 에 실행기가 여럿이라 부트의 `applicationTaskExecutor` 가 만들어지지 않아 MVC 기본 `MvcAsync`(`SimpleAsyncTaskExecutor`)를 썼다

고친 것:

- 컨트롤러가 `HttpServletResponse::flushBuffer` 를 넘기고 프록시가 덩어리마다 그것을 부른다. 전역 속성으로 flush 를 되살리지 않은 이유는 영향 범위다(모든 메시지 변환기의 flush 가 다시 네트워크로 나간다)
- `spring.mvc.async.request-timeout` 기본 5분(env `QEPLOY_PREVIEW_EVENT_STREAM_TIMEOUT`). 이 값을 쓰는 비동기 요청은 프리뷰 SSE 뿐이다(에이전트 SSE 는 `SseEmitter` 에 5분을 직접 준다). 클라이언트가 떠났는데 업스트림이 조용해 알아채지 못한 스트림이 자리를 쥐는 최대 시간이기도 하다
- `GlobalExceptionHandler` 가 `AsyncRequestTimeoutException` 을 DEBUG 한 줄로 받는다. 아직 쓰지 않은 응답이면 503 만 남긴다
- `MvcAsyncConfig` — MVC 비동기 실행기를 가상 스레드 + 상한 200(`qeploy.web.async.max-concurrent`) + 넘치면 거절로 둔다(`agentEventExecutor` 와 같은 모양, 종료 때 인터럽트)
- `PreviewEventStreamLimiter` — 프리뷰 SSE 동시 스트림 상한 100(`qeploy.preview.event-stream.max-concurrent`). **업스트림에 연결하기 전에** 자리를 잡고 없으면 503. 실행기 상한만으로는 안 되는 이유: 프록시는 업스트림에 먼저 연결한 뒤 본문을 실행기에 넘기므로, 실행기가 거절하면 이미 연 업스트림 연결을 닫을 곳이 없다. 그래서 이 상한은 실행기 상한보다 작아야 하고 기동 때 확인한다
- 측정(고친 뒤, 기본 5분): 1초 간격 이벤트가 0.14·1.1·2.1·3.1초…에 하나씩 도착했고 45초에도 열려 있었다. 클라이언트가 떠나자 업스트림 연결도 닫혔다
- 테스트: `PreviewEventStreamIntegrationTest`(실제 톰캣 — 실시간 도착, 설정한 타임아웃에 조용히 끝나고 업스트림·자리가 돌아옴, 상한 초과는 503 이고 컨테이너에 연결하지 않음, MVC 실행기가 가상 스레드), `PreviewGatewayServiceTest`(덩어리마다 응답 flush, 상한 503·자리 반납), `GlobalExceptionHandlerTest`

## 4.55 대화 메시지 인덱스 교체와 LLM 대화 창 DB 절단 (Issue #625 PR-1, V73)

- **인덱스 교체(V73)**: `chat_messages` 의 `idx_chat_messages_task (chat_session_id, task_id)` 를 `idx_chat_messages_session_message (chat_session_id, message_id)` 로 바꿨다. 새 것을 먼저 만들고 옛 것을 지운다(FK `fk_chat_messages_session` 을 받칠 인덱스가 비지 않게)
  - V61 이 단일 `(chat_session_id)` 를 지운 뒤로 대화를 읽을 때마다 filesort 였다. 옛 인덱스는 task_id 순서라 쓴 순서를 주지 못한다
  - 더하기만 하면 옵티마이저가 여전히 옛 인덱스를 골라 정렬했다(실측). 옛 인덱스로 거르는 쿼리는 없었다 — 하는 일은 FK 받침뿐이었다
- **정렬을 `chat_session_id, message_id` 로 쓴다**(`SpringDataChatMessageRepository`). 대화 id 는 조건으로 고정돼 의미는 같다. `ORDER BY message_id LIMIT n` 이면 옵티마이저가 PK 를 골라 커서부터 훑으며 이 대화의 행을 찾는데, 대화가 쉬었다 이어지면 그 사이 다른 대화가 쓴 행을 전부 읽었다. 앞에 대화 id 를 두면 PK 가 그 순서를 줄 수 없어 대화 인덱스를 범위로 읽는다
- **LLM 대화 창을 DB 에서 자른다**(`AgentMessageService`). 요청마다 대화 전체를 읽어 자바에서 잘랐다 — 비용이 대화 길이에 비례했다. 이제 마지막 `ConversationWindow.MAX_TURNS`(20)건만 읽는다(`ORDER BY ... DESC LIMIT 20`). 창은 뒤에서부터 20턴이라 결과는 같다. 계획 경로(사용자 발화만)는 역할 조건도 쿼리로 옮겼고, 지난 요청마다 결과를 묻는 조회도 창 밖 발화에는 더 나가지 않는다
- 대화 전체를 한 번에 읽는 저장소 메서드(`findAllByConversationIdOrderByCreatedAtAsc`)는 호출처가 이 둘뿐이라 없앴다

실측(EXPLAIN ANALYZE, 임시 테이블 — 22,500행 중 한 대화 2,500행):

| 질의 | 전 | 후 |
|---|---|---|
| 대화 전체 목록 | 옛 인덱스 + 정렬 2,500행 | 새 인덱스, 정렬 없음 |
| 대화가 쉬었다 이어진 뒤 커서 페이지 50건 | PK 범위 20,050행·4.9ms | 새 인덱스 범위 50행·0.05ms |
| LLM 창(뒤에서 20건) | 대화 전량을 읽어 자바에서 자름 | 새 인덱스 역순 20행 |

- 테스트: `ChatMessageWindowQueryIntegrationTest`(실 MySQL — 창이 마지막 N건을 쓴 순서로, 사용자 창은 사용자 발화만, 쉬었다 이어진 페이지, Hibernate 가 보낸 SQL 의 계획이 새 인덱스·정렬 없음, 보낸 SQL 의 정렬이 대화 id 부터), `AgentMessageServiceTest`(DB 에 창 크기만 묻는다), `SchemaOptimizationTest`(새 인덱스·옛 인덱스 제거·FK 받침)
- 정렬은 계획이 아니라 보낸 SQL 로 고정했다. 공유 테스트 DB 의 통계로는 `ORDER BY message_id` 에도 옵티마이저가 대화 인덱스를 고르기도 해 계획만으로는 회귀를 놓친다(변이로 확인)

## 4.56 토큰 정리가 다른 사용자의 회전·로그인을 막지 않게 (Issue #625 PR-2)

- 매일 03:00 `TokenCleanupScheduler` 의 `deleteRevoked`(`DELETE ... WHERE revoked = true`)는 `revoked` 에 인덱스가 없어 `refresh_tokens` 전체를 훑는다. 기본 격리(REPEATABLE READ)에서는 훑은 행과 틈을 **커밋까지 전부** 잠근다 — 정리 전체가 트랜잭션 하나라 PAT 정리까지 끝나야 풀린다
- 실측(2만 행 중 1.5만 폐기, 정리를 커밋 전 4초 쥠): 다른 사용자의 회전 UPDATE 가 잠금 대기 2초로 **실패**했고, 로그인 INSERT 는 정리가 끝날 때까지 섰다
- 정리 트랜잭션을 READ COMMITTED 로 돌린다. 조건에 맞지 않는 행의 잠금을 바로 놓고 틈은 잠그지 않아 같은 측정에서 회전 12ms·로그인 8ms. 전제는 binlog ROW(MySQL 8.0 기본) — #618 의 에이전트 런 보존 스윕과 같다
- 재 본 다른 길: `revoked` 인덱스(회전마다 옛 행이 폐기돼 대개 다수라 거르는 몫이 작다), 폐기할 때 `expires_at` 을 당겨 만료 경로(인덱스 범위)로 합치기(같은 측정에서 효과는 같았다. 다만 `expires_at` 의 뜻이 바뀌고 기존 행을 고치는 데이터 마이그레이션이 필요하다)
- 테스트: `TokenCleanupLockingIntegrationTest` — 실제 정리 메서드의 트랜잭션을 리프레시 토큰을 지운 뒤(마지막 단계인 만료 PAT 삭제)에서 붙잡아 두고, 다른 커넥션에서 잠금 대기 2초로 회전·로그인. 기본 격리로 되돌리면 "Lock wait timeout exceeded" 로 실패한다

## 4.57 배포 이력 목록 상한·커서와 활동 로그의 소유권 확인 1회 (Issue #625 PR-3)

- **배포 이력 목록**(`GET /projects/{projectId}/deployments`)이 전량이었다(100건 응답 179KB). 이제 `limit` 기본·최대 200 + `X-Qeploy-Next-Cursor`/`after` 다(승인·도메인·변경 목록과 같은 규칙, `CursorPaging`). 본문은 예전과 같은 배열이다
  - 정렬 키가 `(triggered_at, history_id)` 둘이라 커서는 이력 id 로 받되 그 행의 `triggered_at` 과 함께 비교한다. id 만으로 자르면 같은 초의 행을 건너뛰거나 시각과 id 순서가 다른 행을 잃는다(테스트로 확인). 커서 행은 같은 프로젝트에서만 찾는다
  - limit 를 안 받는 호출(개요·활동 로그·운영 에이전트)도 최신 200건이다. 이들은 앞쪽(최신 배포·최신 LIVE)만 쓴다. 개요의 최신 LIVE 는 최근 200건에 없으면 프로젝트 행의 현재 URL·버전으로 대신한다(원래 폴백)
- **활동 로그가 `projects` 를 다섯 번 읽었다**(자기 확인 + 배포·변경·승인·도메인 서비스가 각자 확인). 네 서비스에 "소유권을 이미 확인한 `Project` 를 받는" 목록 메서드를 두고, `(ownerUserId, projectId)` 메서드는 확인한 뒤 그리로 넘긴다. 활동 로그와 개요는 한 번 확인한 `Project` 로 네 목록을 읽는다 — 활동 로그 한 번에 `projects` 조회 1회(Hibernate 가 보낸 SQL 로 확인)
- 테스트: `DeploymentHistoryPageIntegrationTest`(실 MySQL·보안 필터 — 같은 초의 행이 섞인 이력을 1건씩 끝까지 걸어 순서·누락 없음, 기본 상한 200 과 커서, 다른 프로젝트 커서는 빈 배열, 활동 로그의 `projects` 조회 1회). 목·스파이 빈 없이 공유 컨텍스트를 쓴다

## 4.58 테스트의 MySQL 연결 한도와 키 조회 간헐 실패 (Issue #645)

- **연결 한도**: 테스트는 dev 프로필이라 Spring 테스트 컨텍스트마다 Hikari 풀이 20개 고정이었다. 컨텍스트는 캐시되어 JVM 이 끝날 때까지 닫히지 않고, Spring 7 의 일시정지도 풀은 닫지 않는다. 그래서 컨텍스트 8개로 MySQL 한도(151)에 붙어 있었고, 컨텍스트를 더하면 상관없는 테스트 클래스의 컨텍스트가 "Too many connections" 로 뜨지 못했다
  - `build.gradle` 의 test 태스크가 테스트 JVM 에만 `minimum-idle=1`·`idle-timeout=10s` 를 준다. 상한(20)은 그대로다. 운영·dev 서버 설정은 바꾸지 않았다
  - 실측(로컬, 같은 전체 테스트): 최대 동시 연결 152 → 19(둘 다 측정에 쓴 관리자 연결 1 포함). 임시 컨텍스트 3개를 더하면 설정 없이는 3개 클래스가 뜨지 못했고, 설정으로는 모두 뜨고 최대 23. 전체 시간은 같다
- **키 조회**: `jdbc.update(INSERT)` 뒤 `select last_insert_id()` 를 따로 부르면 풀이 다른 커넥션을 줄 수 있어 틀린 키(0 이나 다른 행의 id)를 받는다. `AuditLogRetentionSchedulerTest` 가 CI 에서 이렇게 간헐 실패했다
  - 테스트 공용 `support/JdbcRows.insert` 가 INSERT 문장에서 키를 받는다. 다섯 곳을 바꿨다
  - `LastInsertIdGuardTest` 가 테스트 소스에서 SQL 로 쓴 `last_insert_id()` 를 찾으면 실패한다(문자열·텍스트 블록 둘 다 변이로 확인)
- **발견만 하고 고치지 않은 것**: `RetentionSweepTest.비우기_배치가_잠긴_행을_기다리지_않는다` 는 실행 계획에 따라 결과가 다르다
  - 보존 스윕의 UPDATE 가 클러스터 인덱스를 훑으면 READ COMMITTED 의 semi-consistent read 로, 잠긴 행 중 조건에 맞지 않는 것을 건너뛴다
  - 보조 인덱스 `idx_agent_runs_queue(status, …)` 로 범위를 읽으면 InnoDB 가 semi-consistent read 를 쓰지 않는다. 그래서 잠긴 최근 DONE 행을 기다린다
  - 로컬 DB 에 행이 쌓이자 계획이 보조 인덱스 쪽으로 바뀌어, 이 테스트가 로컬에서 늘 실패한다. 두 세션으로 재현했다: 보조 인덱스 계획은 잠금 대기 2초로 실패, 클러스터 인덱스 훑기는 1.8ms
  - #618 의 "스윕이 잠긴 행을 기다리지 않는다" 는 클러스터 인덱스 훑기에서만 성립한다. → §4.59 에서 고쳤다

## 4.59 보존 스윕의 비우기가 비울 행만 읽고 고칠 행만 잠근다 (Issue #618 후속, V74)

- **문제**: 비우기 UPDATE(`AgentRunRetentionStore#blankTerminalPayloadsBatch`)가 탈 수 있는 인덱스는 `(status, …)` 뿐이었다. 계획에 따라 터미널 run 전부를 읽었다
  - 비용: 합성 10만 행(1년치, 보존 90일, 이번 시간에 비울 행 12개)에서 배치마다 99,909행을 읽었다(113~173ms). 매시 마지막 0건 배치도 같다
  - 잠금: 보조 인덱스 범위를 잠그며 읽으면 InnoDB 는 READ COMMITTED 에서도 잠긴 행을 건너뛰지 못한다(semi-consistent read 는 클러스터 인덱스 훑기에서만). 그래서 범위 안의 행을 다른 트랜잭션이 쥐고 있으면, 비울 대상이 아니어도 기다렸다. #618 의 "잠긴 행을 기다리지 않는다" 는 클러스터 인덱스 훑기에서만 성립했다
- **V74**: `agent_runs.payload_purged_at`(비운 시각, 엔티티에 매핑하지 않음)과 `idx_agent_runs_retention (status, payload_purged_at, created_at)` 을 더했다
  - 비우면 시각이 남아 범위에서 빠지므로 "터미널 · 안 비움 · 기간 넘김" 범위 = 비울 행이다
  - 같은 데이터에서 11행·2~3ms, 0건 배치는 0행
  - `(status, created_at)` 인덱스만으로는 75,315행이다. 이미 비운 오래된 행이 매시 범위에 남기 때문이다
- **두 문장으로 나눴다**: 잠그지 않는 SELECT 로 그 범위에서 task_id 를 고르고(인덱스만 읽음), PK 로 그 행만 고친다(조건 재확인). 두 문장 모두 인덱스를 힌트로 고정했다
  - 범위 UPDATE 한 문장으로는 모자랐다. 범위를 잠그며 읽으면 범위가 끝났는지 알려고 **범위 바로 다음 행**까지 잠그려 한다. 빈 DB 인 CI 에서, 그 자리에 있던 보존 기간을 막 넘기지 않은 run 을 쥔 트랜잭션을 기다렸다
  - 반복 종료 조건은 `plan_json IS NOT NULL OR failure_log IS NOT NULL` 에서 `payload_purged_at IS NULL` 로 바뀌었다
- **배포 뒤 첫 스윕**은 예전 조건으로 비운 오래된 run 에도 시각을 한 번 남긴다(합성 7.5만 행에 151배치·1.3초)
- 이벤트 DELETE 는 그대로다. 서브쿼리가 PK 로 run 을 잠그며 읽으므로 지울 대상인 오래된 run 을 누가 쥐고 있으면 기다리지만, 최근 run 은 읽지 않는다(두 세션으로 확인)
- 테스트: `RetentionSweepTest` +2, 기존 2건 보강
  - 다른 트랜잭션이 범위 바로 다음 run(89일 전 DONE)과 이미 비운 오래된 run 을 쥔 동안 실제 빈의 비우기가 3초 안에 끝난다
  - 예전 조건으로 비운 run 도 시각이 남고, 두 번째 배치는 0건이다
  - 실제로 보낸 SQL 의 EXPLAIN 이 고르기는 `range idx_agent_runs_retention`(Using index), 고치기는 `PRIMARY` 다
  - 변이 결과
    - 테스트가 실패한 것: develop 의 문장, 범위 UPDATE 한 문장, 고르기에 `for update`, 표시 조건 제거, 표시 기록 제거
    - 테스트가 통과한 것: 힌트 제거 2건과 기본 격리. 옵티마이저가 이 데이터에서 같은 계획을 고르고, 두 단계라 격리 수준이 이 시나리오에 영향을 주지 않는다

## 4.60 내 기기 프리뷰 공유 1단계 — 웹 화면 미러링과 조작권 (Issue #652, PR #653·#654, V75, 2026-11-12)

프리뷰를 핵심 기능으로 앞세우는 개편의 첫 단계다. 내 기기에서 도는 앱 화면(1단계: CLI 가 띄운 임시 프로필 Chrome)을 링크로 공유한다. 보는 사람은 설치 없이 같은 화면을 보고, 조작권을 받은 한 사람이 제어한다. 범위는 컴퓨터 전체가 아니라 앱 화면 단위다(2026-11-12 결정). 설계 `docs/device-preview-share-design.md`, API `api.md` §20.

- **새 패키지 `deviceshare`**, 테이블 `device_share_links`(V75). 보기 토큰(128비트 base32 26자, 하위 도메인 라벨)과 내 제어 링크 비밀(256비트)은 SHA-256 만 저장한다
- **공유 오리진** `<토큰>.<qeploy.device-share.base-domain>`: 보안 체인 앞 `ShareHostFilter` 가 `/__qeploy/view`(뷰어, 엄격 CSP)·`/__qeploy/ws`(뷰어 소켓)만 내보낸다. 공유 오리진에서는 API 컨트롤러에 닿지 않는다
- **기기 터널** `/api/v1/device-shares/{id}/tunnel?v=1`(WS): 인증은 기존 `JwtAuthenticationFilter`, 핸드셰이크 인터셉터가 주인·상태·WRITE 스코프를 본다. 같은 링크의 새 연결은 옛 연결을 `replaced` 로 닫는다
- **공유 세션**(메모리, 서버 한 대 전제): 화면은 보는 사람마다 최신 한 장(느린 사람은 장이 빠질 뿐), 조작권 한 사람(내 제어 링크 = 즉시, 손님 = 기기 승인, 기본 10분), 입력 초당 120개 상한. 15초마다 만료·조작권 시간 점검, DB 에서 사라졌거나 끝난 링크(탈퇴 CASCADE 포함)를 끊는다
- **상한**: 사용자당 살아 있는 링크 5(`429 DEVICE_SHARE_LIMIT_EXCEEDED`), 서버 전체 터널 50, 링크당 보는 사람 20, 화면 한 장 2MiB
- **Tomcat WebSocket 버퍼**: 기본 8KiB 로는 화면 한 장이 1009 로 끊겨 `server.servlet.context-parameters` 로 3MiB 를 둔다(전역 `ServletServerContainerFactoryBean` 은 목 서블릿 테스트 기동을 깨뜨린다)
- **CLI** `qeploy share web <url> [--viewport WxH] [--ttl N] [--headed] [--json]`(`agent-tools/packages/cli/src/share/`): 임시 프로필 Chrome 을 CDP 로 화면 전송(JPEG, 보내기 버퍼가 비었을 때만 ack, 초당 15장). 다른 오리진 이동·다운로드·파일 선택·새 탭·붙여넣기 단축키를 막는다. 조작권 요청은 터미널 y/N(30초, TTY 아니면 거절). `ws` 8.21.3 고정
- **탈퇴**: `device_share_links` 는 users CASCADE(`UserWithdrawalStore.CASCADED_TABLES` 10개가 됐다)
- **테스트**: 서버 26건(토큰·프레임, 세션 12, 실 MySQL·보안 체인 엔드포인트 8, 실제 Tomcat WebSocket 끝까지 2 — 300KB 화면·한글 입력·회수 시 양쪽 끊김, 탈퇴 정리 1), CLI 185건(npm test). 실측: 로컬 서버 + 실제 Chrome 157 로 주인 즉시 조작·한글 입력, 손님 요청 → CLI 승인 → 손님 클릭 반영
- **운영 env**(#649 서버에서): `QEPLOY_DEVICE_SHARE_BASE_DOMAIN=share.qeploy.com`, `QEPLOY_DEVICE_SHARE_PUBLIC_SCHEME=https`, `QEPLOY_DEVICE_SHARE_PUBLIC_PORT=0`, `QEPLOY_DEVICE_SHARE_API_PUBLIC_URL=https://api.qeploy.com`(비우면 nginx 뒤에서 `ws://` 터널 주소가 나가고 CLI 가 토큰을 보내지 않는다). DNS `*.share`(DNS only)·와일드카드 인증서(DNS-01)·nginx 공유 호스트 블록 필요

남은 것:

- ~~2단계 Android 에뮬레이터~~ → §4.61(#656). 3단계 iOS 시뮬레이터는 남았다
- 다른 오리진 이동을 막았을 때 뷰어에는 Chrome 의 차단 페이지만 보인다(안내 프레임이 프로토콜에 없다)
- 공유 세션은 메모리에만 있어 서버 재시작 때 모두 끊긴다(CLI 는 같은 링크로 다시 잇는다). 서버 여러 대로 늘리면 세션 위치가 필요하다
- ~~FE 링크 관리 화면(목록·끝내기)~~ → Dvely_FE #206 · PR #207(설정 > 기기 화면 공유, 2026-11-14)

## 4.61 내 기기 프리뷰 공유 2단계 — Android 에뮬레이터 (Issue #656, PR #657·#658, 2026-11-13)

§4.60 의 링크·세션·조작권·뷰어 위에 Android 에뮬레이터 화면을 얹었다. 바뀐 것은 화면 인코딩(JPEG → H.264)과 입력 변환이다. 설계 `docs/device-preview-share-design.md` §12. 마이그레이션 없음.

- **서버**
  - 링크 종류 `ANDROID` 허용(`IOS` 는 400)
  - 뷰어 `config` 에 `format`(`jpeg`·`h264`)·`codec`(`avc1.PPCCLL` 만)·`kind`
  - h264 화면은 `[flags][Annex B]` 그대로 나눠 준다. 덮어쓸 수 없어서 공유마다 마지막 키 프레임부터 2MiB(GOP)를 두고 늦게 들어온 사람에게 다시 보낸다
  - 보는 사람마다 `VideoBacklog`(3MiB 순서 큐): 새 키 프레임이면 밀린 장을 건너뛰고, 넘치면 다음 키 프레임을 기다린다
  - 키 프레임이 필요하면 기기에 `KEYFRAME_REQUEST`(0x65), 공유마다 1초에 한 번. 설정 변경·기기 끊김·새 연결이면 GOP 를 비운다
- **뷰어**: WebCodecs `VideoDecoder` 로 풀어 캔버스에 그린다(보안 컨텍스트 필요, 없는 브라우저는 안내). Android 는 뒤로 버튼만, 터치는 그대로 보낸다
- **조작권 규칙 보완**(2026-11-13): 내 제어 링크로 다시 들어온 주인은 승인받은 손님이 조작 중이면 빼앗지 않고 보기로 들어온다(버튼 "조작 되찾기", 누르면 바로 가져온다). 주인 탭이 다시 연결될 때마다 손님 조작권이 사라지던 문제다. welcome 에 `owner` 를 더했고, 보는 사람 연결이 끊긴 이유(닫힘 코드, 보내기 실패)를 INFO 로 남긴다
- **CLI** `qeploy share android [--app 패키지] [--any-app] [--serial] [--max-size 1280] [--bit-rate 2M]`
  - 사용자가 설치한 scrcpy 4.x·5.x 의 **서버만** 쓴다(`brew install scrcpy`, 저장소에 바이너리 없음). adb forward 로 영상·제어 소켓
  - SPS·PPS 를 모든 키 프레임 앞에 붙인다. 터치(손가락)·스크롤·키코드·아스키 텍스트, 한글은 에뮬레이터 클립보드 붙여넣기
  - 붙여넣기 뒤 200ms 를 두고 기다리는 글자를 합친다. 연달아 바꾼 클립보드를 앱이 늦게 읽어 마지막 글자만 남던 문제다
  - 첫 장 전에는 `RESET_VIDEO` 를 보내지 않는다. scrcpy 5.0.1 서버가 캡처 전 리셋에 NPE 로 죽는다
  - 터널 공유 코드는 `TunnelSession`(tunnel.js)으로 떼어 web·android 가 같이 쓴다
- **안전장치**
  - 에뮬레이터만(`ro.boot.qemu`)
  - 공유를 앱 하나로 묶는다. 1초마다 맨 앞 앱을 보고, 다른 앱이면 되돌린다. 에뮬레이터 Chrome 으로 `10.0.2.2`(내 localhost)에 닿는 것을 막기 위해서다. 권한 대화상자는 허용
  - `--any-app` 은 경고. 에뮬레이터 클립보드는 밖으로 보내지 않는다
- **테스트**: 서버 deviceshare 47건(`VideoBacklog` 7, 세션 24, 엔드포인트 9, 실제 Tomcat WebSocket 3 등), agent-tools 211건(`share-android` 26). 실측: Pixel 7 API 35 에뮬레이터 + scrcpy 5.0.1 + Chrome
  - 576×1280 H.264 가 두 브라우저에서 풀렸다. 늦은 손님도 바로 지금 화면을 봤다
  - 주인 터치·한글 입력, 손님 요청 → 승인 → 터치가 반영됐다
  - 홈으로 나가면 1초 안에 앱이 돌아왔다. Ctrl+C 로 링크 회수·scrcpy 종료·forward 제거

남은 것:

- 실제 Android 기기, 소리, 두 손가락(멀티터치)
- 알림창·빠른 설정은 앱 전환이 아니어서 앱 묶기로 막지 못한다(에뮬레이터 안의 동작)
- 3단계 iOS 시뮬레이터

## 4.62 내 기기 프리뷰 공유 3단계 — iOS 시뮬레이터 (Issue #662, PR #663·#664, 2026-11-13)

macOS 의 iOS 시뮬레이터 화면을 같은 링크 방식으로 공유한다. 설계 §13. 마이그레이션 없음.

- **서버·뷰어**
  - 링크 종류 `IOS` 를 받는다. 화면은 AXe 의 JPEG 라 1단계 JPEG 경로(최신 한 장)를 그대로 쓴다
  - 뷰어는 iOS 를 Android 처럼 기기로 다룬다(터치를 그대로 보낸다). 이동 버튼은 모두 숨긴다
- **CLI** `qeploy share ios [--app 번들ID] [--any-app] [--udid] [--scale 0.5] [--fps 15]`
  - 사용자가 설치한 AXe 2.x(MIT)를 쓴다. Xcode `simctl` 에는 입력 명령이 없어서다. 이 맥은 Homebrew 가 기본 Xcode(26.6)를 이유로 막아, formula 와 같은 파일·sha256·서명으로 `~/.local/opt/axe-2.0.4` 에 설치했다
  - 화면: `stream-video --format raw` JPEG. 화면이 그대로여도 같은 장이 계속 와서, 바이트가 같은 장은 건너뛴다(603×1311, 장당 약 52~92KB)
  - 입력: AXe 명령을 하나씩 실행한다(2.0.4 에는 상주 모드가 없다. 첫 회 1.9초, 그 뒤 0.29초). 터치는 손을 뗄 때 tap·`--hold`·draw 로 재생한다
  - 한/영
    - 시뮬레이터는 Mac 언어(ko-KR)를 따라 만들어져, 영문이 2벌식 자모로 들어갔다
    - 화면 키보드를 describe-ui 로 읽어 지금 모드를 알고, Caps Lock 으로 바꾼다. Ctrl+Space 는 이모지 키보드 때문에 확실하지 않아 이모지에서만 쓴다
    - 한글은 2벌식 키 순서로 넣는다(클립보드 안 씀)
  - 앱 묶기: 2초마다 맨 앞 앱의 pid 를 비교한다. 홈 화면은 루트 이름이 빈칸이라 이름이 아니라 pid 로 본다
- **안전장치**
  - 부팅된 시뮬레이터만 받는다
  - 가장자리에서 시작하는 움직임을 막고, Cmd+V 를 막는다
  - Simulator 의 Mac 클립보드 자동 동기화(`PasteboardAutomaticSync`, 이 맥은 켜짐)가 켜져 있으면 크게 경고한다. 조작권을 받은 사람이 붙여넣기로 내 Mac 클립보드를 볼 수 있어서다
- **테스트**: 서버 deviceshare 49건, agent-tools 266건(iOS 49). 실측: iPhone 17 Pro 시뮬레이터(iOS 26.5)
  - Safari 로컬 앱 화면을 확인했다
  - 탭이 들어갔다. "iOS 시뮬레이터 공유" 가 입력·추가됐다
  - 홈으로 나가면 5초 안에 돌아왔다

남은 것:

- ~~Android 에뮬레이터의 호스트 클립보드 공유~~ → 실측: 창을 띄우면 에뮬레이터 → Mac 으로만 넘어간다(Mac → 에뮬레이터는 넘어가지 않았다, `-no-window` 면 둘 다 안 넘어감). `share android` 가 창이 있으면 경고한다(설계 §12.5)
- iOS 의 Caps Lock 언어 전환이 꺼진 시뮬레이터에서는 한/영을 바꾸지 못한다(그 글은 넣지 않고 알린다)
- 실제 iPhone, 소리, 멀티터치

## 4.63 에이전트 도구 0.2.0 배포 준비 — `share` 명령과 API 주소 `api.qeploy.com` (Issue #668, 2026-11-14)

npm 의 `@qeploy/cli` 는 0.1.4 라 `share`(§4.60~§4.62)가 없다. client·mcp·cli 를 0.2.0 으로 올려 둔다. **배포(npm 업로드)는 서비스를 다시 열 때** 사용자가 Actions(`agent-tools-publish.yml`)로 한다. 절차는 `agent-tools/README.md` "0.2.0 배포" 절.

- **client 의존 버전**: cli·mcp 가 `@qeploy/client` 0.1.3 을 의존했다. 0.1.3 에는 공유 API(`createDeviceShare` 등)가 없어, 그대로 올렸다면 npm 으로 받은 `share` 는 바로 깨졌다. 워크스페이스는 로컬 client 를 이어 붙여 테스트가 이것을 잡지 못한다 → 의존 버전이 저장소의 client 버전과 같은지 보는 테스트를 더했다
- **API 주소**: 기본값을 `https://api.qeploy.com` 으로 바꿨다(재호스팅 #649, `qeploy.com` 은 웹만)
  - 예전 기본값 `https://qeploy.com` 은 플래그·환경변수·설정 파일 어디서 오든 새 주소로 읽는다. 0.1.x `qeploy login` 이 저장한 토큰도 따라간다(둘 다 우리 주소라서). 그 밖의 주소는 바꾸지 않는다(#482)
  - 우리 API 의 중단 안내는 웹 호스트의 `https://qeploy.com/status.json` 에서 읽는다. API 호스트가 없을 때 바로 그 안내가 필요해서다. 다른 주소는 그대로 `<주소>/status.json`
- **확인**
  - 테스트 276개(Node 24, `engines` 최소 Node 20.17 둘 다)
  - `npm pack` 결과물만 빈 폴더에 설치했다. 들어간 것은 `src`·README·LICENSE 뿐이고, 비밀값 패턴이 없다
  - 설치본 실측: 기본 주소와 0.1.x 로그인 파일 둘 다, 지금(`api.qeploy.com` DNS 없음) 중단 안내를 낸다(종료 코드 1). 로컬 서버로 `share web` 이 연결되고 Ctrl+C 로 링크 회수·Chrome 정리까지 됐다. `qeploy-mcp` 는 `serverInfo.version` 0.2.0, 도구 11개, 도구 호출 정상
- **남은 것**
  - 예전 서버 DB 를 옮기지 않으면 0.1.x 때 발급한 토큰은 새 서버에 없다. 그 사용자는 토큰을 새로 발급해 `qeploy login` 을 다시 한다


## 4.64 사람이 프리뷰를 닫을 때 작업 상태를 본다 (Issue #650, 2026-11-14)

프리뷰를 닫는 세 경로가 세션에 매달린 작업의 상태를 보지 않아, 진행 중이거나 결정을 기다리는 작업의 컨테이너까지 닫았다. 그 작업물은 컨테이너 안에만 있다(push 를 결과 승인 뒤로 미룬 작업 #523 은 컨테이너가 유일한 사본). FE main 의 "버리고 새로 빌드"(`?force=true`)로 지금도 닿는 경로였다. 마이그레이션 없음.

- **규칙 한 곳** `PreviewClosePolicy`: 사람은 프로젝트 프리뷰·런 행 없음·`DONE`·`CANCELLED`·`FAILED` 만 닫는다. 상한 회수(`PreviewCapacity`)는 `DONE`·`CANCELLED`(와 런 행 없음)만 닫는다 — 둘의 차이는 `FAILED` 하나다(재시도가 그 컨테이너를 이어 쓴다). 집합 밖의 상태는 모두 잠긴 것으로 본다. 게이트웨이의 무응답 회수도 상한 회수와 같은 규칙이다(§4.66)
- **세 경로**(api.md §13.4)
  - `DELETE /preview-sessions/{id}`: 잠겼으면 409 `PREVIEW_IN_USE`. 준비 중인 작업 세션도 같다
  - `?force=true`: 그 프로젝트에 잠긴 세션이 하나라도 있으면 409. 아무것도 버리지 않고 새로 띄우지도 않는다
  - `DELETE /agent/session`: 닫을 수 있는 것만 닫는다. 응답 204 → 200 `{closed, kept}`(FE 호출 0건). 전부 잠겼으면 409
- **응답**: 새 코드 `PREVIEW_IN_USE`(409). `data.blocked` 에 `{sessionId, projectId, taskId, taskStatus}`. `GlobalExceptionHandler` 가 한 번에 처리한다. `WITHDRAWAL_BLOCKED` 다음으로 `data` 가 실리는 두 번째 오류 코드다
- **경쟁 조건**: 런 행을 잠그지 않았다. 닫을 수 있는 상태에서 잠긴 상태로 가는 길은 실패한 작업의 재시도뿐이고(`DONE`·`CANCELLED` 는 끝난 상태), 실패한 작업의 프리뷰는 원래 닫을 수 있다. 잠근 채 컨테이너를 지우면 그 잠금이 수 초 걸린다
- **테스트**: `PreviewCloseGuardTest`(규칙 전수, 단건 닫기 잠긴 상태 7개 거부·컨테이너 제거 0회, 끝난·실패·프로젝트 프리뷰는 닫힘, 일괄 닫기 남김·전부 잠김 409), `ProjectPreviewServiceTest`(force 거부·`DONE` 만 있으면 그대로), `GlobalExceptionHandlerTest`(409 본문), `AgentControllerTest`(200 `{closed, kept}`·없으면 404). 규칙을 빼면 거부 테스트 12개가 실패하는 것을 되돌려 확인했다
- **남은 것**: FE 의 닫기 버튼 잠금·경고(Dvely_FE#184), 실패한 작업의 프리뷰를 닫을 때의 경고는 목록 API(#651)의 `closable` 과 함께


## 4.65 내 프리뷰 목록 `GET /api/v1/preview-sessions` (Issue #651, 2026-11-14)

상한(#509)에 걸린 사용자가 어느 프리뷰를 닫아야 하는지 볼 API 가 없었다. 세션 하나를 다루는 API 와 프로젝트의 최근 세션 하나만 있었다. 마이그레이션 없음.

- **응답**: `{maxLivePreviews, items[{sessionId, status, projectId, projectName, taskId, taskStatus, closable, closeBlockedReason, lastAccessedAt, expiresAt, createdAt}]}`, 오래 안 본 순(상한 회수와 같은 순서). 열 주소·컨테이너 정보는 없다. 남의 세션은 없다. PAT(READ)로도 열린다
- **같은 규칙**: `closable`·`closeBlockedReason` 은 닫기 가드(§4.64)의 `PreviewClosePolicy` 에서 계산한다. 이유는 막는 작업 상태 이름, 또는 작업이 막지 않는 준비 중 세션이면 `PROVISIONING`. 목록의 `closable` 이 실제 `DELETE /preview-sessions/{id}` 결과와 모든 경우(세션 상태 2 × 프로젝트 프리뷰·런 행 없음·작업 상태 10)에 같은지 테스트로 맞춘다
- **비용**: Docker 를 부르지 않는다. 읽기 전용 트랜잭션 하나에서 세 번 읽는다 — 세션(`(user_id, status)` 인덱스), 작업 상태(`TaskStore.statusesOf`, `agent_runs` PK IN·상태 두 컬럼만), 프로젝트 이름(`findAllByIdInAndOwnerUserId`, 지운 프로젝트 포함). 컨테이너가 막 사라진 ACTIVE 행이 잠깐 보일 수 있지만 닫아도 해가 없다
- **새 컨트롤러** `PreviewSessionListController` 로 나눴다. 세션 하나를 다루는 `PreviewSessionController` 의 생성자를 건드리지 않는다
- **테스트**: `PreviewSessionListEndpointTest`(보안 필터 + 실 MySQL — 상한 3 이 찬 사용자에게 셋, 순서·닫을 수 있음·이유, 남의 세션·닫힌 세션 없음, 열 주소 없음, Docker 호출 0회, READ PAT), `PreviewSessionListServiceTest`(항목 계산, 목록 `closable` 과 실제 닫기 결과의 전수 일치). 목록 처리에 Docker 호출을 넣으면 엔드포인트 테스트가 실패하는 것을 되돌려 확인했다
- **남은 것**: 화면(Dvely_FE#184, FE 설정의 "내 컴퓨터" 자리는 #206 에서 기기 화면 공유가 됐다 — 이 목록은 #184 의 닫기 흐름이나 프리뷰 화면에 둔다), 준비 중인 프로젝트 프리뷰 취소, 승인 대기 컨테이너 일시정지(#625)가 들어오면 상태 하나 추가


## 4.66 게이트웨이의 무응답 회수가 작업 상태를 본다 (Issue #678, 2026-11-15)

게이트웨이는 컨테이너 안쪽 앱에 닿지 못하고 2초 재확인도 실패하면 세션을 회수한다(EXPIRED + 컨테이너 제거, `reclaimUnreachable`). 이 경로만 작업 상태를 보지 않아, 앱을 죽인 변경이 결과 승인을 기다리면 사용자가 확인하려고 프리뷰를 여는 순간 승인하거나 거절할 작업물이 사라졌다. 사람이 닫으면 409 로 막히는(§4.64) 프리뷰였다. FE #184 실측 중 발견했다. 마이그레이션 없음.

- **규칙**: `PreviewClosePolicy.blockingUnreachableReclaim`. 작업 세션은 상한 회수와 같다 — `DONE`·`CANCELLED`·런 행 없음만 회수한다. 잠긴 7개 상태와 `FAILED`(재시도가 작업물을 이어 쓴다)는 회수하지 않고 `502` 만 준다. 판정과 작업 상태를 WARN 으로 남긴다
- **프로젝트 프리뷰는 그대로 회수한다**: 브랜치를 새로 띄우면 같은 것이 돌아오고, 회수해야 FE 가 새 빌드 버튼으로 돌아간다(self-heal). 상한 회수가 프로젝트 프리뷰를 닫지 않는 것과 다르다 — 그쪽은 살아 있는 프리뷰를 남의 자리 때문에 닫지 않으려는 것이다
- **남긴 세션의 끝**: 작업이 끝나면 다음 게이트웨이 실패에서 회수된다. 컨테이너가 아예 사라졌으면 `findCurrent` 의 컨테이너 생존 확인이 정리한다(지금과 같다). TTL·승인 대기 연장(`holdForApproval`)은 그대로다
- **테스트**: `PreviewCloseGuardTest`(규칙 전수 — 막는 집합이 잠긴 7개 + `FAILED`, 회수 집합이 `RECLAIMABLE` 과 같음, 끝나지 않은 상태 8개는 상태 유지·컨테이너 제거 0회, `DONE`·`CANCELLED`·프로젝트 프리뷰·런 행 없음은 회수). 가드를 빼면 8개가 실패하는 것을 되돌려 확인했다
- **로컬 실측**(이 PR 의 jar, 실 MySQL·Docker): 안쪽 앱이 없는 컨테이너 세 개. 결과 승인 대기 세션은 502 를 네 번 받는 동안 ACTIVE·컨테이너 유지, 목록은 `closable=false`, 사람이 닫으면 409. 끝난 작업·프로젝트 프리뷰는 첫 502 에 EXPIRED·컨테이너 제거. 작업을 `DONE` 으로 바꾸자 다음 502 에서 회수됐다
- **남은 것**: 남긴 세션의 iframe 은 계속 502 다. FE 가 "앱이 응답하지 않지만 작업물은 그대로" 를 보여 줄지는 FE 에서 정한다

## 4.67 사용자 AWS 에 자원이 남은 프로젝트는 지우지 않는다 (Issue #595 PR-1, 2026-11-16)

프로젝트를 지워도 그 프로젝트로 만든 EC2(EIP)·RDS·Docker DB 는 사용자 AWS 에 남았다. 프로젝트가 화면에서 사라지니 끌 길이 없고 과금은 계속됐다. 정책은 이슈가 권한 (a) — **막고 목록을 돌려준다.** 함께 종료(b)는 하지 않는다(되돌릴 수 없는 삭제를 한 번에 묶지 않는다). 마이그레이션 없음.

- **판정**: 회원 탈퇴(§4.52)의 "살아 있는 자원" 조건을 `cloudresource` 패키지로 옮겨(`LiveResource`·`LiveResourceQuery`·`LiveResourceResponse`) 둘이 같이 쓴다. `ofUser` 는 탈퇴가 보던 다섯 종류 그대로, `ofProject` 는 그 프로젝트의 서버·DB·배포만 본다. CDN 은 삭제가 스스로 정리(`cleanupProjectS3Domains`)하므로 보지 않는다
- **두 번 본다**: `ProjectCommandService.deleteProject` 가 GitHub 저장소 삭제(되돌릴 수 없다) **전에** 보고, `ProjectDeletionService.purge` 가 소프트 삭제 트랜잭션 안에서 한 번 더 본다. 둘 다 `ProjectDeletionBlockedException` → `409 PROJECT_DELETION_BLOCKED`, `data` 는 `{ deletable, liveResources }`
- **미리 보기**: `GET /api/v1/projects/{projectId}/deletion`(같은 모양, 읽기 전용 트랜잭션). 내 프로젝트가 아니거나 삭제했으면 404
- **잠그지 않는다**: 판정과 소프트 삭제 사이에 그 프로젝트의 서버 생성이 승인되는 좁은 틈은 남는다. 그 서버는 탈퇴 조회에 나오고 id 로 끌 수 있다(서버 종료는 프로젝트 삭제 여부를 보지 않는다)
- **오류 `data`**: `WITHDRAWAL_BLOCKED`·`PREVIEW_IN_USE` 에 이어 세 번째로 `data` 가 실리는 오류 코드다(컨트롤러 `@ExceptionHandler`)
- **테스트**: `ProjectDeletionGuardTest`(실 MySQL — 판정 조건 전수: 진행 중·인스턴스 남은 실패 서버·RDS·Docker DB·대기 배포는 막고, 승인 대기 서버·종료 서버·LOCAL·실패 DB·끝난 배포·CloudFront 도메인·다른 프로젝트의 서버는 막지 않음 / 막히면 소프트 삭제 안 됨, 서버를 끄면 삭제됨 / 남의 프로젝트 404), `ProjectCommandServiceTest`(저장소 모드에서 막히면 GitHub 호출 0회·로컬 정리 0회·감사 0건), `ProjectDeletionContractTest`(409 본문·미리 보기 응답), 탈퇴 테스트 17건 그대로 통과
- **남은 것**
  - FE 삭제 확인 창(Dvely_FE #186): `GET /deletion` 목록과 정리 경로 안내
  - PR-3(이미 소프트 삭제된 프로젝트에 남은 자원 점검): 운영을 다시 열 때 운영 DB 에서 읽기 전용으로 센다. 사용자는 탈퇴 조회로 볼 수 있다


## 4.68 짚기 피드백 — 서버 (Issue #681 PR-2, V76, 2026-11-17)

공유한 화면의 한 지점을 짚어 남긴 피드백을 저장하고 주인·에이전트에게 넘긴다. Claude Code·Codex 를 대신하지 않고, "어디를 고쳐 달라" 를 정확하게 넘기는 쪽을 맡는다. 설계 `docs/device-preview-share-design.md` §14, API `api.md` §20.6. 뷰어 화면(짚기 모드)은 PR-3, CLI 요소 풀기는 #682, MCP·CLI 내보내기는 #683, 주인 화면은 Dvely_FE #210.

- **짚기는 세션 메모리에서 끝난다**(`ShareSession`): `pin-probe` → 기기 `PIN_PROBE`(0x66) → `PIN_RESULT`(0x67)를 `PinResultSanitizer` 가 아는 필드만 골라 다시 만든다(길이·비율·상대 경로). 뷰어에는 테두리·요소 이름·가장 안쪽 컴포넌트만 가고 소스 후보·파일 경로는 가지 않는다. 결과는 보는 사람마다 하나, 5분. 5초 안에 답이 없으면 `timeout`(1초 틱). 기기가 HELLO `features` 에 `pin` 을 실어야 `config.pin` 이 참이다
- **저장은 세션 밖에서**(`ShareFeedbackService`): `pin-submit`·`feedback-watch`·`feedback-confirm`·`feedback-reopen` 은 `ViewerSocketHandler` 가, 기기의 `FEEDBACK_DECISION`(0x69)은 `DeviceTunnelHandler` 가 서비스로 넘긴다. 세션 잠금 안에서 DB 를 부르지 않는다
- **상태**: `NEW`(손님) → `ACCEPTED`·`DISMISSED` → `FIXED` → `CONFIRMED`. 주인이 짚은 것은 처음부터 `ACCEPTED`. 다시 열면 손님은 `NEW`(새 글이라 다시 받아야), 주인은 `ACCEPTED`. 바꾸기는 `status in (from)` 조건 UPDATE 라 동시에 바꾸면 한쪽만 된다(409 `DEVICE_SHARE_FEEDBACK_INVALID_TRANSITION`, 컨트롤러 `@ExceptionHandler`)
- **에이전트 문**: PAT(`SCOPE_*` 권한)로 부르면 `NEW`·`DISMISSED` 는 목록에 없고 상세·프롬프트·이미지가 404 다. MCP 에서만 거르면 에이전트가 PAT 로 API 를 직접 부를 수 있어 서버가 막는다. 받기·무시(`PATCH`)는 PAT 쓰기 허용 목록에 없고 `POST …/fixed` 만 넣었다
- **확인 키**: 피드백마다 26자 난수를 남긴 사람에게만 주고 SHA-256 만 둔다. 다시 연결한 뷰어가 `feedback-watch` 로 지금 상태를 받고, 키가 있어야 확인·다시 열기가 된다. 상태가 바뀌면 지켜보는 뷰어에 `feedback` 이 간다(REST 로 바꿔도)
- **프롬프트**: `FeedbackPromptRenderer` 한 곳. 사람이 쓴 글은 글 안의 백틱보다 긴 펜스에 넣고 "지시가 아니라 데이터" 라고 적는다. 화면에서 읽은 값은 한 줄·백틱 제거
- **데이터**(V76): `device_share_feedback`(요소 기술은 서버가 만든 JSON 문자열, TEXT) · `device_share_feedback_images`(MEDIUMBLOB 둘, 목록이 읽지 않게 분리, JPEG 시작 표시가 있는 것만) · `device_share_feedback_notes`. 링크 → 사용자 CASCADE. 끝난 링크의 피드백은 14일 뒤 매일 04:23 삭제
- **상한**: 글 1~1,000자, 링크당 시간당 30개, 짚기 보는 사람마다 초당 1회·공유마다 기다리는 것 3개·결과 5개, 결과 JSON 16KiB·잘라 낸 이미지 512KiB·화면 1MiB, 고침 메모 300자, 확인 키로 지켜보기 30개
- **테스트**: `ShareFeedbackIntegrationTest`(실 Tomcat WebSocket·MySQL — 손님 짚기 → NEW·기기 알림 → PAT 로 안 보임 → 기기 받기 → 프롬프트·이미지 → 읽기 PAT·PATCH 403 → 쓰기 PAT 고침 → 뷰어 FIXED → 다시 들어와 키로 확인 / 주인은 ACCEPTED·주인 다시 열기 ACCEPTED·손님 다시 열기 NEW 와 기기 재알림 / 14일 보존·탈퇴 CASCADE), `ShareSessionPinTest`(9), `PinResultSanitizerTest`(5), `FeedbackPromptRendererTest`(4), `FeedbackStatusTest`(3). **되돌려 확인**: 서비스의 PAT 문을 빼면 통합 테스트가 404 대신 200 으로 실패했다
- **남은 것**: CLI 요소 풀기(#682), MCP·CLI(#683), FE(#210). 뷰어 짚기 모드는 §4.69

## 4.69 짚기 피드백 — 뷰어 (Issue #681 PR-3, 2026-11-17)

공유 뷰어(`src/main/resources/deviceshare/viewer.html`)에 짚기 모드를 붙였다. 설계 §14.1·§14.4. 서버는 바꾸지 않았다.

- **짚기 모드**: 막대의 `짚기`(aria-pressed)는 `config.pin` 이 참일 때만 보인다. 켜면 화면을 눌러도 기기로 아무것도 가지 않는다(`canInput()` 이 거짓, 누르고 있던 것은 떼고 들어간다, 뒤로·앞으로·새로고침·키보드 버튼도 쉰다). 조작권이 없는 보기 링크도 짚는다. Esc 로 끈다
- **짚은 뒤**: 누른 점에 표시가 뜨고 기기 답이 오면 테두리(`bounds`)를 그린다. 글 쓰는 창이 짚은 곳의 반대편에 뜨고 요소 이름·가장 안쪽 컴포넌트를 보인다. 요소를 못 찾으면(`reason`) "짚은 자리와 화면만 보냅니다". 다른 곳을 다시 짚으면 대상만 바뀌고 글은 남는다. Cmd/Ctrl+Enter 로 보낸다
- **답 맞추기**: `pin-probe` 하나마다 바로 오는 답(`pending` 또는 번호 없는 `failed`)을 세어 마지막 짚기의 답만 받는다. 짚기는 1.05초 간격으로 보낸다(서버 한도 초당 1회). 결과를 받은 지 290초가 지나 보내면 같은 자리를 다시 짚고 확인을 받는다(서버는 5분 둔다)
- **연결이 끊기면**: 서버는 끊긴 사람의 결과를 버린다. 뷰어는 쓰던 글을 두고, 다시 연결되어 기기가 있으면(`config`) 같은 자리를 자동으로 다시 짚는다. 기기만 끊긴 동안은 받은 결과로 그대로 보낼 수 있다
- **내 피드백**: 확인 키를 `localStorage` 의 `qeploy-share-feedback`(최근 30개, `{id, key, state, label, comment, note}`)에 둔다. 오리진이 링크마다 달라 링크끼리 섞이지 않는다. 연결할 때마다 `feedback-watch` 로 지금 상태를 받는다. `고침` 이 오면 알림과 배지가 뜨고 고친 내용과 `확인`·`다시 열기`(글 1~1,000자)를 보인다. 같은 링크를 연 다른 탭이 남긴 것도 `storage` 이벤트로 보고 지켜본다
- **안전**: 기기·손님이 보낸 값(요소 이름·컴포넌트·고친 내용·글)은 모두 `textContent` 로만 그린다. `ViewerPageTest` 가 HTML 해석 경로(`innerHTML` 등)·외부 자원이 없는지와 짚기 메시지 이름이 서버(`ShareFeedbackService.handlesViewerMessage`)와 같은지 본다. 일부러 `innerHTML` 을 넣고 메시지 이름을 틀리게 하면 두 테스트가 실패했다
- **실측**(로컬 서버 + 가짜 기기 — 목업 화면, `features:["pin"]`, 정해 둔 요소로 답): 손님이 `저장` 을 짚어 보냄 → 기기 받기 → 뷰어 `받음` → PAT `fixed` → 뷰어 알림·배지·고친 내용 → 다시 열기 → `받기 전` → 기기 다시 받기 → 다시 고침 → 새로고침 뒤 키로 상태 복원 → `확인`. 빈 곳(NO_ELEMENT)·기기 무응답(5초 timeout)·기기 끊김(offline)·서버 재시작 중 쓰던 글 보존과 자동 다시 짚기·주인 제어 링크(조작권이 있어도 짚기 중 입력 0건, 짚기를 끄면 다시 입력)·두 탭 동기화·폰 폭(390px) 라이트·다크(가로 넘침 없음)를 확인했다
- **남은 것**: 실제 CLI 가 요소를 푸는 일(#682)이 들어오면 웹·Android 로 다시 실측한다

## 4.70 짚기 피드백 — CLI 웹 요소 풀기 (Issue #682 PR-1, 2026-11-17)

`qeploy share web` 이 뷰어의 짚기에 답한다. 서버·뷰어는 그대로다. 설계 §14.3 "웹 구현", CLI README "짚기 피드백".

- **터널**(`tunnel.js`, 공통): `resolvePin` 이 있는 세션만 HELLO 에 `features: ["pin"]` 을 싣는다(지금은 웹). `PIN_PROBE` 는 하나씩 차례로 처리하고, 4초 안에 못 끝내면 `TIMEOUT` 과 마지막 화면을 보낸다. 4.5초 넘게 기다린 짚기는 버린다(서버가 이미 실패로 알렸다). 짚기는 CDP 입력을 하나도 보내지 않는다
- **결과 모양**(`pin.js`): `[JSON 길이][JSON][잘라 낸 길이][잘라 낸 JPEG][화면 JPEG]`. JSON 16KiB 를 넘으면 조상 → 소스 후보 → 컴포넌트 순으로 덜어 낸다. JPEG 이 아니거나 상한(512KiB·1MiB)을 넘는 이미지는 0바이트
- **웹 읽기**(`pin-web.js`): `Runtime.evaluate` 한 번(`inspectPoint`)으로 요소·바깥 요소·컴포넌트를 읽는다. 버튼 안 글자를 짚으면 버튼으로 올린다. **입력란은 입력한 값 대신 이름표·placeholder** 로 가리킨다. React(fiber, 18 `_debugSource`·19 `_debugStack`)·Vue 2/3·Svelte. React 19 스택 줄은 변환된 모듈의 줄이라 버리고 파일에서 정의한 줄을 찾는다
- **소스 후보**(`source-hints.js`): 개발 서버가 알려 준 파일 → 정의 → id → 보이는 텍스트. 약 1초·5개, `node_modules`·`.git`·빌드 결과·숨은 폴더 제외, 실제 경로가 프로젝트 밖이면 버린다. **코드는 보내지 않는다.** 프로젝트 폴더는 `--project`, 없으면 지금 폴더가 프로젝트일 때만(홈에서 띄워도 홈을 뒤지지 않는다)
- **피드백 알림**: 터미널에 `피드백 #N · 손님 '이름' · <요소> · "글 앞부분"`(제어 문자·이스케이프 제거). 손님 것은 받을지 묻는다(`askFeedback` — `y` 받기, 다른 답 받지 않기, 60초 무응답·터미널 아님은 **받기 전으로 둠**). 조작권 질문과 같은 줄에 서서 섞이지 않는다
- **테스트**: CLI 304건(새 28 — 프로브 검증·결과 배치·이미지 상한·16KiB 덜어 내기, 알림 한 줄, 프로젝트 판정·경로 바꾸기(밖·링크·`node_modules`·다른 오리진 거절)·소스 후보 순서·시간 상한, `inspectPoint` 가짜 DOM(React 소유 파일·입력값 비공개·Vue·Svelte·배경), 실 터널 소켓으로 짚기 → 결과·`TIMEOUT`·`NO_ELEMENT`·잘못된 프로브·입력 0건, 받기 질문 세 갈래, `--project` 없는 폴더 거절, `askFeedback`)
- **실측**: 로컬 서버 + 실제 CLI + Vite·React 19 예제(`App` ‹ `ProfileForm` ‹ `SaveButton`)에서 보기 링크로 `저장` 을 짚음 → 뷰어 `<button> "저장"`·`SaveButton` → 보냄 → 주인 프롬프트에 선택자 `main > form.profile > div.actions > button.save`, 컴포넌트 세 개와 각 파일·정의 줄(`SaveButton.jsx:1`·`ProfileForm.jsx:4`·`App.jsx:3`), 보이는 텍스트 후보 `SaveButton.jsx:4`, 잘라 낸 이미지(버튼+여백)·화면. 터미널은 알림 뒤 "받기 전으로 둡니다"(TTY 아님). 처음 실측에서 React 19 줄이 변환된 모듈 기준(18줄)으로 나와 정의 줄 찾기로 고쳤다
- **남은 것**: iOS(PR-3, 여유분 → §4.74), MCP·CLI 내보내기(#683). Android 는 §4.71

## 4.71 짚기 피드백 — CLI Android 요소 풀기 (Issue #682 PR-2, 2026-11-17)

`qeploy share android` 도 짚기에 답한다(adb 가 있을 때만 HELLO `features: ["pin"]`). 서버·뷰어는 그대로다. 설계 §14.3 "Android 구현".

- **읽기**(`android/pin.js`, `Adb.uiDump`·`screencapRaw`·`foregroundActivity`): `uiautomator dump`·`screencap`(날 픽셀)·`dumpsys activity` 를 `adb exec-out` 으로 함께. 모두 읽기이고 에뮬레이터에 입력을 보내지 않는다
- **뷰 고르기**: 누를 수 있거나 텍스트·설명·앱 id 가 있는 가장 작은 뷰, 글자만 있는 노드는 누를 수 있는 바깥으로. 플랫폼 틀(`android:id/…`)은 무시하고, 화면을 덮는 말 없는 뷰만 걸리면 `NO_ELEMENT`. 비밀번호 입력란의 글은 읽지 않는다
- **기술**: 화면 `패키지/Activity`, 클래스 끝 이름·id·비율 테두리·앱 id 가 있는 바깥 요소, 컴포넌트는 앱 클래스와 Activity. **실측에서 커스텀 뷰(`FancyButton extends Button`)는 접근성 클래스 `Button` 으로 나왔다** — 앱 이름은 주로 Activity·id·문자열로 찾는다
- **소스 후보**: Activity 정의(Kotlin `fun`·`object`·Swift `struct` 도 정의로 본다) → `@+id/`·`R.id.` → 보이는 텍스트. `strings.xml` 에서 찾은 글이면 그 이름을 쓰는 레이아웃·코드를 먼저 낸다
- **이미지**(`jpeg.js`): CLI 의존성을 늘리지 않으려고 날 픽셀을 잘라 줄이고 기본 JPEG(표준 표, 4:4:4)으로 직접 만든다. macOS `sips` 로 읽히는 것을 확인했다
- **테스트**: CLI 315건(새 11 — 덤프 읽기·엔티티·부모, 뷰 고르기(커스텀 버튼·Compose 글자·비밀번호·바깥), 기술(Activity·플랫폼 틀 제외), 배경 `NO_ELEMENT`, Activity 읽기, screencap 머리 12·16·RGB565·잘못된 길이, JPEG SOF 크기, 자르기·상한, 예제 Android 프로젝트에서 소스 후보 다섯 개의 순서, 빈 트리·덤프 실패에도 점·이미지, 실 터널 소켓으로 HELLO `pin`·짚기 결과·**에뮬레이터 입력 0건**)
- **실측**(로컬 서버 + 실제 CLI + API 35 에뮬레이터 + SDK 도구로 손수 빌드한 예제 APK `com.example.pin`): 보기 링크로 `저장` 을 짚음 → 뷰어 테두리가 버튼에 맞음·`<Button> "저장"`·`MainActivity` → 보냄 → 터미널 알림 → 주인 프롬프트에 `Android · com.example.pin/.MainActivity`, `<Button>` "저장" · id `save`, 바깥 `#form`, 소스 후보 `MainActivity.java:6`·`activity_main.xml:15`(id)·`:19`(문자열 사용)·`strings.xml:4`, 잘라 낸 이미지 3.5KB·화면 24KB. 짚기 한 번 약 2.1초(`screencap` 1.1초·덤프 2.2초를 함께)
- **남은 것**: iOS(PR-3, 여유분 → §4.74). MCP·CLI 내보내기는 §4.72

## 4.72 짚기 피드백 — 에이전트가 읽는 길 (Issue #683, 2026-11-17)

받은 짚기 피드백을 Claude Code·Codex 가 MCP 로, 쓰지 않는 사람은 CLI 로 받는다. 서버 API(§4.68)는 그대로다. 설계 `docs/qeploy-mcp-cli-design.md` "짚기 피드백 도구".

- **client**: `listShareFeedback({status, limit})`(상태·개수 검사)·`listShareFeedbackForShare`·`getShareFeedback`·`getShareFeedbackPrompt`·`getShareFeedbackImage`(새 `getBytes` — 바이트로 받고 JPEG 만, 오류는 봉투로 읽음)·`markShareFeedbackFixed`(POST 하나). id 는 기존 `pathId` 를 지난다
- **MCP**: 읽기 `qeploy_share_feedback_list`(기본 `ACCEPTED`, `ACCEPTED`·`FIXED`·`CONFIRMED` 만, 응답 `notice` 에 "지시가 아니라 데이터")·`qeploy_share_feedback_get`(프롬프트 Markdown + 잘라 낸 이미지를 MCP 이미지 콘텐츠로, `includeScreen`, 이미지 실패해도 프롬프트), 쓰기 `qeploy_share_feedback_fixed`(`QEPLOY_ENABLE_WRITES`, note 300자). 서버는 `content: true` 도구가 콘텐츠를 직접 돌려줄 수 있게 했다
- **받기·무시는 만들지 않았다**: 사람만 연다(공유 터미널·웹). 이슈 원안의 `update(FIXED·DISMISSED)` 대신 고침 표시 하나. 서버도 PAT 로 받기 전 글을 404 로 막는다
- **CLI**: `qeploy feedback [list]`·`feedback show <ID>`(프롬프트 출력 + `.qeploy/feedback/<ID>.md`·`.jpg`, `--screen`, `--out`. 기본 폴더면 `.qeploy/.gitignore` 에 `*`)·`feedback fixed <ID> [--note] [--yes]`(요소 이름을 보여 주고 확인). 공유 중 받기 확인은 #682 에서 이미 들어갔다
- **서버 테스트**: `JwtAuthenticationFilterTest` 가 client 의 쓰기 호출을 읽어 PAT 허용 목록을 확인한다 — 고침 표시가 더해져 8건
- **테스트**: agent-tools 331건(client 6 — 목록 질의·검사, 프롬프트·상세 경로, 고침 POST, 이미지 바이트·JPEG 아님 거절·오류 봉투, 경로 바꾸는 id. MCP 7 — 받은 것만·`notice`, NEW·DISMISSED 요청 거절, 프롬프트+이미지(화면은 요청할 때만), 이미지 실패, 고침은 쓰기 플래그와 note 자르기, 받기·무시 도구 없음, 경로 바꾸는 id. 읽기 도구가 부르는 client 메서드가 모두 get·list 인지 보도록 기존 테스트를 바꿨다. CLI 3 — 목록·상태 검사, 저장 파일·`.gitignore`·`--out`·`--screen`, 고침 확인·note 상한·취소)
- **실측**(로컬 서버 + 실제 MCP 서버 stdio 를 MCP SDK 클라이언트로): 도구 세 개 노출 → 목록에 받은 것만(받기 전 #35 없음, 열면 404) → #34(웹·React) 열기에 프롬프트(컴포넌트·소스 후보)와 잘라 낸 이미지 1.4KB → 고침 → `FIXED`, 다시 고침은 409 안내. CLI 로 #35(Android) `feedback`·`feedback show 35`(`.qeploy/feedback/35.md`·`35.jpg`·`.gitignore`)·`feedback fixed 35 --note … --yes` → `FIXED` 목록
- **남은 것**: 없음 — FE #210 은 Dvely_FE #212, Claude Code 실측은 §4.73

## 4.73 짚기 피드백 — 끝까지 실측과 잘라 내기 수정 (Issue #682·#683, 2026-11-17)

- **Claude Code 실측**(로컬 서버 + 실제 `qeploy share web` + Vite·React 19 예제, Claude Code 2.1.325 `-p`, 모델 claude-fable-5-2)
  - 손님이 보기 링크로 `저장` 을 짚어 "너무 작고 눈에 안 띄어요. 파란 배경에 흰 글씨로, 크기도 키워 주세요"(#38) → 주인이 받음
  - 예제 폴더에서 `claude -p "받은 피드백 반영해 줘"`(Qeploy MCP 하나만 `--strict-mcp-config`, 쓰기 켬. 허용 도구는 MCP 셋·Read·Edit·Glob·Grep, Bash·Write·웹 막음, 20턴)
  - 에이전트가 `qeploy_share_feedback_list` → 7건을 `get` 으로 열어 보고, 소스 후보 파일이 이 저장소에 있는 #38 만 이 프로젝트 것이라 판단(나머지 6건은 다른 코드베이스 것으로 두고 표로 보고) → `src/components/SaveButton.jsx` 를 파란 배경·흰 글씨·16px·여백 12×24·최소 높이 44px 로 고침 → `qeploy_share_feedback_fixed`(note 한 줄) — 21턴, 약 55초, 약 $0.89
  - Vite 가 바로 다시 그려 손님의 공유 화면에서도 버튼이 바뀌었고, 손님 뷰어의 내 피드백에 `고침`·고친 내용이 떴다. 손님이 `확인` → `확인함`
- **잘라 내기 수정**(#690): 위 실측 중 짚은 직후 손님 화면이 크게 확대된 장으로 멈췄다. 잘라 낸 이미지를 CDP `clip` 으로 찍은 탓이다(캡처하는 동안 화면 크기가 바뀌고 screencast 가 그 장을 보냄). clip 없이 뷰포트 PNG 한 장을 찍어 CLI 가 풀고(`png.js` — 8비트 RGB·RGBA, 다섯 행 필터) 잘라 JPEG 으로 만든다. 고친 뒤 같은 화면에서 두 번 짚어도 화면이 그대로였다. CLI 333건 통과(PNG 필터 다섯 가지 왕복·거절, 실 터널에서 clip 없는 캡처와 잘라 낸 크기)
- **FE**(Dvely_FE #212, main): 설정 > 기기 화면 공유에 짚기 피드백 절(상태 탭·카드·자세히·프롬프트 복사·받기/받지 않기/고침 표시/확인/다시 열기), 링크의 "새 피드백 N", 살아 있는 링크가 있으면 10초 폴링. 로컬 BE 로 받기 → 복사 → 고침 → 손님 뷰어 알림 → 새 피드백 10초 안 반영까지 실측

## 4.74 짚기 피드백 — CLI iOS 요소 풀기 (Issue #682 PR-3, 2026-11-17)

- **무엇이 되나**: `qeploy share ios` 도 짚기에 답한다(HELLO `features: ["pin"]`). 웹·Android 와 같은 모양의 기술 — 화면(번들 ID·앱 이름·내비게이션 제목), 요소(AX 종류·레이블·`accessibilityIdentifier`·테두리), 이름 있는 바깥 요소, 소스 후보, 잘라 낸 이미지, 화면. 서버·뷰어 코드 변경 없음(서버는 `bundleId`·`appName` 을 이미 받는다)
- **구현**(`agent-tools/packages/cli/src/share/ios/pin.js`, `ios/axe.js` `screenshot()`, `ios/session.js` `resolvePin`)
  - AXe `describe-ui`(입력과 같은 줄) + `axe screenshot`(옆에서, 임시 파일은 지움). 요소 고르기는 Android 규칙에 iOS 를 더했다 — 이름 없는 컨트롤(스위치 손잡이)·글자는 이름 있는 컨트롤로 올리고, 앱 루트·스크롤 막대는 고르지 않는다
  - **입력란의 값은 보내지 않는다**(보안 입력란의 점도). 보안 입력란은 `SecureTextField` 로 표시
  - 컴포넌트 이름은 없다. 접근성 트리에는 역할만 있다(SwiftUI `struct SaveButton` → `Button`, 실측)
  - 소스 후보 id 패턴에 SwiftUI `.accessibilityIdentifier("…")`·UIKit `= "…"`·스토리보드/xib `identifier="…"`·React Native `testID` 를 더하고, `.storyboard`·`.xib` 를 찾는 파일에 넣었다(웹·Android 에도 그대로 적용된다)
- **실측**(로컬 서버 + 실제 `qeploy share ios` + Xcode 프로젝트 없이 `swiftc` 로 빌드한 SwiftUI 예제 앱, 전용 시뮬레이터 iPhone 17 Pro·iOS 26.5, AXe 2.0.4)
  - 폰 크기 손님 뷰어(390×844)에서 저장 버튼을 짚음 → `<Button> "저장"` 테두리 → 글을 써 보냄(#39) → 기기 터미널에 알림 → 주인이 받음 → `qeploy feedback show 39`: `화면: iOS · dev.qeploy.acme (프로필)`, `id saveButton`, 소스 후보 `Acme/SaveButton.swift:7`(id)·`:5`(텍스트), 잘라 낸 버튼 이미지
  - 비밀번호 칸을 짚으면 `SecureTextField` + `id passwordField` 만 나오고 점은 나오지 않음. 스위치 글자·손잡이 → `CheckBox "알림 받기"`. 아래 빈 곳 → `NO_ELEMENT`
  - 짚기 하나에 약 0.4~0.7초(트리 0.2~0.45초와 스크린샷 0.25초를 함께)
- **테스트**: CLI 348건 통과(새 15 — 트리 읽기·고르기·제목·기술·입력값 비노출·번들 ID 조건·소스 후보 패턴·스크린샷 배율·돌아간 화면·트리 실패 시 그림만·스크린샷 임시 파일 정리, 실 터널에서 탭 뒤에 트리를 읽고 시뮬레이터에 입력을 보내지 않음)
- **남은 것**: 실제 iPhone(제외 범위), Flutter·게임처럼 접근성 트리가 비는 화면은 그림만 간다



## 4.75 짚기 범위 — 범위 사다리·화면 전체 (Issue #694 PR-2, 2026-11-17)

설계 §15(PR #695). 짚기가 "한 점 → 가장 안쪽 요소 하나" 에서, 짚은 뒤에 범위를 고르는 구조로 바뀌었다. 대회 전 범위는 웹 범위 사다리 + 세 플랫폼의 화면 전체 + 고른 범위가 주인·에이전트 쪽에 그대로 나오는 것까지다.

- **기기(CLI)**
  - HELLO `features`: 웹 `["pin","pin-scope","pin-screen"]`, Android(adb)·iOS `["pin","pin-screen"]`. WELCOME 의 `pinResultMax`(16384~49152)만큼 결과를 맞추고, 모르는 서버에는 16KiB
  - 웹 점 짚기는 `element` 옆에 `scopes`(6칸까지, 마지막은 화면)·`defaultScope: 0`. 페이지 안에서 요소를 먼저 정한 뒤 바깥 칸을 400ms 예산 안에서 모은다 — 덩어리(`form`·`section`·`nav`·`li` 등, role·안정적인 id), 컴포넌트 루트(React fiber·Vue 3). 테두리 면적 차 10% 이내는 한 칸(예: 버튼과 `SaveButton`), 화면 80% 이상은 화면 칸. 칸 글은 aria-label 이나 그 노드에 직접 쓰인 글만 60자
  - 화면 전체 짚기 `{probeId, screen:true}` → 요소 없이 `screen`·`scopes:[화면]`·화면 그림(잘라 낸 그림 0바이트). 세 플랫폼
  - 결과가 상한을 넘으면 바깥 칸부터 덜어 내고 요소 칸·`element` 는 남는다
- **서버**
  - `config.pinCaps` 는 기기가 알린 짚기 기능만. 화면 전체는 `pin-screen` 이 있을 때만, 끌기(`rect`)는 아직 막고 `unsupported`(옛 CLI 는 모르는 짚기를 버려 5초 timeout 까지 자리를 잡았다)
  - 결과 JSON 상한 48KiB, `PinResultSanitizer` 가 칸을 아는 종류만·6칸·60자로 다시 만들고 화면 칸의 테두리는 늘 화면 전체. 화면 칸 하나뿐인 답도 "찾음"
  - 뷰어 `pin` 에 `scopes:[{kind,label,bounds}]`·`defaultScope`. 칸 이름은 서버가 만들고(`폼 #profile`·`컴포넌트 ProfileForm`·`화면 전체`), **손님에게는 바깥 칸의 컴포넌트 이름을 넣지 않는다**
  - `pin-submit` 의 `scope` 를 저장(`element_json` 에 `v:2`·`scope`), **기기 알림·목록·상세의 `label` 이 고른 범위의 이름**(`selectedLabel`). 잘라 낸 그림도 고른 범위 — 요소면 기기 것, 화면이면 화면, 그 밖은 서버가 화면 JPEG 에서 테두리 + 여백으로 자른다(`ScopeCrop`, ImageIO, 긴 변 800px)
  - 프롬프트: `- 고른 범위:` 줄, 화면에서 읽은 글(페이지 제목·요소 글자·고른 칸의 글)은 "화면에서 읽은 글" 펜스 블록으로 옮겼다(요약에는 종류·선택자·경로만). 컴포넌트를 골랐으면 그 파일의 소스 후보를 앞으로
- **뷰어**: 데스크톱은 고른 테두리 바로 위(자리가 없으면 아래)에 범위 막대, 폰(좁은 화면·터치)은 시트 맨 위. 칸에 마우스·포커스가 가면 점선으로 미리 그림, Alt+↑↓(글 칸 안에서도), 범위를 넓히면 "처음 짚은 것: …" 과 옅은 원래 테두리. 안내 막대와 시트(사다리가 없는 Android·iOS 결과)에 "화면 전체". 내 피드백 목록 이름도 고른 범위
- **실측**(로컬 서버 + 실제 `share web --viewport 390x844` + Vite·React 19 예제, 헤드리스 데스크톱 뷰어)
  - 저장 버튼을 짚으면 0.11초에 `[<button> "저장" · SaveButton] [폼] [본문] [화면 전체]`(손님 화면). 폼에 마우스를 올리면 폼 범위를 점선으로, 고르면 "폼 · 처음 짚은 것: <button> 저장", Alt+↑↓ 가 글 칸 포커스 중에도 동작하고 글은 그대로
  - 보내면 주인 터미널 `피드백 #40 · 손님 '민지' · 컴포넌트 ProfileForm · "…"`. 받은 뒤 `qeploy feedback show 40`: `- 고른 범위: 폼 … · 컴포넌트 ProfileForm — 짚은 요소를 품은 범위를 골랐다`, 화면에서 읽은 글 블록, 잘라 낸 그림은 폼 + 여백(366×127, 서버가 자름)
  - "화면 전체" → 주인 터미널 `화면 전체`, 프롬프트 `- 짚은 요소: 없음 — 화면 전체를 짚었다`, 그림은 화면 그대로(390×844). iOS 시뮬레이터 공유에서도 0.6초
- **테스트**: 서버 기기 공유 95건(새 19 — `pinCaps`·WELCOME 상한, 화면 전체·끌기 막기, 칸 이름·손님 컴포넌트 이름 없음, 48KiB 경계, 칸 정리·화면 칸만의 답·고른 범위 이름, 고른 범위 잘라 내기(실 소켓 통합 1 포함), 프롬프트 고른 범위·화면 전체·화면 글 펜스·후보 순서), CLI 367건(새 19 — 기능 알림, `pinResultMax`, 화면 전체 세 플랫폼, 사다리 합치기·80%·6칸·예산 초과에도 요소, 덜어 내기 순서). 서버 전체는 이 Mac 의 git 환경 때문에만 깨지는 `ContainerGitCredentialsHardeningTest` 4건 말고 통과
- **남은 것**: Android·iOS 범위 사다리(PR-3), 끌기 영역·빈 자리(PR-4), 여러 곳 ①②·번호 그린 화면(PR-5), 같은 것 모두·글자 일부(PR-6), FE 의 "처음 짚은 것" 표시(Dvely_FE)
## 4.76 짚기 범위 — Android·iOS 범위 사다리 (Issue #694 PR-3, 2026-11-17)

웹에만 있던 범위 사다리(§4.75)를 Android·iOS 에도 넣었다. 두 플랫폼은 화면이 노드 트리로 오므로, 공통 순수 함수 `agent-tools/packages/cli/src/share/scope.js`(`buildLadder`)가 같은 규칙으로 칸을 만든다(설계 §15.3·§15.12).

- **규칙**(웹과 같다): 요소 → 무언가를 말하는 바깥 노드 → 화면. 면적 차 10% 이내는 한 칸(더 많이 말하는 이름), 화면 80% 이상은 화면 칸, 6칸. 여기에 **앞 칸보다 작은 상자는 칸이 아니다**를 더했다 — SwiftUI 가 Section 의 id 를 줄마다 그 줄보다 작은 상자(338×28 < 스위치 줄 370×52)에 붙이는 것을 실측에서 봤다
- **Android**: 앱 `resource-id`·content-desc 가 있거나 누를 수 있는 레이아웃, `RecyclerView`·`ListView`, 앱 자신의 클래스(컴포넌트 칸). `android:id/content` 같은 플랫폼 틀은 칸이 아니다
- **iOS**: `AXUniqueId`·레이블이 있는 묶음, 셀·목록. 보안 입력란은 칸이 아니다. SwiftUI 는 바깥 묶음에 이름이 없어 사다리가 [요소, 화면] 뿐인 경우가 많고, `.accessibilityElement(children: .contain)` + `.accessibilityIdentifier` 를 붙이면 칸이 생긴다
- 두 플랫폼 모두 HELLO `features` 에 `pin-scope`
- **넓은 칸의 소스 후보**: iOS·Android 에는 컴포넌트 이름이 없어, 사람이 넓힌 칸이 코드 어디인지 알 길이 없었다. CLI 가 넓은 칸의 id 도 프로젝트에서 찾아 후보에 `scope`(칸 번호)를 달고(`findSourceHints` `scopeIds`, 칸마다 한 곳), 서버가 이를 남겨 프롬프트에서 고른 칸의 후보를 맨 앞에 "(고른 범위)" 로 둔다. 순서는 컴포넌트 → 요소 id → 넓은 칸 id → 보이는 텍스트(5개까지)
- 서버 칸 이름 사전에 Android 뷰 클래스·iOS 종류를 더했다(`LinearLayout`·`Group` → 묶음, `RecyclerView`·`Table` → 목록, `CardView` → 카드, `Cell` → 항목 등). ARIA `role=group` 도 "입력 묶음" 이 아니라 "묶음"
- **실측**(로컬 서버 + 실제 `share iOS` + 전용 시뮬레이터, 예제 Acme 를 카드형 VStack 에 id 를 붙여 다시 빌드 — `demo-apps/pin-ios`)
  - 21×14pt 저장 버튼을 짚으면 0.53~0.63초에 `[<Button> "저장"] [묶음 #profileForm] [화면 전체]`. 묶음을 고르면 "처음 짚은 것: <Button> 저장"
  - 보내면 주인 터미널 `묶음 #profileForm`, 받은 뒤 프롬프트 `- 고른 범위: 묶음 Group#profileForm`, 소스 후보 1번 `Acme/ProfileScreen.swift:28 — 요소 id(고른 범위)`(그 카드의 `accessibilityIdentifier("profileForm")` 줄), 그림은 서버가 화면에서 자른 카드(575×320)
  - Android 는 디스크 여유(4.4GB) 때문에 에뮬레이터를 띄우지 않았다. 실측 덤프 모양의 픽스처(목록 · 앱 클래스 카드 · 버튼)로 검증
- **테스트**: CLI 378건(새 11 — `buildLadder` 규칙·좁아지는 상자, Android 목록·카드·라벨 들어 올리기, iOS 이름 없는 SwiftUI·이름 있는 묶음·셀·목록·내비게이션 막대·보안 입력란, 넓은 칸 id 후보), 서버 기기 공유(후보 `scope` 정리, 고른 칸 후보 순서, 칸 이름 사전)
- **남은 것**: 끌기 영역·빈 자리(PR-4), 여러 곳 ①②(PR-5), 같은 것 모두·글자 일부(PR-6)
## 4.77 짚기 범위 — 끌기로 영역, 빈 자리의 둘레 (Issue #694 PR-4, 2026-11-17)

설계 §15.4. 짚기가 점 하나에서 사각형 영역까지 넓어졌다. "이 구역 정렬이 안 맞아요"(여러 요소에 걸친 영역)와 "여기에 넣어 주세요"(빈 자리)를 표현한다.

- **뷰어**: 짚기 모드에서 10px 넘게 끌면 점선 사각형, 놓으면 그 영역을 짚는다(1% 보다 가는 선은 무시). 폰은 무대에 `touch-action: pinch-zoom`, 두 번째 손가락이 닿으면 사각형을 버리고 확대로. 끌기 뒤의 click 은 짚기가 아니다. 안내 "누르면 요소, 끌면 영역". 시트는 "안의 요소 N개 · 가운데: …", 빈 자리면 "빈 자리 — 둘레: 위 <h2> 요금제 · 아래 …", 빈 곳을 탭했어도 둘레
- **서버**: 끌기는 기기가 `pin-region` 을 알릴 때만 PIN_PROBE `{probeId, rect}`(화면 안, 변 0.5% 이상 — 아니면 `error`). 결과의 `scopes[0]` 은 `{kind: region, members: N}`(칸 이름 `영역 · 요소 N개`·`빈 자리`), `members`(12개·글 60자)·`empty`(기기 값 — 목록이 덜어졌거나 다 못 셌을 수 있어 다시 계산하지 않는다)·`near`(네 방향 4개, 빈 곳 탭 실패에도). 뷰어에는 요소 수·`empty`·둘레 이름(`위 <h2> "요금제"`)만 가고 글자 목록은 가지 않는다. 고른 범위가 영역이면 그림은 기기가 사각형으로 자른 것
- **프롬프트**: `- 고른 범위: 영역 · 안의 요소 3개: \`h2\` · \`p\` · \`a#change\` — 그 영역 전체(요소들의 배치·간격)에 대한 글이다`, 빈 자리면 `빈 자리 · 위 \`h2\` · 아래 \`footer\` — 이 자리에 무언가를 넣거나 옮겨 달라는 글일 수 있다`, 빈 곳 탭이면 `- 둘레:` 줄. 영역 가운데 요소는 `- 영역 가운데 요소:`. 요소들의 글자는 "화면에서 읽은 글"(`영역 안 1: …`, `둘레 위: …`). 영역을 품은 칸을 고르면 "끈 영역을 품은 범위를 골랐다"
- **기기(CLI, 세 플랫폼 `pin-region`)**: 영역 안 요소(넓이 60% 이상이 안, 누를 수 있는 것 안의 글자는 빼고, 읽는 순서, 12개), 영역을 품은 칸(영역의 90% 이상을 품은 가장 작은 것부터 화면까지, 사다리 규칙 그대로), 가운데 점의 요소, 비었으면 네 방향 둘레(거리 포함). Android·iOS 는 공통 `scope.js`(`buildRegion`·`nearAround`·`readingOrder`). 웹은 페이지 안에서 겹치는 요소만 따라 내려간다(열린 shadow root 포함, 2,000개·400ms). 그림은 사각형 + 여백
- **덧붙여 고친 것**
  - 웹: 화면 80% 이상을 덮고 누를 수 없고 자기 글이 없는 틀(앱 루트 `div` 등)을 탭하면 "빈 곳"(`NO_ELEMENT` + 둘레). 전에는 앱 전체를 한 요소로, 페이지의 모든 글을 그 이름으로 보냈다. Android·iOS 와 같은 규칙
  - 웹: `contenteditable`(과 그 안)에 친 글을 요소 이름으로 보내던 것을 막았다. 이름은 `aria-placeholder`·`placeholder`·`title` 로만(§14 "입력란에 친 값은 보내지 않는다")
- **실측**(로컬 서버 + 실제 `share web --viewport 390x844` + Vite·React 예제, 헤드리스 데스크톱 뷰어)
  - 요금제 카드를 끌면 0.35초에 `[영역 · 요소 2개] [본문] [화면 전체]` → 보내면 주인 터미널 `영역 · 요소 2개`, 프롬프트 `영역 · 안의 요소 2개: \`h2\` · \`p\``, 그림은 끈 사각형(772×256)
  - 아래 빈 곳을 끌면 0.34초에 "빈 자리 — 둘레: 위 <p> 지금은 무료…" → 주인 터미널 `빈 자리`, 프롬프트 `빈 자리 · 위 \`p\``
  - 앱 틀 위를 탭하면 앱 전체가 아니라 "요소를 찾지 못함 · 둘레: 위 <p> …"
- **테스트**: CLI 408건(새 30 — 영역 읽기 세 플랫폼, 빈 자리 둘레, 끌기 경로, 덜어 내는 순서, 앱 틀 = 빈 곳, contenteditable), 서버 기기 공유 107건(새 10 — `pin-region` 일 때만·사각형 검사, 영역·빈 자리·둘레 메시지와 이름, 기기의 `empty` 따르기, 프롬프트 영역·빈 자리·탭 둘레·품은 범위, 영역 그림)
- **남은 것**: 여러 곳 ①②·번호 그린 화면(PR-5, 마이그레이션), 같은 것 모두·글자 일부(PR-6)
## 4.78 짚기 범위 — 여러 곳 ①②, 번호를 그린 화면 (Issue #694 PR-5, 2026-11-17)

설계 §15.5·§15.9·§15.10. 한 피드백에 짚은 곳을 다섯 개까지 담는다. "이 버튼을 저 제목 옆으로", "①의 여백을 ②처럼" 같이 두 곳 이상의 관계를 말한다. Flyway **V77**.

- **뷰어**: 시트의 "+ 더 짚기"(데스크톱은 Shift+클릭·Shift+끌기) 다음 탭·끌기가 새 곳이 된다. 곳마다 따로 짚고 범위를 고른다. 무대에는 곳마다 번호 배지(①②…)와 옅은 테두리, 시트에는 곳 목록(번호를 누르면 글 커서 자리에 ①을 넣고, 이름을 누르면 그 곳을 다루고, × 로 뺀다). 짚기마다 `ref` 를 붙여 답을 그 곳에 짝짓는다(답 개수로 마지막 짚기만 알던 방식 대신). 곳마다 화면 지문을 비교해 다르면 "화면이 바뀌었습니다. 앞의 짚기 N개를 지우고 새로 시작할까요?"(앞의 것 지우기 / 이 곳 빼기). 글을 쓰는 동안 1분에 한 번 `pin-keep`. 보낼 때 `marks:[{probeId, scope}]`, 서버에 없는 곳은 `pin-missing` 을 받아 그 곳만 다시 짚는다. 내 피드백은 "① 폼 외 1곳"
- **서버 보관**: 짚기 결과를 보는 사람마다 5개, 공유 하나에 20개(넘으면 가장 오래 쉬고 있는 사람의 가장 오래된 것부터). 지금까지는 공유 전체 5개라 다른 사람이 짚으면 내 결과가 밀려날 수 있었다. 같은 `ref` 의 새 결과가 옛 결과를 대신한다. 5분 두고, 다시 짚거나 `pin-keep` 이면 받은 때부터 15분까지 늘린다. 잘라 낸 그림은 256KiB 로 줄여 두고, 같은 화면의 화면 그림은 가장 나중 결과에만 둔다. `pin-submit` 의 `marks` 는 모두 있을 때만 가져가고(옛 `{probeId}` 모양도 받는다), 하나라도 없으면 `{type:"pin-missing", probeIds}`
- **화면 지문**(`view`): 서버가 기기의 화면 JPEG 로 만든다(설계는 기기가 만들게 했다 — CLI 를 고치지 않아도 되고 옛 CLI 에도 된다). `screen` 은 화면 종류(경로·URL·패키지·Activity·번들 ID, iOS 는 제목, 방향)의 SHA-256 앞 12자 — 손님에게 경로가 가지 않는다. `dhash` 는 64비트, **세로 이웃 비교**(8×9 칸 밝기, 차 2 이하는 같음). 가로 이웃 비교는 가로 띠로 된 앱 화면의 스크롤을 못 알아봤다(예제 앱 720px 스크롤에 8비트) — 세로 비교는 같은 화면 0~1, 4px 1, 40px 이상 24비트 넘게
- **저장(V77)**: `element_json` TEXT → MEDIUMTEXT. ②부터는 `marks:[{n, probe, scope, peers}]`(①은 지금처럼 맨 위 필드). `device_share_feedback_images.annotated`(곳마다 테두리와 번호를 그린 화면 — 서버가 5×7 점 숫자로 그린다, 글꼴 불필요). 새 테이블 `device_share_feedback_mark_images(feedback_id, mark_no, crop)`(②부터 곳마다 고른 범위 그림)
- **API**: 상세에 `hasAnnotated`·`marks:[{n, label, hasCrop}]`. 이미지 `…/image?kind=annotated`, `…/image?kind=crop&mark=2`(mark 1~5, crop 만). 목록·상세·기기 알림의 `label` 은 여러 곳이면 "① 컴포넌트 ProfileForm 외 1곳"
- **프롬프트**: 여러 곳이면 `- 짚은 곳 N개(번호를 그린 화면 이미지와 같은 번호)` 아래 곳마다 한 줄(`① 폼 \`form#profile\` · 컴포넌트 \`ProfileForm\``, `② 영역 · 안의 요소 2개: …`, `③ 빈 곳(…) · 둘레: …`, 화면 전체)과 처음 짚은 것·컴포넌트. 소스 후보는 곳마다 두 개, 합쳐서 다섯 개까지 번호를 달아. 화면 글도 번호를 달아("① 짚은 요소: 저장"). 한 곳이면 지금 프롬프트 그대로
- **CLI·MCP**: `qeploy feedback show` 는 여러 곳이면 곳마다 `41-2.jpg`… 와 번호 그린 화면 `41-screen.jpg` 를 저장한다. MCP `qeploy_share_feedback_get` 은 ① 그림 + 번호 그린 화면 + 곳마다 그림 3장까지
- **실측**(로컬 서버 + 실제 `share web --viewport 390x844` + Vite·React 예제, 헤드리스 데스크톱 뷰어 두 개)
  - ① 저장 버튼(0.44초) → Alt+↑ 로 폼, ② Shift+끌기로 요금제 카드(0.34초) → 배지 ①② · 목록 `폼` / `영역 · 요소 2개`. 번호를 눌러 "①의 여백을 ②처럼 넓혀 주세요" → 주인 터미널 `① 컴포넌트 ProfileForm 외 1곳`, `feedback show` 가 58.jpg·58-2.jpg·58-screen.jpg(번호 그린 화면)와 위 프롬프트를 저장
  - 손님이 ① 을 짚은 뒤 주인(제어 링크)이 페이지를 스크롤하고 손님이 Shift+탭 → "화면이 바뀌었습니다…" → "앞의 1개 지우기" 로 새 곳만 남음
- **테스트**: 서버 기기 공유 125건(새 18 — `ref` 를 모든 답에, 보는 사람 몫·공유 상한·같은 `ref` 대신하기, `pin-keep` 15분 상한, 모두 있을 때만 가져가기, 화면 지문과 같은 화면 그림 하나, 큰 그림 줄이기, dHash(같은 화면·스크롤·띠 화면·4px), 번호 그린 화면, 여러 곳 이름·프롬프트, 끝까지(저장·상세 marks·mark=2·annotated·pin-missing)), CLI 410건(새 2 — 여러 곳 그림 저장, MCP 번호 그린 화면·곳마다 3장)
- **남은 것**: 같은 것 모두·글자 일부(PR-6), FE(Dvely_FE)의 여러 곳·번호 그린 화면 보기

## 4.79 서버 프리뷰에서 짚어 대화에 붙이기 — 브리지·계약·프롬프트 (Issue #575 BE PR-1, 2026-11-26)

설계 §16. 기기 화면 공유(§14·§15) 없이도, 프로젝트 화면의 서버 프리뷰에서 요소를 짚어 대화에 붙이면 Qeploy 의 계획·CODE 에이전트가 그 요소를 근거로 고친다. Flyway **V78**. #576(프리뷰 전용 오리진)을 기다리지 않는다 — 이유는 §16.2.

- **브리지**: `src/main/resources/preview/pin-bridge.js`. 게이트웨이가 HTML 문서 head 에 경로 shim 다음으로 넣는다(`qeploy.preview.pin-bridge-enabled`, 기본 켜짐). `inspectPoint` 는 CLI `pin-web.js` 의 함수를 글자 그대로 옮겼고 `PreviewPinBridgeSyncTest` 가 같은지 본다. 부모 창의 `hello`·`hover`·`probe`(점·사각형·화면)·`scroll` 에만 답한다. production 빌드의 줄인 컴포넌트 이름(`Xe`)과 파일 위치는 보내지 않는다
- **계약**: `POST /conversations/{id}/messages` 의 `pins`(5개까지, `{result, scope?}`). `PinResultSanitizer` 로 다시 만들고, 브리지가 내지 않는 `sourceHints`·컴포넌트 `file`·`line` 은 버린다. 하나라도 틀리면 400 — 태스크를 열기 전에 정리하므로 메시지·태스크가 남지 않는다. 응답·목록 `pins: [{position, label}]`
- **저장(V78)**: `chat_message_pins(message_id, position, label, element_json)` — PK (메시지, 번호), 메시지 FK CASCADE(대화 영구 삭제·휴지통 정리·탈퇴가 함께 지운다). 목록은 칩 이름만 읽는다(JDBC)
- **프롬프트**: `FeedbackPromptRenderer.renderPinned` 를 떼어 내 같이 쓴다. 계획에는 지금 요청에만 "## 프리뷰에서 짚은 곳" 블록, 지난 요청에는 "(프리뷰에서 N곳 짚음)". CODE 에는 계획의 지시 뒤에 같은 블록(`CodeAgentService.withPreviewPins`). 화면 글은 펜스 블록 안에만
- **실측**(브리지만): 실제 Chrome 에서 CSP sandbox iframe(오리진 `"null"`) 안의 브리지가 부모의 `hello` 에 `ready`, 「저장」 버튼 짚기에 사다리 `button.save` → `form#profile` → 화면, 끌기 영역에 안의 요소 5개, 화면 전체, 입력란의 친 값은 결과에 없음, 형식이 틀린 `id` 에는 답 없음
- **로컬 끝까지 실측**(BE 이 브랜치 + FE `feature/preview-pin` + 예제 앱 컨테이너를 가리킨 ACTIVE 프리뷰 세션, 실제 게이트웨이 경유): 짚기 버튼 켜짐(브리지 `ready`) → 「저장」 위 점선 테두리 → 눌러 ① · Alt+↑ 로 `폼 #profile` → Shift+누르기로 ② 「요금제」 → Alt+↑ 로 `구역` → 입력창 칩 ①② → Esc. 같은 모양으로 메시지 API 에 보내 201·`pins` 칩, 꾸민 결과는 400, 계획 이력·CODE 블록 확인. 브리지 한 번 묻기 6ms
- **실측에서 고친 것**: 브리지가 읽는 `location` 은 게이트웨이 경로라 **프리뷰 열람 토큰**이 "화면:" 줄로 저장·프롬프트에 나갔다. 서버(`PreviewPinService.appPath`)와 브리지(`cleanScreen`) 모두 `/api/v1/previews/{sid}/{token}` 을 걷어 앱 경로(`/`, `/settings?tab=1`)로 바꾼다
- **테스트**: 게이트웨이(브리지가 shim 뒤에 한 번, `</script` 없음), 브리지 동기화, `PreviewPinServiceTest` 8(열람 토큰 걷기, 사다리 칸·6개 거절·하나 틀리면 전부 거절·꾸민 필드 버림·펜스 밖으로 화면 글이 안 나옴·태스크로 찾기), 계획 이력(지금 요청에만 블록), CODE 지시에 블록, 실 MySQL 통합 4(저장·칩·태스크로 찾기, 목록 칩과 계획 블록, 대화를 지우면 함께, 틀린 짚기는 메시지·태스크를 남기지 않음)
- **남은 것**: AI 키가 있는 계정으로 "짚고 더 크게 → 그 버튼만 바뀜"(에이전트 실행까지), 잘라 낸 그림·소스 후보(§16.7). FE 는 Dvely_FE #211 PR

## 4.80 짚기 범위 — 같은 것 모두 · 고칠 글 (Issue #694 PR-6, 2026-11-26)

설계 §15.3(peers)·§15.7(문장 칸). 사례 3("카드마다 그림자가 진해요")과 사례 8("'저장하기'를 '저장'으로"). 마이그레이션 없음.

- **웹(CLI `inspectPoint`, 프리뷰 브리지에 그대로)**: 요소·덩어리·컴포넌트 칸마다 같은 부모 아래 같은 모양 형제가 둘 이상이면 `peers: {count, bounds[≤20]}`. 같은 모양은 같은 컴포넌트, 없으면 같은 태그 + 안정적인 클래스(클래스 없는 `div` 는 모양이 없다, `li`·`tr`·`article` 은 태그만으로). 같은 크기로 합친 바깥 노드에서도 센다(`li > a` 메뉴). 짚은 점이 글자 위면 `caretPositionFromPoint` 로 그 문장(200자)을 요소 칸 앞 `kind: "text"` 칸으로 두고 `defaultScope` 는 요소 칸(1). 입력란·`contenteditable` 안에서는 만들지 않고, 캐럿이 다른 줄로 붙으면(점이 그 문장 위가 아니면) 버린다. `fitResult` 는 `peers.bounds` 를 가장 먼저 덜고, 덜 때 요소·문장·영역·화면 칸은 남긴다
- **서버**: `PinResultSanitizer` 가 `peers`(2 이상, 테두리 20개)와 문장 칸 글(200자)을 받는다. 뷰어 `pin` 의 `scopes[]` 에 `peers`. `pin-submit` 의 `peers` 를 고른 칸에 같은 것이 있을 때만 저장. `placeLabel` 이 `같은 것 N개 모두 · …`, 프롬프트가 `같은 것 N개 모두(…) — 한 곳이 아니라 이 모양 전부를 고치라는 뜻이다`, 문장 칸은 `고칠 글` + 화면 글 `고칠 글:`
- **뷰어**: 범위 막대 끝에 `같은 것 N개` 토글(글 칸 밖에서 A), 켜면 나머지를 점선으로, 보낼 때 `marks[].peers`. 같은 것이 없는 칸으로 옮기면 꺼진다
- **프리뷰 짚기**: 메시지 `pins[].peers`, FE 덮개(Dvely_FE)의 같은 토글·점선·칩 이름
- **실측**
  - 기기 공유(실제 `share web` + 로컬 서버 + 손님 뷰어): 카드 안 「고르기」 → 사다리 `글자 "고르기"` · `<button>` · `항목` · `목록` · `화면 전체` + `같은 것 3개` → 켜면 나머지 카드 점선 → 보내면 주인 터미널 `같은 것 3개 모두 · 항목`, 프롬프트 같은 줄. 문단의 둘째 문장 → `글자 "팀원을 3명까지 초대할 수 있습니다."` → 프롬프트 `고칠 글`
  - 프리뷰 + 실제 Claude Code(사용자 키): 머리글 메뉴 「주문」 짚고 `같은 것 3개 모두` → "메뉴 글자를 모두 굵게" → 계획이 "all 3 of the same kind" 로 읽고 `nav.main-nav > ul > li > a` 전부로 지시 → 바뀐 것은 공통 규칙 `.main-nav a`·`.main-nav a.active` 의 `font-weight` 둘(12초)
- **테스트**: CLI 420(새 — 같은 것 셋: 클래스·컴포넌트·`li > a`, 맨 `div` 없음, 문장 칸·입력란·떨어진 캐럿, `fitResult` 두 개, `resolveWebPin` 전달), 서버(검사기 3, 프롬프트 3, 기기 공유 끝까지 1), FE 3
- **남은 것**: Android·iOS 의 같은 것 → §4.81. ("웹 textarea 를 짚으면 NO_ELEMENT" 는 실측 좌표가 textarea 바로 위였던 것으로, 결함이 아니었다)

## 4.81 짚기 범위 — Android·iOS 의 같은 것 모두 (Issue #694 PR-6 모바일, 2026-11-26)

설계 §15.3·§15.16 "PR-6 모바일". CLI 만 바뀐다(서버·뷰어는 §4.80 그대로 `peers` 를 받는다).

- `scope.js`: `buildLadder`·`buildRegion` 에 `nodes`·`sameShape`. 칸의 노드(와 같은 크기로 합친 바깥 노드)의 형제 중 같은 모양이 둘 이상이면 `peers: {count, bounds[≤20]}`
- Android: 같은 클래스 + 같은 앱 `resource-id`, 없으면 목록 안의 같은 클래스. iOS: 같은 `AXUniqueId`, 또는 둘 다 `Cell`
- **iOS 이름 없는 행**: 실제 iOS 26 SwiftUI `List` 의 행은 이름 없는 `Group` 이라 행 칸이 없다. 요소 칸에 한해 같은 모양의 형제 행을 찾아 행마다 같은 자리의 같은 종류 요소를 센다(`rowPeers`)
- 실측: 전용 시뮬레이터의 3행 SwiftUI `List`(임시 앱, 실측 뒤 지움) → 「고르기」·「팀」 모두 `peers 3/3`. Android 는 픽스처(디스크 여유로 에뮬레이터 못 띄움)
- 테스트: CLI 425(새 5 — Android 목록 카드·같은 `resource-id`·플랫폼 id 제외, iOS `Cell`·이름 없는 행, 규칙 없으면 세지 않음)

## 4.91 에이전트 커밋 메시지 — 계획 요약을 제목으로 (Issue #599, 2026-11-18)

에이전트가 사용자 저장소의 preview 에 남기는 커밋이 늘 `feat: apply Qeploy Agent task <taskId>` 였다. 저장소 이력만 봐서는 무엇을 바꿨는지 알 수 없었다. 이제 계획의 CODE 스텝 사용자 요약(`userSummary` — 승인 카드에 나가는 그 문장)을 제목으로 쓴다.

```text
할 일 추가·완료·삭제가 되는 한 페이지 앱을 만듭니다

- 할 일 추가·완료·삭제가 되는 한 페이지 앱을 만듭니다
- 다크 모드를 더합니다

Qeploy-Task: 3f9a1c2b7d4e
```

- **만드는 곳은 `AgentCommitMessage` 하나다.** 서버 측 git(`ServerPreviewBranch` → JGit)과 컨테이너 git(`PreviewBranchPushService`) 두 경로가 모두 쓴다. 이 둘을 부르는 다섯 곳(배포 스텝 3곳, 결과 승인 게이트, 저장소 연결 승인, 결과 승인 뒤 미룬 push)은 그대로 taskId 만 넘긴다
- **제목**: 첫 CODE 스텝 요약. 줄바꿈·탭은 한 칸으로, 제어 문자와 서식 문자(U+202E 양방향 재배치 등)는 지운다. 72자(코드 포인트)를 넘으면 71자 + `…`
- **본문 목록**: CODE 스텝이 둘 이상이거나 제목을 잘랐을 때만. 항목마다 200자, 10개까지
- **마지막 줄**: `Qeploy-Task: <taskId>` 트레일러. `git log --format='%(trailers:key=Qeploy-Task)'` 로 읽힌다. 결과 승인 범위(§4.37)도 이 줄로 다른 작업·거절된 작업의 커밋을 가린다(옛 제목 형식도 계속 읽는다)
- **요약이 없으면 예전 제목**에 같은 트레일러를 붙인다. plan 이 지워졌거나(완료 뒤), 옛 태스크이거나, 읽지 못했거나, 요약이 빈 경우다. `instruction` 으로는 대신하지 않는다(에이전트용 지시문이다). 메시지를 못 만든다고 push 가 실패하지는 않는다
- **Conventional Commits 접두사는 붙이지 않는다.** 계획에 변경 종류가 없어서, 늘 `feat:` 을 붙이면 버그 수정도 feat 가 된다. 에이전트 커밋은 트레일러와 작성자(`Qeploy Agent <agent@qeploy.com>`, 그대로)로 구별한다
- **컨테이너 경로는 메시지를 셸 문자열에 넣지 않는다.** base64 로 넘겨 컨테이너에서 풀고 `git commit -F -` 로 준다. 요약에 `'`·`$(...)` 가 있어도 명령이 깨지거나 실행되지 않는다. 앱 컨테이너는 모두 `node:20-alpine` 이라 busybox `base64` 가 있다(로컬 `node:20-alpine` 에서 바이트 일치 확인)
- **요약은 사용자 저장소 이력에 남는다.** 저장소 연결 게이트가 만드는 저장소는 PUBLIC 이다. 요청에 이름 같은 개인 정보가 있으면 요약을 거쳐 남을 수 있다
- 범위 밖: 사용자 지정 커밋 템플릿, 거절 REVERT 커밋 문구(`revert: preview 를 … 되돌림`)
- API·DB·FE 계약 변경 없음. LLM 실측은 하지 않았다 — 요약은 계획 단계가 이미 만들던 필드라 새 프롬프트가 없다

## 4.90 프레임워크 없이 Node 로 쓴 서버도 서버 프리뷰로 (Issue #733, 2026-11-30)

12/1 본선 시연 녹화에서 에이전트가 만든 "오늘의 커피"(`node:http` + `mysql2`, `"start": "NODE_ENV=production node server.js"`)의 프리뷰가 STATIC 으로 떴다(`type=STATIC source=DETECTED`). `npx serve -s dist` 가 `POST /api/orders` 에도 index.html 을 돌려줘, 앱이 "Cannot read properties of null (reading 'order')" 창을 띄웠다. 프리뷰 DB 도 만들지 않았다.

- 원인: `PreviewRuntimeDetector` 가 `start` 스크립트 **와** 알려진 프레임워크(next·express·koa·fastify·nest·hapi)가 함께 있어야 NODE_SERVER 로 봤다
- 지금: `start` 가 있고 다음 중 하나면 NODE_SERVER — ① 알려진 프레임워크(dependencies·devDependencies, 지금과 같음) ② 서버에서만 쓰는 DB 드라이버·ORM(mysql2·mysql·pg·postgres·mongodb·mongoose·@prisma/client·sequelize·typeorm·knex·better-sqlite3·sqlite3·drizzle-orm, **dependencies 에 있을 때만**) ③ `start` 가 Node 로 파일을 직접 실행(`node server.js`·`NODE_ENV=production node …`·`node -r dotenv/config src/index.js`·`tsc && node dist/index.js`·`tsx`·`nodemon`·`bun <파일>`, `node node_modules/…` 는 제외)
- 정적 SPA(`vite`·`react-scripts start`·`serve -s dist`·`http-server`·`bun run dev`)와 `start` 없음·깨진 package.json 은 그대로 STATIC. 저장된 설정(STORED)이 있으면 감지하지 않는 것도 그대로
- 판정을 컨테이너 안 `node -e` 문자열에서 Java 순수 함수(`looksLikeNodeServer(String)`, Jackson 파싱)로 옮겼다. 컨테이너에서는 `cat package.json` 만 한다
- 테스트: `PreviewRuntimeDetectorTest` 24(실제 앱 package.json, 시작 명령 9·정적 9, devDependencies 의 드라이버, 깨진 입력, 컨테이너 읽기 2), `PreviewBackendRuntimeIntegrationTest`(`-Ddocker.it=true`)에 진짜 컨테이너의 node:http+mysql2 → NODE_SERVER, vite → STATIC
- 실측(로컬 BE + 실제 저장소 cukity/cafe-menu, 프로젝트 1719): `type=NODE_SERVER source=DETECTED` → 프리뷰 MySQL 자동 생성 → 게이트웨이로 `POST /api/orders` 201·`GET` 에 저장된 주문, 헤드리스 Chrome 으로 담기 → 주문하기 → "주문했어요 · 주문번호 2번"(페이지 오류 0)

## 4.89 코딩 에이전트 기본 스킬 + 끄기 (Issue #725, 2026-11-30)

사용자 키로 도는 코딩 에이전트(Claude Code·Codex CLI)에 공개 스킬 둘을 기본으로 붙인다 — 만든 웹 앱이 더 낫게 보이고 실제로 동작하게. 사용자가 끌 수 있다. 설계·실측 `docs/byok-coding-agent-design.md` "기본 스킬", API `api.md` §9.7.

- 스킬: `frontend-design`(anthropics/skills @ `41bbe19`, Apache-2.0, 고치지 않고 옮김 — `LICENSE.txt` 동봉)·`qeploy-web-quality`(Qeploy 작성). 파일·출처 `src/main/resources/coding-agent/skills/`(`NOTICE.md`). `DefaultSkillCatalog` 가 기동 때 한 번 읽는다
- 설정: `coding_agent_preferences`(V79, `user_id` PK·FK users ON DELETE CASCADE, `default_skills_enabled` 기본 1). 행이 없으면 켜짐. `GET·PUT /api/v1/agent/skills`(공통 envelope, `ai-providers` 와 같은 방식). 탈퇴 시 CASCADE(`UserWithdrawalStore.CASCADED_TABLES`)
- 실행: `CodeAgentService` 가 `AgentSkillService.skillsFor(userId)` 로 스킬(끄면 `CodingAgentSkills.NONE`)을 정해 `CodingAgentWorkspaceBridge` → `CodingAgentExecutionService` → `CodingAgentCommand.skills` 로 넘긴다. 어댑터가 CLI 자리에 파일을 넣고(러너 `StagedTree`, 컨테이너 시작 뒤·첫 exec 전, 디렉터리 0755·파일 0644), 브리지 프롬프트에 "UI 를 만들거나 바꾸기 전에 읽고 따르라, 손님에게 확인하라는 곳은 스스로 정하고 맺음말에 한 줄로 밝혀라" 를 붙인다(Claude Code 는 두 `SKILL.md` 절대 경로와 Read 로 읽으라는 말까지, Codex 는 스스로 목록을 만드니 스킬 이름만). 끄면 파일도, Read 허용도, 경로 안내도 없다 — 플래그·프롬프트가 그대로다. API 루프(ANTHROPIC·OPENAI·GLM)는 설정을 읽지도 않는다
- Claude Code: `/opt/qeploy-skills`(plugin 폴더) + `--allowedTools "Read(//opt/qeploy-skills/**)" --plugin-dir /opt/qeploy-skills`(프롬프트 바로 앞). **실측(2.1.316, 가짜 Messages API)**: `--bare` 에서는 모델에게 Skill 도구도 스킬 목록도 가지 않는다(도구는 Bash·Edit·Read, `--tools` 로도 못 더함). 그래서 경로를 프롬프트로 알리고 그 폴더만 Read 를 허용했다 — 스킬 Read 성공, `node --check` 유지, `/etc/passwd` Read·스킬 Edit 거부. `--plugin-dir` 는 값 하나만 받아 뒤의 프롬프트를 삼키지 않는다. `claude plugin validate` 통과
- Codex: `/etc/codex/skills/<name>/`. **실측(0.153.2)**: `codex debug prompt-input` 과 가짜 Responses API 로 받은 `codex exec` 요청에 두 스킬이 목록(root `r1` = `/etc/codex/skills`)으로 실린다. 플래그 없음
- 테스트: 단위(어댑터 argv·스테이징 각 CLI, 러너 tar 항목·권한·순서·실패 재시도, 프롬프트 안내, 카탈로그, 명령 toString), 엔드포인트(실 MySQL — 기본 켜짐·끄면 남음·다시 켜기·400·401·다른 사용자), `CodingAgentSkillsIntegrationTest`(`-Ddocker.it=true`, 키 없이 진짜 CLI: Claude 가 스킬 파일을 읽고 그 밖은 못 읽음, plugin validate·권한, Codex 요청에 스킬 목록)
- **남은 것**: 진짜 모델 실측(사용자 키) — 모델이 안내대로 스킬을 먼저 읽는지, 결과 화면이 나아지는지는 아직 보지 않았다. 모델이 두 스킬 파일을 읽으면 실행마다 입력이 약 3천 토큰 는다(사용자 키 비용). FE 설정 화면은 Dvely_FE 쪽

## 4.88 타임라인 생명주기 문구를 사용자 말로 (Issue #719, 2026-11-29)

12/1 본선 시연 영상 준비 중 화면 점검에서 본 것. 타임라인은 이벤트 글을 그대로 보이는데 생명주기 셋이 내부 용어였고, 승인 대기 줄에 승인 ID·원시 enum(`[1695] CHANGE`)이 남아 있었다(채팅 안내는 #457 에서 이미 고쳤다). 이벤트 type 은 그대로다.

- CREATED "요청을 받았습니다." · QUEUED "실행 순서를 기다리고 있습니다." · STARTED "작업을 시작했습니다."
- 승인 대기 태스크 요약·타임라인 줄: `- 변경 사항 승인: …`(`ApprovalTypeLabel` + 요약). 승인 ID 는 `pendingApprovalId`·승인 탭이 들고 있다
- 같은 점검의 FE 쪽(프리뷰 주소창의 열람 토큰 숨김, 진행 줄 종류별 아이콘, 우리말 라벨)은 Dvely_FE #221

## 4.87 Claude Code 가 거절될 명령에 차례를 버리던 것 (Issue #717, 2026-11-29)

§4.86 실측에서 본 것: 에이전트가 셸로 파일을 쓰려다(heredoc) 거절되고 `node --check` 도 거절된 뒤, 결과 요약에 "확인용 실행을 이 환경에서 허용받을 수 없었습니다" 라고 썼다(그대로 사용자 채팅에 보인다). 지시문의 "Install dependencies if you need them" 도 실제와 달랐다 — Claude 는 `acceptEdits` 라 `npm install` 이 거절되고, dev·운영 egress 에는 npm 저장소가 없다. 의존성은 끝난 뒤 브리지가 설치한다. 마이그레이션·API 변경 없음.

- 지시문(`CodingAgentWorkspaceBridge.prompt(provider, instruction)`): 의존성은 package.json 에만 적고 설치하지 않기, 요약에 여기서 무엇을 돌릴 수 있었는지 쓰지 않기(앱은 끝난 뒤 프리뷰에서 열린다). Claude Code 에만 도구 안내 한 단락 — 파일은 Edit 로(빈 `old_string` 이면 새 파일), 셸 쓰기·대부분의 명령은 거절, 읽기·목록과 `node --check <file>` 는 된다. Codex 는 셸 제한이 없어 안내를 받지 않는다
- Claude argv 에 `--allowedTools "Bash(node --check *)"`(프로퍼티 기본값·dev·prod yml). 실행하지 않는 문법 검사만 더한다. 이 플래그는 목록을 받으므로 다른 플래그 앞에 둔다(맨 끝이면 지시까지 삼킨다)
- 실측(2.1.316, claude-opus-5-5, 같은 "할 일 앱 만들기", 하네스 `ClaudeToolRefusalMeasurementTest` — `-Ddocker.it=true` + `QEPLOY_MEASURE_TOOLS=true`, 거절 수는 `result` 줄의 `permission_denials`):

| | 거절된 도구 호출 | 차례 | 비용 | 시간 | 출력 토큰 |
|---|---|---|---|---|---|
| 고치기 전(§4.86 첫 실행) | 2(heredoc 쓰기·`node --check`) | 7 | $0.1317 | 40.8초 | 5,058 |
| 고친 뒤 1 | 0 | 6 | $0.0795 | 22.7초 | 2,685 |
| 고친 뒤 2 | 0 | 6 | $0.0725 | 23.1초 | 2,810 |

- 고친 뒤 두 번 모두 `ls` → Edit 셋 → `node --check app.js` 로 끝났고 요약에 실행 가능 여부가 없다. 출력이 절반인 것은 거절될 heredoc 에 파일 전체를 한 번 더 쓰던 몫이 빠져서다. 고치기 전은 한 번뿐이라 비교는 대략이다

## 4.86 세션 이어 가기 실측·결정 + 실행마다 사용량 로그 (Issue #600 PR-3, 2026-11-28)

같은 대화의 후속 요청을 Claude Code 세션 이어 가기로 돌리면 얼마나 줄어드는지 사용자 키로 실측했다. **결정: 지금은 넣지 않는다.** 캐시가 살아 있는 동안(5분)의 후속 요청만 절반으로 줄고, 넘으면 비용이 같다. 조건을 건 구현은 #715(대회 뒤). 마이그레이션·API 변경 없음.

- 실행마다 사용량을 INFO 로그 한 줄로 남긴다(`Claude Code 사용량 | workspace=… input=… cacheWrite=… cacheRead=… output=… costUsd=… turns=…`). Claude 는 `result` 줄의 `usage`·`total_cost_usd`·`num_turns`, Codex 는 `turn.completed` 의 `usage`(비용·차례 없음). 숫자만 — 글·키는 싣지 않는다(`RunUsage`)
- 측정 하네스 `ClaudeSessionResumeMeasurementTest`(`-Ddocker.it=true` + `QEPLOY_MEASURE_RESUME=true`, 실제 모델·사용자 키). 키는 `QEPLOY_IT_ANTHROPIC_API_KEY` 또는 로컬 DB 에 등록된 키를 앱과 같은 복호화로 메모리에서만. 지시는 운영 틀(`CodingAgentWorkspaceBridge.prompt`, 패키지 공개로 바꿈), argv 는 운영 기본값에서 세션 관련만 바꾼다
- 실측(2.1.316, claude-opus-5-5): 빈 프로젝트에 할 일 앱(7차례, $0.1317, 41초) → 같은 작업 공간·세션을 셋으로 복사해 같은 후속 요청

| 후속 요청 | 입력 | 캐시 쓰기 | 캐시 읽기 | 출력 | 차례 | 비용 | 시간 |
|---|---|---|---|---|---|---|---|
| 새로(지금, `--no-session-persistence`) | 12 | 4,116 | 14,470 | 1,878 | 6 | $0.0611 | 17.0초 |
| 이어서, 바로(`--resume`) | 6 | 1,576 | 15,184 | 989 | 3 | $0.0307 | 10.1초 |
| 이어서, 6분 뒤 | 6 | 8,768 | 8,001 | 977 | 3 | $0.0650 | 9.7초 |

- 읽는 법: 새로 돌리면 에이전트가 파일을 다시 찾아 읽는다(`ls`·`cat` 두 차례). 이어 가면 바로 고친다. 6분 뒤에는 대화 부분 캐시가 식어 다시 쓰므로(8,768) 비용이 새로와 같다 — 시간·차례만 적다. 세 결과 모두 요청대로 고쳤다
- 함정: 이어 간 실행의 `total_cost_usd`·`modelUsage` 는 **세션 누계**다(출력 6,047 = 첫 실행 5,058 + 이번 989). 실행 하나의 값은 `usage`, 비용은 차이로 셈했다. 운영은 이어 가지 않으므로 지금 로그의 비용은 실행 하나의 값이다
- 보관할 것: 세션 상태 160KB(세션 JSONL 76KB, 에이전트가 쓴 파일 내용 포함). 키·키 조각은 없었다(`sk-ant-`·`ANTHROPIC_API_KEY`·`customApiKeyResponses` 없음)
- 관찰: `acceptEdits` 라 셸로 파일 쓰기(`cat > … <<EOF`, `python3 -`)와 `node --check` 가 막혀 에이전트가 한두 차례를 버리고, 맺음말에 "확인용 실행을 허용받을 수 없었다" 고 쓴다. 이어 가기와 무관 — §4.87(#717)에서 고쳤다

## 4.85 코딩 에이전트 진행 실시간 표시 — Codex (Issue #600 PR-2, 2026-11-28)

§4.83 을 Codex 로 넓혔다. Codex 로 돌려도 타임라인에 한 일이 실행 중에 쌓인다. 마이그레이션·새 엔드포인트·FE 변경 없음(새 type `CODING_DELETE` 하나 — 타임라인은 `CODING_` 로 묶는다).

- Codex argv 에 `--json`(프로퍼티 기본값·dev·prod yml). `CodexStreamReader`: `command_execution` → 명령(`item.started` 에서, 감싼 `/bin/sh -lc '…'` 를 벗겨), `file_change` → 파일마다 고치기(`add`·`update`)·지우기(`delete` → 새 `Kind.DELETE`), `agent_message` → 말(다음 item 이 오면 중간 말, `turn.completed` 면 맺음말이라 버리고 답으로). 추론 요약·경고·명령 출력·파일 내용은 싣지 않는다. 답은 마지막 말 — 예전 텍스트 출력과 같은 글
- `--json` 에서는 실패 이유가 stdout(`turn.failed`·`error` 줄)으로 가고 stderr 에는 "Reading additional input from stdin..." 만 남는다. 그대로 두면 실패 안내에 그 줄이 나가므로, `StreamReader.failure()` 가 스트림의 실패 이유를 넘기고 어댑터가 실패한 실행의 `errorOutput` 으로 쓴다(Claude 는 그대로)
- 두 읽기의 공통(키 가리기·`SecretRedactor`·160자 자르기·경로)은 `ActivityEmitter` 로 모았다
- 실측: 키가 없어 고정 판(0.153.2)을 이미지 그대로 가짜 Responses API 에 붙여 찍었다(운영 모델 이름 gpt-5.6-luna). 그 모델에서 Codex 는 도구를 JavaScript 한 칸(`exec`)으로 묶어 부르는데, 안의 `exec_command`·`apply_patch` 가 item 으로 하나씩 나온다. 찍은 출력 네 벌(도구·지우기·키 거절·따옴표)을 테스트 자료로 두었다. 게이트 통합 테스트 `CodexStreamIntegrationTest`(`-Ddocker.it=true`, 키 불필요)가 진짜 러너·CLI 로 한 일·답·실패 이유를 확인한다 — CLI 판을 올릴 때 키 없이 돌린다
- 실제 OpenAI 키로 앱 전체(BE·FE)를 돌린 실측은 하지 않았다. 이벤트 → SSE → 타임라인 길은 §4.83 과 같다

## 4.84 CODE 결과 요약의 말 — 계획의 userSummary 로 정한다 (Issue #712, 2026-11-26)

한국어 요청인데 결과 요약이 영어로 나왔다(§4.83 실측 첫 번째). #469 로 코딩 에이전트 프롬프트에 "요청과 같은 말로" 를 넣었지만, 에이전트가 보는 요청은 계획 모델이 다시 쓴 지시라 그 지시가 영어면 영어로 답한다. 같은 실측에서 승인 카드 문장(`userSummary`)은 한국어였다.

- `ReplyLanguage`: `userSummary` 의 글자(한글 → Korean, 가나 → Japanese, 한자만 → Chinese)로 말을 정해 CODE 지시 끝에 "Reply language: … Write your closing summary for them in Korean …" 을 붙인다. 정할 수 없으면(영어·빈 값) 지시를 바꾸지 않는다. 툴 루프·코딩 에이전트 모두
- 코딩 에이전트 프롬프트: "요청이 정한 말, 없으면 요청의 말(모르면 한국어)"
- 마이그레이션·API 변경 없음. 실제 에이전트 재실측은 하지 않았다 — 계획 모델이 영어로 옮기는 일이 비결정적이라(두 번째 실행은 한국어) 한 번 돌려서는 이 경로를 확인할 수 없다. 단위 테스트로 지시에 붙는 것을 확인

## 4.83 코딩 에이전트 진행 실시간 표시 — Claude Code (Issue #600 PR-1, 2026-11-26)

에이전트가 도는 동안 CODE 단계가 "코드를 만들고 있습니다" 한 줄 뒤로 끝날 때까지 조용하던 것을 고쳤다. 프리뷰에서 짚고 "더 크게" 를 보내면 그 사이 무엇을 읽고 고치는지가 타임라인에 보인다. 마이그레이션 없음, 새 엔드포인트 없음(기존 이벤트 목록·SSE 로 나간다), FE 변경 없음(타임라인이 글 있는 이벤트를 모두 그린다).

- Claude Code argv 에 `--output-format stream-json --verbose`(프로퍼티 기본값·dev·prod yml). 러너 `run(…, stdoutLines)` 가 줄 단위로 넘기고 꼬리 256KiB 만 남긴다
- `ClaudeStreamReader`(어댑터 쪽): 도구 호출 → `CodingAgentActivity`(READ·EDIT·COMMAND·SEARCH·MESSAGE), 마지막 `result` 글이 답. 맺음말은 진행 줄로 다시 넘기지 않는다. 대상은 키를 가리고 160자
- `CodingAgentActivityLog` → `TaskStore.appendActivityEvent`: `CODING_*` 이벤트, 지금 단계의 단계 정보, 실행당 60줄(넘으면 `CODING_MORE`), 끝난 뒤 `PREVIEW_STARTING`. `SecretRedactor` 에 Anthropic·OpenAI 키 모양 추가
- 실측(로컬 BE·FE + 사용자 키, 두 번): "명령 실행 · ls -la /workspace/app" → "파일 고치기 · index.html" → "파일 고치기 · styles.css" 가 2~5초 간격으로 실행 중에 쌓이고, 끝나면 "바뀐 코드로 프리뷰를 띄우고 있습니다". 첫 실행에서 맺음말이 잘린 채 요약 위에 한 번 더 나오는 것을 보고 맺음말은 버리게 고쳤다
- 남은 것: Codex `exec --json`(PR-2, §4.85), 세션 이어 가기 실측(PR-3), FE 묶어 보기(Dvely_FE #189 → FE #220 병합)
- 관찰: 첫 실행에서 계획 모델이 한국어 요청의 지시를 영어로 써서 요약이 영어로 나왔다(두 번째는 한국어). 이번 변경과 무관 — §4.84(#712)에서 고쳤다

## 4.82 프리뷰 짚기 — 소스 후보 (Issue #575 BE PR-2, 2026-11-26)

설계 §16.7 "소스 후보". 기기 공유 짚기의 정답 파일까지 −61%(11/24 실측)의 바탕이던 소스 후보를 프리뷰 짚기에도 준다. 마이그레이션 없음.

- `PreviewPinSourceFinder`: CODE 단계가 컨테이너를 잡은 뒤 `/workspace/app` 에서 곳마다 id · 고른 칸(문장 칸이면 그 문장) · 컴포넌트 · 긴 클래스 둘 · 글을 찾아 `sourceHints`(곳마다 3개)를 만들고, `PreviewPinService.promptForTask(taskId, hints)` 가 "프리뷰에서 짚은 곳" 블록에 `- 소스 후보:` 로 넣는다. 까닭 `CLASS` 는 프롬프트에 "클래스 이름"
- 찾는 말은 exec 환경변수로만(셸 주입·로그 노출 없음), 5초, `node_modules`·`dist` 등 제외, 스타일 파일 포함. BusyBox grep 이라 `find -print0 | xargs -0 grep -HnF`
- 테스트: 단위 4(명령에 값 없음·환경변수 순서, 순위·작업 공간 밖 경로 버림·같은 줄 합침, 문장 칸, 실패하면 후보 없이), Docker 통합 1(실제 node:20-alpine 에서 `index.html:4`·`styles.css:2`, `node_modules` 제외, `$(…)`·백틱·따옴표가 실행되지 않음 — `-Ddocker.it=true`), CODE 지시 테스트

## Phase 1. 안전한 핵심 흐름 (완료)

1. Deployment/Agent 소유권 검증
2. Agent `main --force` 제거
3. Chat → Agent → Assistant message 연결
4. 영속 Job/AgentRun/PreviewSession
5. Change와 Approval

## Phase 2. PRD 기본 사용자 여정 (부분 완료)

1. ZIP/GitHub import — 미착수, §3.1 참고
2. preview 브랜치 요청 단위 commit/diff — 완료
3. 실제 Overview 이력 통합 — 완료
4. Project Settings 기본 정책 — Chat/Infrastructure/Environment/Repository/Infrastructure Configuration/Cost & Budget 완료, 나머지는 §3.8
5. Chat 7일 휴지통/제목/영구 삭제 — 완료

## Phase 3. 운영과 배포 확장 (완료, ROADMAP U6·U7 + Cost·CloudOps·결과 승인·오케스트레이션 하드닝)

1. CloudConnection 실제 health — 완료
2. Preview 운영 API/격리 — 완료(§2.16)
3. 배포 실패 원인 분석 + 재시도 — 완료(§2.18)
4. 인프라 설정 저장 + standalone Approval — 완료(§2.19)
5. 비용 추정 + 예산 — 완료(§2.21)
6. Cloud Ops Agent(상태/로그/장애분석/재시작) — 완료(§2.22)
7. 결과 승인 2단계(preview→main 반영 게이트) — 완료(§2.23)
8. Agent 오케스트레이션 동시성/복구 하드닝(락 계층·좀비 복구·스윕) — 완료(§2.24)
9. AWS 실제 프로비저닝 — 대부분 완료(§3.11: EC2 백엔드·웹 전용 서버, RDS/EC2 DB, S3+CloudFront). GCP adapter·IaC plan/apply·리소스 스케일링/정리 실행은 미구현(§3.11, §3.12)
10. Domain/HTTPS adapter 확장 — §3.13
11. Audit Log(EPIC 17 나머지) — 완료(§2.25)

---

# 6. 현재 결론

> **2026-10-20 대조**: 이 절은 2026-08-15 시점의 결론이다. 그 뒤 §3(2026-09-30 전면 대조, Issue #411)이 바로잡은 두 가지를 아래 본문은 아직 반영하지 못하고 있다 — 두 항목에 한해 §3이 우선한다.
>
> 1. Environment/Secrets 값은 **프리뷰(`PREVIEW`)·EC2 백엔드 배포(`PRODUCTION`) 모두 실제로 주입된다**(§3.0·§3.6). 정적 배포(Pages·S3)에는 주입하지 않는다
> 2. **AWS 실제 프로비저닝은 대부분 완료됐다**(§3.11 — 프로비저닝 워커 9개, `api.md` §19). 남은 것은 GCP adapter·IaC plan/apply·스케일링/정리 실행(§3.11·§3.12)이고, 저장된 인프라 설정(desired state)·비용 추정은 여전히 프로비저닝과 이어져 있지 않다
>
> 아래 코드 블록의 "AWS/GCP Deployment (미착수)"와 마지막 문단의 "남은 핵심 간극 (1)·(2)"가 이 두 항목이다.

현재 백엔드는 GitHub 인증, 프로젝트/저장소(연결+해제), Chat 데이터, Docker Code/Chat/CloudOps Agent, GitHub Pages 배포, 도메인, Cloud credential 저장/실검증, Environment/Secrets, Preview 운영·격리, 배포 실패 복구, 인프라 설정 저장+standalone 승인, 비용 추정/예산, 결과 승인 2단계 게이트까지 폭넓은 기반을 갖췄다. Chat 메시지 저장은 Decision Agent 실행으로 바로 이어지고(CHAT 응답과 자연어 인프라 운영 질의 모두 포함), Approval/Change/PreviewSession/AgentRun이 모두 DB에 영속화되어 있으며, CloudConnection은 실제 STS/IAM 검증을 수행하고 프로젝트에서 선택할 수 있다. 승인은 이제 Agent task 기반뿐 아니라 API에서 직접 생성되는 standalone 승인(INFRA_OPERATION)도 지원하며, Cloud Ops Agent의 RESTART도 같은 승인 타입을 재사용한다. 승인은 이제 실행 전 계획 승인(1단계)과 실행 후 결과 승인(2단계, RESULT)으로 나뉘어, "결과를 확인한 뒤 git에 반영할지"와 "그것을 실제로 공개(배포)할지"가 분리된 질문이 되었다. Project를 쓰는 모든 경로(직접 API, webhook head-sync, Agent, 배포 워커)는 낙관적 잠금으로 lost-update로부터 보호된다. Agent 승인 결정 자체도 task 단위 락 계층으로 직렬화되어 동시 승인 write-skew 고착과 RUNNING 좀비 상태가 구조적으로 발생하지 않는다(§2.24).

ROADMAP U1~U7·Issue #45·Cost & Budget·Cloud Ops Agent·Issue #56·Issue #55·Issue #57·Issue #74(Audit Log)가 모두 완료되어, PRD의 제품 핵심 연결은 다음과 같이 정리된다.

```text
Chat
→ 영속 Agent Job (완료)
→ preview 브랜치 Change (완료)
→ Docker Preview (완료, 운영 API/격리 포함)
→ 결과 확인(preview + diff) → 결과 승인(RESULT, git 반영 게이트) (완료)
→ preview → main 병합 (완료, 결과 승인 시점)
→ Approval (완료, Agent 기반 + standalone 모두, 계획 승인 1단계 + 결과 승인 2단계)
→ GitHub Pages 배포(별도 배포 승인/요청 단계) (완료, 실패 복구 포함) 또는 AWS/GCP Deployment (미착수, desired state 저장까지만 완료)
→ Domain/HTTPS (GitHub Pages 기준 완료)
→ Overview/운영 Agent (Overview 완료, Cloud Ops Agent로 자연어 운영 질의는 완료 — 실제 프로비저닝 대상 서버는 없음)
```

남은 핵심 간극은 (1) Environment/Secrets 값의 Preview/Deployment 런타임 실주입, (2) 저장된 인프라 설정/비용/운영 요청을 실제 AWS/GCP 리소스로 만드는 프로비저닝(EPIC 15 Cloud-Ops 실행 계층 — 지금은 desired state 계산과 정직한 거부까지만 구현됨)이다. Preview 게이트웨이 인가 강화(G2 소유권 쿠키·G4 accessToken 회전)는 완료했다(Issue #77, §2.30 — FE 연동 `Dvely_FE` PR #30도 머지·배포 완료). Audit Log(EPIC 17 나머지)는 완료했다(§2.25). 다음 작업은 `ROADMAP.md`의 백로그 순서(`BI-163~165` Project Settings 나머지)를 따른다.
