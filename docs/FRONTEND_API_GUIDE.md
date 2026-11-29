# Qeploy Frontend API Guide

이 문서는 프론트엔드 개발자가 Swagger UI와 함께 참고하는 통합 작업 문서입니다. 컨트롤러·DTO·설계서(`.agent-team/04-architecture/`)의 실제 계약만을 근거로 작성했으며, 추측/날조된 필드나 동작은 없습니다. 필드 하나하나의 상세 스키마(타입, `nullable`, `example`)는 Swagger UI(`/swagger-ui/index.html`)가 항상 최신 소스이므로, 이 문서는 **"무엇을 언제 왜 호출하는가"**에 집중하고 세부 스키마는 Swagger로 위임합니다.

- **컨트롤러 수**: 25개 · **엔드포인트 매핑 수**: 124개 (2026-11-12 실측, DeviceShare +3. 셈법은 `.notion/api.md` §1)
- 아래 §4 카탈로그는 아직 전수가 아니다. `AuditLog` · `DatabaseProvisioning` · `DomainTls` · `PreviewRuntimeConfig` · `ServerProvisioning` 컨트롤러는 절이 없으므로, 그 영역은 Swagger UI 를 정본으로 본다.
- **작성 기준 커밋**: main `eb0ec2d` (U0~U7 · I45 · Cost(#58) · CloudOps(#59) · 결과 승인 2단계(#56) · pendingApprovalId/retryable 재정의(#57) · retry TOCTOU 제거(#64) · 결과 게이트 이력 판정 보강(#62) 머지 완료)

---

## 1. 개요 · Base URL · 환경

| 환경 | Base URL | 비고 |
|---|---|---|
| 로컬 백엔드 | `http://localhost:8080` | `application.yaml` 기본 포트. FE 정본(`Dvely_FE`)의 `VITE_API_BASE` 기본값과 동일 |
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` (**로컬 백엔드에서만** — dev·운영 서버는 #505 로 끔) | 도메인별 그룹 드롭다운(auth/project/chat/agent/deployment/domainbinding/cloudconnection/preview/environment/webhook/user)으로 필터링 가능 |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` (그룹별: `/v3/api-docs/{group}`) | 코드 생성기(openapi-generator 등)에 바로 사용 가능 |

모든 API 경로는 `/api/v1`으로 시작합니다(GitHub webhook·preview 프록시·auth 콜백류 제외 없음 — 전부 `/api/v1/**` 하위).

---

## 2. 인증 플로우

Qeploy는 **GitHub OAuth로 로그인**하고 **서비스 자체 JWT**를 발급받아 사용합니다. GitHub App 설치는 별도 단계이며, 리포지토리 접근·PR 생성 등 GitHub API 호출이 필요한 기능(프로젝트 생성, 배포 등)에 필수입니다.

### 2.1 인증 필요 여부

`SecurityConfig`가 명시적으로 허용하는 예외를 빼면 **모든 API는 `Authorization: Bearer {accessToken}` 헤더가 필요**합니다. 예외(permitAll) 목록:

| 경로 | 이유 |
|---|---|
| `GET /api/v1/auth/github/url` | 로그인 시작점(토큰이 없는 상태에서 호출) |
| `GET /api/v1/auth/github/callback` | GitHub 리다이렉트가 직접 호출 |
| `GET /api/v1/auth/github/app/callback` | GitHub이 직접 호출(브라우저 리다이렉트) |
| `POST /api/v1/auth/refresh` | 만료된 accessToken 대신 refreshToken으로 인증 |
| `POST /api/v1/webhook/github` | GitHub이 직접 호출(HMAC 서명으로 검증) |
| `GET /api/v1/previews/{sessionId}/{accessToken}/**` | URL에 내장된 1회성 토큰으로 인증(JWT 아님, iframe 접근용) |
| `/swagger-ui/**`, `/v3/api-docs/**` | 문서 — local 프로파일에서만 열림(dev·prod 는 springdoc 꺼짐 + 인증 요구, #505) |
| `/error` | 에러 핸들링 |

> 주의: `GET /api/v1/auth/github/app/install-url`, `GET /api/v1/auth/github/app/reauthorize-url`, `DELETE /api/v1/auth/logout`은 **인증이 필요**합니다(컨트롤러가 `@RequestHeader("Authorization")`으로 직접 헤더를 읽지만, Security 필터 자체가 이 경로들을 permitAll에 포함하지 않으므로 유효한 Bearer 토큰이 있어야 통과합니다).

### 2.2 로그인 플로우 (신규/재로그인)

```
1. FE: GET /api/v1/auth/github/url
   → { url: "https://github.com/login/oauth/authorize?..." }
2. FE: window.location = url  (사용자가 GitHub에서 로그인/승인)
3. GitHub: 브라우저를 GET /api/v1/auth/github/callback?code=...&state=... 로 리다이렉트
   → 백엔드가 code를 GitHub과 교환, User upsert, 서비스 JWT 발급
   → { accessToken, refreshToken, githubAppInstalled }
4. FE: accessToken/refreshToken을 저장(localStorage 등)
5. IF githubAppInstalled == false:
     GET /api/v1/auth/github/app/install-url (Authorization 필요)
     → { url: "https://github.com/apps/{slug}/installations/new?state={1회용 값}" }
     FE: window.location = url   (URL은 15분 안에 한 번만 쓸 수 있다 — 버튼을 누를 때마다 새로 받는다)
     → 설치 완료 시 GitHub이 GET /api/v1/auth/github/app/callback 을 호출(FE가 직접 호출하지 않음)
     → 백엔드가 code로 확인한 GitHub 계정이 로그인 계정과 같고 그 설치에 접근할 수 있으면
        installation_id를 저장한 뒤 302로
        {frontend.redirect-url}/auth/app-callback?githubAppLinked=true 로 리다이렉트
6. FE: GET /api/v1/users/me 로 최종 프로필/GitHub App 연동 상태 확인
```

### 2.3 요청 시 인증 헤더

```
Authorization: Bearer {accessToken}
```

### 2.4 Access Token 만료 → Refresh (Token Rotation)

- Access Token 기본 만료: 1시간(`jwt.expiration-ms`, 기본 3600000ms)
- Refresh Token 기본 만료: 30일(`jwt.refresh-expiration-ms`, 기본 2592000000ms)
- API 호출이 401(`INVALID_TOKEN`)을 반환하면:
  ```
  POST /api/v1/auth/refresh
  { "refreshToken": "..." }
  → { accessToken, refreshToken, githubAppInstalled }   // 새 토큰 쌍(회전) — 이전 refreshToken은 즉시 폐기(재사용 시 REVOKED_REFRESH_TOKEN)
  ```
- 실패 시 에러 코드: `INVALID_TOKEN`(존재하지 않는 토큰), `EXPIRED_REFRESH_TOKEN`(만료), `REVOKED_REFRESH_TOKEN`(이미 회전되어 폐기된 토큰 재사용 — refresh 위변조/토큰 탈취 의심 신호이므로 이 경우 재로그인 유도 권장).

### 2.5 로그아웃

```
DELETE /api/v1/auth/logout   (Authorization 필요)
```
현재 accessToken을 블랙리스트에 등록(즉시 무효화)하고, 해당 유저의 **모든** refreshToken을 폐기합니다(다중 기기 전체 로그아웃). 호출 후 FE는 로컬에 저장된 토큰을 반드시 삭제해야 합니다.

### 2.6 GitHub App 재인증 (User Token 만료)

`GET /api/v1/users/me` 응답의 **`githubAppReauthorizationRequired`가 `true`일 때만** 재인증 UI를 띄우세요(GitHub App 설치 자체와는 별개 — 설치는 유지된 채 유저 토큰만 만료될 수 있음).

**`githubAppTokenExpired`로 판단하면 안 됩니다.** 이 값은 액세스 토큰의 신선도만 나타내는 진단용 필드입니다. 액세스 토큰 수명이 8시간이라 자주 `true`가 되지만, 리프레시 토큰이 살아 있으면 GitHub을 실제로 호출하는 서버 경로들이 그 자리에서 자동 재발급하므로 유저가 할 일이 없습니다. 이걸로 모달을 띄우면 멀쩡히 권한이 있는 유저에게 8시간마다 재인증을 요구하게 됩니다.

`githubAppReauthorizationRequired`는 자동 재발급이 불가능한 경우에만 `true`입니다 — 리프레시 토큰이 없거나(미연동, 또는 `bad_refresh_token`으로 서버가 비운 뒤) 180일 수명이 지난 경우. `githubAppRefreshTokenExpiresAt`을 FE가 직접 비교할 필요도 없습니다.

```
GET /api/v1/auth/github/app/reauthorize-url   (Authorization 필요)
→ { url: "https://github.com/login/oauth/authorize?..." }
FE: window.location = url
→ GitHub이 GET /api/v1/auth/github/app/callback 호출(설치는 그대로 유지, User Token만 재발급)
```

새 저장소 생성 등 GitHub App User Token이 필요한 호출에서 `bad_refresh_token` 오류 메시지를 받으면 이 플로우로 유도하세요.

### 2.7 회원 탈퇴 (#613, FE #203)

```
GET    /api/v1/users/me/withdrawal   (탈퇴 화면을 열 때)
→ { withdrawable, liveResources: [ { type, id, projectId, label, status } ] }

DELETE /api/v1/users/me              (확인 뒤)
→ 200: 탈퇴 완료. 로컬 저장소를 비우고(clearAppStorage) 랜딩으로
→ 409 WITHDRAWAL_BLOCKED: AWS 에 자원이 남아 있음. 아무것도 지워지지 않았고 로그인도 그대로
```

**사용자 AWS 계정에 자원이 남아 있으면 탈퇴하지 못합니다.** 탈퇴하면 그 자원을 Qeploy 에서 볼 수도 끌 수도 없는데 과금은 계속되기 때문입니다. 그래서 화면을 열 때 `GET /users/me/withdrawal` 로 목록을 받아, `withdrawable` 이 `false` 면 먼저 정리하게 안내하세요. 이미 삭제한 프로젝트의 자원도 목록에 나옵니다. `projectId` 가 `GET /projects` 목록에 없으면 삭제한 프로젝트입니다.

| `type` | 화면에 쓸 이름 | `label` | 정리 방법 |
|---|---|---|---|
| `SERVER` | EC2 서버 | 인스턴스 id | `POST /api/v1/servers/{id}/terminate`. 삭제한 프로젝트의 서버도 이 id 로 끌 수 있으니 탈퇴 화면에 버튼을 둘 수 있습니다 |
| `DATABASE` | 데이터베이스 | `RDS MYSQL` 처럼 방식과 엔진 | `DELETE /api/v1/databases/{id}`. 삭제한 프로젝트의 DB 도 됩니다 |
| `CDN` | HTTPS 도메인(CloudFront) | 도메인 이름 | `DELETE /api/v1/domains/{id}`(202, 에이전트 작업 — 도메인 승인 정책이 켜져 있으면 승인 뒤 해제, §4.7). 해제하면 다음 조회에서 `CDN_DELETION` 으로 바뀝니다. **삭제한 프로젝트의 도메인은 404 라 풀 수 없습니다** — 운영팀 문의로 안내하세요 |
| `CDN_DELETION` | 정리 중인 CloudFront | 호스트 이름 | 기다립니다. 서버가 1분마다 이어서 지우며 CloudFront 비활성화에 수 분~수십 분 걸립니다. `projectId` 는 항상 `null` 입니다 |
| `DEPLOYMENT` | 진행 중인 배포 | 배포 제목 | 기다립니다. 끝나면 목록에서 빠집니다 |

정리 버튼을 누른 뒤에는 `GET /users/me/withdrawal` 을 다시 불러 목록을 갱신하세요. 이 조회는 DB 만 읽으므로 몇 번을 불러도 됩니다.

**조회가 비었어도 `DELETE` 가 409 일 수 있습니다** — 확인 창을 띄운 사이 배포가 시작된 경우 등. 서버가 삭제 직전에 한 번 더 확인하기 때문입니다. 이때 본문의 `data` 에 같은 모양의 목록이 실려 있습니다(오류 응답에 `data` 가 실리는 몇 안 되는 경우, §3.3). axios 의 `error.response.data.data.liveResources` 로 읽을 수 있고, `ApiError` 로 바꾸는 경로에서는 `data` 가 버려지니 그때는 `GET /users/me/withdrawal` 을 다시 부르면 됩니다.

```json
{
  "status": 409,
  "code": "WITHDRAWAL_BLOCKED",
  "message": "AWS 계정에 아직 정리하지 않은 자원이 1개 있어 탈퇴할 수 없습니다.",
  "data": {
    "withdrawable": false,
    "liveResources": [
      { "type": "SERVER", "id": 3, "projectId": 11, "label": "i-0abc", "status": "RUNNING" }
    ]
  }
}
```

**성공(200)한 뒤 `DELETE /auth/logout` 을 부르지 마세요.** 탈퇴에 쓴 access 토큰은 이미 폐기됐고 refresh 토큰은 모두 지워져 401 이 납니다. 로컬 저장소만 비우면 됩니다.

확인 창에 알릴 내용:

- **지워지는 것**: 계정, 프로젝트(삭제한 것 포함)와 그 기록, 대화, 에이전트 작업 기록, 클라우드 연결, AI 키, 액세스 토큰(PAT). 진행 중인 에이전트 작업은 취소되고 프리뷰는 닫힙니다
- **지워지지 않는 것**: 사용자의 GitHub 저장소, AWS 계정의 자원
- **GitHub App 은 직접 해제해야 합니다**: GitHub → Settings → Applications → Installed GitHub Apps(`https://github.com/settings/installations`)에서 Qeploy 의 App(운영 등록 이름 `dvely-github-app`, dev 는 `dvely-test-app`)을 Configure → Uninstall. 조직에 설치했다면 그 조직의 Settings → GitHub Apps 에서 합니다. Qeploy 가 대신 해제하지 않습니다
- 같은 GitHub 계정으로 다시 로그인하면 이전 데이터 없이 새 계정으로 시작합니다

그 밖에:

- 개인 액세스 토큰(PAT)으로는 탈퇴할 수 없습니다(403). 브라우저 로그인으로만 됩니다
- 다른 기기의 로그인은 access 토큰 만료(최대 1시간)까지 남지만 할 수 있는 일이 없고, 토큰 갱신은 401 입니다

### 2.8 프로젝트 삭제 (#595, FE #186)

```
GET    /api/v1/projects/{id}/deletion   (삭제 확인 창을 열 때)
→ { deletable, liveResources: [ { type, id, projectId, label, status } ] }

DELETE /api/v1/projects/{id}?deleteMode=…   (확인 뒤)
→ 204: 삭제 완료
→ 409 PROJECT_DELETION_BLOCKED: AWS 에 이 프로젝트의 자원이 남아 있음. 아무것도 지워지지 않았다(GitHub 저장소도 그대로)
```

**이 프로젝트로 만든 서버·DB 가 사용자 AWS 계정에 살아 있으면 프로젝트를 지우지 못합니다.** 프로젝트가 목록에서 사라지면 그 서버·DB 를 Qeploy 에서 볼 수도 끌 수도 없는데 과금은 계속되기 때문입니다. 함께 종료해 주지는 않습니다 — 되돌릴 수 없는 삭제를 한 번에 묶지 않으려는 것입니다. 확인 창을 열 때 `GET /deletion` 으로 목록을 받아, `deletable` 이 `false` 면 먼저 정리하게 안내하세요. 모양은 탈퇴(§2.7)와 같고, 나오는 `type` 은 셋뿐입니다.

| `type` | 화면에 쓸 이름 | `label` | 정리 방법 |
|---|---|---|---|
| `SERVER` | EC2 서버 | 인스턴스 id | 인프라 탭의 서버 종료(`POST /api/v1/servers/{id}/terminate`) |
| `DATABASE` | 데이터베이스 | `RDS MYSQL` 처럼 방식과 엔진 | 인프라 탭의 DB 삭제(`DELETE /api/v1/databases/{id}`) |
| `DEPLOYMENT` | 진행 중인 배포 | 배포 제목 | 기다립니다. 끝나면 목록에서 빠집니다 |

프론트 S3 도메인의 CloudFront 는 삭제가 함께 정리하므로 목록에 나오지 않습니다. 정리한 뒤에는 `GET /deletion` 을 다시 불러 목록을 갱신하세요(DB 만 읽습니다).

**조회가 비었어도 `DELETE` 가 409 일 수 있습니다** — 확인 창을 띄운 사이 배포가 시작된 경우 등. 이때 본문의 `data` 가 `GET /deletion` 과 같은 모양입니다. `deleteMode=PROJECT_AND_REPOSITORY` 여도 409 면 GitHub 저장소는 지워지지 않았습니다(서버가 저장소를 지우기 전에 확인합니다).

```json
{
  "status": 409,
  "code": "PROJECT_DELETION_BLOCKED",
  "message": "AWS 계정에 이 프로젝트로 만든 자원이 1개 남아 있어 삭제하지 않았습니다. 인프라 탭에서 서버·DB 를 종료하고 진행 중인 배포가 끝난 뒤 다시 삭제하세요.",
  "data": {
    "deletable": false,
    "liveResources": [
      { "type": "SERVER", "id": 3, "projectId": 11, "label": "i-0abc", "status": "RUNNING" }
    ]
  }
}
```

---

## 3. 공통 규약

### 3.1 응답 Envelope

SSE, GitHub webhook/App 콜백, preview 프록시(`@RawApiResponse` 마킹된 소수의 엔드포인트)를 제외한 **모든 응답**은 다음 형태로 감싸집니다:

```json
{ "status": 200, "code": "SUCCESS", "message": "요청이 성공적으로 처리되었습니다", "data": { } }
```

- `data`가 없는 응답(204 등)은 `data` 필드 자체가 생략됩니다(`null`이 아니라 키 부재 — `@JsonInclude(NON_NULL)`).
- 이 문서의 각 엔드포인트 표에 적힌 "응답"은 모두 이 envelope의 `data` 내용입니다.
- **`@RawApiResponse`가 붙은 엔드포인트**(감싸지지 않고 바디를 그대로 반환): `GET /api/v1/auth/github/app/callback`(302 redirect, 바디 없음), `POST /api/v1/webhook/github`(202, 바디 없음), `GET /api/v1/agent/tasks/{taskId}/events/stream`(SSE), `GET /api/v1/previews/{sessionId}/{accessToken}/**`(프리뷰 앱의 원본 바이트 그대로 프록시).

### 3.2 FE 정본(`Dvely_FE`)의 unwrap 규약

`src/api/http.ts`의 `request<T>()`는 아래 규칙으로 동작합니다 — 신규 FE 프로젝트도 동일 패턴을 권장합니다.

```ts
// 1. fetch 후 JSON 파싱(204 등 바디 없음은 null)
// 2. response.ok가 아니면 파싱된 바디의 message 필드로 Error를 throw
// 3. ok이면 바디가 객체이고 'data' 키를 가지면 그 값을 반환(envelope unwrap), 아니면 바디 그대로 반환
function unwrapResponse(body: unknown): unknown {
  if (body && typeof body === 'object' && 'data' in body) {
    return (body as { data: unknown }).data
  }
  return body
}
```

즉 FE 코드는 `envelope.data`가 아니라 **unwrap된 값**을 바로 받습니다. 이 문서의 응답 예시 JSON은 편의상 envelope 전체를 보여주지만, 실제 FE 호출 코드에서는 `data` 안쪽만 다루면 됩니다.

### 3.3 에러 코드 카탈로그

에러도 같은 envelope(단, `data` 없음 — `WITHDRAWAL_BLOCKED` · `PROJECT_DELETION_BLOCKED` · `PREVIEW_IN_USE` 만 예외로 `data` 가 있다)로 내려옵니다. `code`가 안정적인 판별자이고, `message`는 상황별 상세 문구(같은 `code`라도 메시지는 케이스마다 다를 수 있음)입니다.

| HTTP | code | 의미 | 대표 발생 상황 |
|---|---|---|---|
| 400 | `BAD_REQUEST` | 검증 실패/잘못된 파라미터/파싱 실패 | `@Valid` 실패, 잘못된 JSON, path/query 타입 불일치, `IllegalArgumentException` |
| 401 | `UNAUTHORIZED` | 인증 필요(토큰 없음/형식 오류) | `Authorization` 헤더 누락, `UnauthorizedException` |
| 401 | `INVALID_TOKEN` | accessToken 검증 실패 | 만료/위조된 JWT, refresh 시 존재하지 않는 refreshToken |
| 401 | `EXPIRED_REFRESH_TOKEN` | refreshToken 만료 | `POST /auth/refresh` |
| 401 | `REVOKED_REFRESH_TOKEN` | 이미 회전(rotation)되어 폐기된 refreshToken 재사용 | `POST /auth/refresh` — 재로그인 유도 |
| 403 | `FORBIDDEN` | 인증은 됐지만 권한 없음 | `ForbiddenException` |
| 403 | `GITHUB_APP_NOT_INSTALLED` | GitHub App 미설치 상태에서 App 필요 작업 시도 | (정의는 있으나 현재 코드에서 직접 throw하는 지점은 제한적 — `githubAppInstalled` 필드로 사전 분기 권장) |
| 403 | `GITHUB_APP_REAUTHORIZATION_REQUIRED` | App 은 설치돼 있으나 사용자 GitHub 토큰을 쓸 수 없음(토큰 없음 · GitHub 가 리프레시 거부). 저장소 생성 · 도메인 연결(Pages) · 토큰 갱신 경로 | **설치가 아니라 재인증** 진입점(`reauthorize-url`)으로 보낸다. 직후 `/users/me` 의 `githubAppReauthorizationRequired` 가 true (#516, FE #151) |
| 404 | `NOT_FOUND` | 리소스 없음/소유권 불일치(존재 자체를 숨김) | 잘못된 ID, 다른 유저 소유 리소스 |
| 405 | `METHOD_NOT_ALLOWED` | 지원하지 않는 HTTP 메서드 | 라우트는 있으나 메서드 불일치 |
| 409 | `CONFLICT` | 상태 충돌(낙관적 락 경합, 이미 처리된 승인, 잘못된 상태 전이 등) | 동시 수정 경합(I45), 이미 결정된 Approval 재결정, FAILED가 아닌 배포 재시도, PENDING 승인이 남아있거나 attempt가 maxAttempts에 도달한 `/retry` 호출, `WAITING_RESULT_APPROVAL`이 아닌 태스크의 결과 승인 재개 시도, **RESULT 승인 approve 중 preview↔main GitHub merge 충돌/실패**(승인은 PENDING으로 롤백 유지 — 재시도 또는 거절 필요), **REPOSITORY_BINDING 승인 approve 중 저장소 생성/push 실패**(마찬가지로 PENDING 유지. 프리뷰 컨테이너가 이미 만료됐다면 재시도해도 실패하므로 거절로 정리), **`preview`와 병합 대상 브랜치에 공통 조상이 없거나 병합 대상 브랜치가 없음**(저장소 연결이 잘못된 상태 — 메시지에 저장소·브랜치 이름이 담기며, 재시도해도 같은 오류라 저장소 설정을 고쳐야 함) 등 |
| 409 | `WITHDRAWAL_BLOCKED` | 사용자 AWS 에 자원이 남아 탈퇴하지 않음. **`data` 에 남은 자원 목록이 있다**(`{ withdrawable: false, liveResources: [...] }`) | `DELETE /users/me` — 아무것도 지워지지 않았다. 목록으로 정리 방법을 안내한다(§2.7, #613) |
| 409 | `PROJECT_DELETION_BLOCKED` | 이 프로젝트로 만든 서버·DB 가 사용자 AWS 에 살아 있거나 배포가 진행 중이라 지우지 않음. **`data` 에 남은 자원 목록이 있다**(`{ deletable: false, liveResources: [...] }`) | `DELETE /projects/{id}` — 아무것도 지워지지 않았다(GitHub 저장소도 그대로). 목록으로 정리 방법을 안내한다(§2.8, #595) |
| 409 | `DEVICE_SHARE_FEEDBACK_INVALID_TRANSITION` | 짚기 피드백을 지금 상태에서 그렇게 바꿀 수 없음(예: 받기 전인데 고침) 또는 그 사이 다른 곳에서 바뀜 | `PATCH`·`POST …/fixed` on `/device-share-feedback/{id}` — 목록을 다시 읽는다(#681) |
| 500 | `INTERNAL_SERVER_ERROR` | 예기치 못한 서버 오류 | 미처리 예외 |

**409(`CONFLICT`) 복구 패턴(공용)**: `Project`·`ProjectCloudConnectionSetting` 등 낙관적 락(`@Version`)이 걸린 리소스를 동시에 수정하면 409가 반환됩니다. FE는 최신 상태를 재조회(`GET`)한 뒤 사용자에게 재시도를 안내하세요(자동 재적용 없음 — 사용자가 마지막으로 본 화면 기준의 의도가 이미 낡았을 수 있으므로).

### 3.4 페이지네이션 부재

**이 API에는 페이지네이션이 없습니다.** 목록 엔드포인트(`GET /projects`, `GET /conversations`, `GET /deployments` 등)는 항상 전체 목록을 배열로 반환합니다. 다만 변경 이력류(`environment-variables/history`, `infrastructure/configuration/history`)는 `limit` 쿼리 파라미터(기본 50, 최대 200 — 초과/0/음수는 자동 보정)로 개수를 제한할 수 있습니다. offset/cursor 기반 페이지네이션은 없습니다.

### 3.5 202 + 승인(Approval) 시맨틱 — 계획 승인(1단계) → 실행 → 결과 승인(2단계)

Agent가 수행하는 부수효과 작업(코드 생성/수정, 배포, 도메인 연결/해제, 인프라 설정 변경, 인프라 운영)은 **비동기**입니다. 이런 엔드포인트는 최종 결과가 아니라 **추적 ID**를 즉시 반환합니다. CODE 작업이 포함된 plan은 **최대 2단계**의 승인을 거칠 수 있습니다 — 아래 ①이 1단계(계획 승인, 실행 전), ②·③이 2단계(실행 후)입니다. ②와 ③은 프로젝트의 저장소 연결 여부로 갈리므로 **한 task에서 둘 중 하나만** 발동합니다.

**① 계획 승인 (실행 전 — `ApprovalType`: `CHANGE`·`DEPLOYMENT`·`DOMAIN_BINDING`·`INFRA_OPERATION`)**

- HTTP 상태 202(Accepted) 또는 200이지만 페이로드에 `taskId`/`status`/`approvalIds`만 포함
- `status`가 `WAITING_APPROVAL`이면 프로젝트의 Chat 승인 정책(`GET /projects/{id}/settings/chat`)에 따라 사용자 승인이 먼저 필요합니다. **프로젝트 생성 시 5개 정책 모두 기본값 `true`**이므로, 별도로 끄지 않으면 대부분의 최초 작업은 승인 대기를 거칩니다.
- `approvalIds`의 각 ID를 `POST /api/v1/approvals/{approvalId}/approve` 또는 `/reject`로 처리해야 작업이 재개/취소됩니다.
- 승인이 필요 없으면(`approvalIds`가 빈 배열) `status`는 바로 `QUEUED`입니다.

**방치된 승인은 서버가 닫습니다.** 승인도 거절도 오지 않은 채 오래 남은 task(`WAITING_APPROVAL` / `WAITING_RESULT_APPROVAL`)는 서버가 주기적으로 `CANCELLED`로 정리하고, 그 task의 `PENDING` 승인도 함께 `CANCELLED`가 됩니다. 대화가 있으면 "오랫동안 결정되지 않아 이 작업을 종료했습니다"라는 안내가 남습니다. 기본 유예 기간은 7일이라 정상적인 사용 중에 마주칠 일은 없지만, FE는 승인 카드를 띄운 뒤 해당 승인이 `CANCELLED`로 바뀔 수 있다는 점을 고려해야 합니다(승인/거절 시도 시 409).

**② 결과 승인 (CODE 실행 후, main 반영 전 — `ApprovalType`: `RESULT`)**

- plan에 CODE step이 있고, `resultApprovalRequired` 정책(기본값 `true`)이 켜져 있으며, 프로젝트에 GitHub 저장소가 연결(BOUND)된 상태라면, **마지막 CODE step이 끝난 직후** 별도의 2단계 게이트가 발동합니다. 저장소 미연결 프로젝트(예: 최초 생성 직후의 CODE 작업 — §5.1)에는 반영할 저장소 자체가 없어 이 게이트 대신 아래 ③이 발동합니다.
- 게이트가 발동하면 변경 사항이 먼저 `preview` 브랜치에 commit·push되고, `taskId`의 `status`가 `WAITING_RESULT_APPROVAL`로 전이하며, 타입 `RESULT`인 신규 승인 1건이 `PENDING`으로 생성됩니다. 이 승인 ID는 ①의 `approvalIds`에는 없습니다(①은 실행 전에 알 수 있는 계획 승인만 포함) — `GET /api/v1/agent/tasks/{taskId}`의 `pendingApprovalId` 필드(§4.5)로 얻거나 `GET /api/v1/projects/{id}/approvals`에서 `type=RESULT`·`status=PENDING` 행을 찾습니다.
- 같은 `POST /approvals/{approvalId}/approve`/`/reject` 엔드포인트를 그대로 사용합니다. **승인**하면 그 시점 preview 브랜치 전체 상태가 main에 반영(PR 생성+merge)되고 `Change.status`가 `MERGED`로, task는 남은 step이 있으면 `QUEUED`로 재개(없으면 바로 `DONE`)됩니다. **거절**하면 main에는 반영되지 않고(`Change.status`=`REJECTED`) task는 `CANCELLED`로 종료되며, 변경 내용은 preview 브랜치에 그대로 남습니다(다음 작업이 그 위에 이어짐).
- git 반영(결과 승인)과 GitHub Pages 배포(`DEPLOYMENT` 승인 + `POST /projects/{id}/deployments`)는 **서로 다른 단계**입니다. 결과 승인은 "이 결과를 제품 소스(main)로 받아들일지"를, 배포는 "main의 현재 상태를 실제로 공개할지"를 결정합니다 — 결과 승인만으로는 라이브 사이트가 바뀌지 않습니다. 상세 흐름 예시는 §5.3.

**③ 저장소 연결 승인 (CODE 실행 후, 저장소 미연결 프로젝트 — `ApprovalType`: `REPOSITORY_BINDING`)**

- ②와 **같은 지점**(마지막 CODE step 직후)에서 평가되며, 프로젝트가 아직 저장소 미연결(NOT_BOUND)일 때 ② 대신 발동합니다. ②가 "이 preview를 main에 반영할까?"를 묻는다면 ③은 "저장소를 만들어 연결할까?"를 묻습니다.
- **왜 필요한가**: 미연결 프로젝트의 CODE 결과물은 preview 컨테이너에만 존재하고, 컨테이너는 TTL(기본 30분)로 삭제됩니다. 이 게이트가 없으면 프리뷰가 만료되는 순간 작업물이 영구 소실됩니다.
- 발동하면 task가 ②와 동일하게 `WAITING_RESULT_APPROVAL`로 전이하고, 타입 `REPOSITORY_BINDING`인 승인 1건이 `PENDING`으로 생성됩니다. 승인 ID를 얻는 방법도 ②와 같습니다(`pendingApprovalId`). 채팅 메시지에는 기본 저장소 이름 후보(프로젝트 이름 기반)가 안내됩니다 — **preview URL은 담기지 않습니다**(#391: 회전으로 죽는 주소였습니다. 프리뷰는 `access` 응답의 주소로 여세요).
- 이 타입만 **승인 정책으로 끌 수 없습니다.** 다른 타입은 끄면 "사람 확인 없이 그대로 진행"이라는 대안 동작이 있지만, 이 게이트는 끌 경우의 대안이 "작업물을 버린다"뿐이라 정책 스위치를 두지 않았습니다. `GET /projects/{id}/settings/chat`에도 대응 필드가 없습니다.
- **승인 화면 구성**: 승인 조회 응답(`GET /approvals/{id}`, `GET /projects/{id}/approvals`)의 **`input` 필드**로 입력 UI를 그립니다. `input`이 `null`이면 단순 승인/거절 버튼만, 값이 있으면 `defaultValue`를 채운 입력 필드를 함께 그리고 승인 시 그 값을 `field` 이름으로 본문에 실어 보냅니다. 저장소 이름 기본값을 `summary`("[저장소 연결] my-repo")에서 접두사를 잘라 쓰지 마세요 — 그 문구는 표시용이라 언제든 바뀝니다.

```json
{
  "approvalId": 50, "type": "REPOSITORY_BINDING", "status": "PENDING",
  "summary": "[저장소 연결] my-repo",
  "input": {
    "field": "repositoryName",
    "defaultValue": "my-repo",
    "required": false,
    "pattern": "^[a-z0-9-]+$",
    "maxLength": 100
  }
}
```

- **승인**: `POST /approvals/{approvalId}/approve`에 **선택적 본문** `{ "repositoryName": "my-repo" }`를 실어 저장소 이름을 지정할 수 있습니다. 본문을 생략(또는 `repositoryName`을 `null`/공백)하면 승인 요약에 표시된 후보 이름이 그대로 쓰입니다. 이름은 소문자·숫자·하이픈만 남기고 정규화됩니다(`My Repo!!` → `my-repo`). 같은 이름의 저장소가 이미 있으면 새로 만들지 않고 그것을 연결합니다. 연결 후 현재 작업물이 `preview` 브랜치에 push되고 task가 재개됩니다.
- **거절**: `POST /approvals/{approvalId}/reject`. **이 타입만 task를 취소하지 않습니다** — 이미 성공한 CODE 작업을 저장소에 남길지 묻는 승인이라, 거절은 "저장소를 만들지 않는다"는 뜻일 뿐이고 task는 그대로 재개되어 정상 완료(`DONE`)됩니다. 작업물은 프리뷰에만 남고 만료 시 사라집니다.

### 3.6 taskId 폴링 / SSE

비동기 작업의 진행 상황은 두 가지 방식으로 확인할 수 있습니다.

**폴링(권장, 단순)**
```
GET /api/v1/agent/tasks/{taskId}
```
`status`가 `DONE`/`FAILED`/`CANCELLED`가 될 때까지 주기적으로 호출합니다. `WAITING_INPUT` 상태이면 `question` 필드를 사용자에게 보여주고 `POST /api/v1/agent/tasks/{taskId}/input`으로 응답을 제출해야 다음 단계로 진행됩니다. `WAITING_RESULT_APPROVAL` 상태이면(§3.5②③) `pendingApprovalId`(§4.5)로 얻은 승인 ID를 `POST /api/v1/approvals/{pendingApprovalId}/approve` 또는 `/reject`로 처리해야 다음 단계로 진행됩니다. 이 상태는 `RESULT`와 `REPOSITORY_BINDING` 두 게이트가 공유하므로, 어느 쪽인지는 승인의 `type`으로 구분하세요(§3.5③은 approve에 선택적 본문을 받고 reject해도 task가 취소되지 않습니다).

결정하지 않고 오래 두면 **서버가 정리합니다.** 프리뷰가 회수되면(기본 6시간 hold 후) 또는 오래 방치되면(7일) 승인이 `CANCELLED`로 닫히고 task가 끝납니다. 이때 **어느 게이트였는지에 따라 task 결말이 다릅니다** — `RESULT`는 `CANCELLED`, `REPOSITORY_BINDING`은 **취소가 아니라 정상 종료**입니다(#401). 두 경우 모두 안내 메시지가 대화에 남습니다.

**이벤트 조회(증분)**
```
GET /api/v1/agent/tasks/{taskId}/events?afterEventId={마지막으로 받은 ID}
```
`type`은 `CREATED | WAITING_APPROVAL | QUEUED | STARTED | RETRY_QUEUED | LEASE_RECOVERED | RECOVERY_EXHAUSTED | WAITING_RESULT_APPROVAL | RESULT_APPROVED | RESULT_DECLINED | WAITING_INPUT | INPUT_RECEIVED | COMPLETED | FAILED | CANCELLED` 중 하나입니다. 여기에 스텝 진행(`STEP_STARTED | STEP_COMPLETED`)과, **코딩 에이전트(Claude Code·Codex)가 도는 동안 한 일**(#600)이 더해집니다 — `CODING_READ | CODING_EDIT | CODING_DELETE | CODING_COMMAND | CODING_SEARCH | CODING_MESSAGE`(실행당 60줄, 넘으면 `CODING_MORE` 한 번), 끝난 뒤 프리뷰를 다시 띄우는 동안 `PREVIEW_STARTING`. 한 일 이벤트는 `status: RUNNING` 이고 지금 단계의 `stepIndex`·`stepTotal`·`agentType`(`CODE`)을 그대로 달며, `message` 는 `"파일 고치기 · styles.css"`·`"명령 실행 · npm run build"`·`"에이전트: 버튼 규칙을 찾아 보겠습니다."`·`"파일 지우기 · src/old.css"`(Codex 만 따로 알린다) 처럼 화면에 그대로 쓰는 한 줄입니다(대상 160자 이내, 비밀 가림). 지금 타임라인은 글이 있는 이벤트를 모두 그리므로 따로 고치지 않아도 보입니다. 모르는 type 은 무시하세요. 매번 전체를 다시 받지 않고 `eventId`만 이어서 조회할 수 있습니다. `WAITING_RESULT_APPROVAL`은 결과/저장소 연결 승인 대기 진입, `RESULT_APPROVED`는 그 승인 완료 후 재개 이벤트입니다. `RESULT_DECLINED`는 **결정이 거절/불가였지만 task는 계속 진행되는** 경우입니다. 세 자리에서 나옵니다 — ⑴ 저장소 연결 승인 거절(§3.5③), ⑵ 저장소 연결 승인을 승인했지만 프리뷰가 이미 만료된 경우, ⑶ **저장소 연결 승인이 결정되지 않은 채 프리뷰가 회수되거나 오래 방치돼 서버가 정리한 경우**(#401). 세 경우 모두 승인 카드는 닫히고 **task는 취소되지 않습니다** — CODE 작업은 이미 성공했고 저장소에 남길지만 묻던 것이기 때문입니다. RESULT 승인 거절(§3.5②)은 task가 취소되므로 별도 타입 없이 기존 `CANCELLED`로 기록됩니다(계획 승인 거절과 동일 시맨틱).

**SSE(실시간)**
```
GET /api/v1/agent/tasks/{taskId}/events/stream?afterEventId=0
Accept: text/event-stream
```
서버가 1초 간격으로 DB의 신규 이벤트를 push합니다(`event: {type}`, `id: {eventId}`, `data: {AgentTaskEventResponse JSON}`). 상태가 `DONE`/`CANCELLED`가 되면 서버가 스트림을 자동 종료합니다(스트림 자체의 상한은 5분).

**주석 프레임(하트비트)**: 스트림을 열자마자 `:hb\n\n` 한 줄이 먼저 나가고, 이후 보낼 이벤트가 없으면 15초마다 같은 줄이 반복됩니다(`QEPLOY_AGENT_STREAM_HEARTBEAT_INTERVAL_MS`). `data:` 줄이 없으므로 **이벤트가 아니며 무시하면 됩니다** — 표준 SSE 주석입니다.

이것이 필요한 이유: `afterEventId`가 이미 최신 커서인 재연결은 보낼 이벤트가 없어 서버가 아무것도 쓰지 않습니다. 그러면 **응답 헤더조차 나가지 않아** 중간 프록시가 "업스트림이 응답을 안 준다"고 보고 스스로 끊습니다 — 운영에서 nginx가 60초마다 504를 냈고 클라이언트가 폴링으로 강등됐습니다(#370). 여는 즉시 쓰는 첫 프레임이 응답 헤더를 내보냅니다. `@RawApiResponse`이므로 envelope로 감싸지지 않습니다. taskId가 없거나 소유자가 아니면 404입니다.

### 3.7 Secret 마스킹

- **Environment 변수**(`EnvironmentVariableResponse`): `secret=true`인 변수는 생성/조회/수정 **어떤 응답에서도 `value`가 항상 `null`**입니다. 평문은 절대 API 응답에 실리지 않습니다. `secret`은 `false→true`만 가능(역방향은 400).
- **서버 실패 분류 `errorCode` 에 `INVALID_CREDENTIAL` 이 추가되었습니다**(#429). 클라우드 연결의 자격이 **만료/무효**라는 뜻이고 권한 부족(`IAM_PERMISSION`)과 다릅니다 — 정책을 고치는 게 아니라 **자격을 다시 등록**해야 합니다. 전체 값: `IAM_PERMISSION` · `QUOTA_EXCEEDED` · `ENGINE_UNSUPPORTED` · `PROVIDER_ERROR` · `INVALID_CREDENTIAL`. 모르는 값은 기존처럼 기본 문구로 떨어뜨리면 됩니다. 이 코드가 뜨면 해당 연결의 `status` 도 `INVALID_CREDENTIAL` 로 바뀌어 있습니다(같은 판정을 두 자리에서 보여줍니다).
- **CloudConnection 자격 증명**: `secretAccessKey`/`sessionToken`/`serviceAccountKeyJson`은 요청으로만 받고 응답에는 절대 포함되지 않습니다(`secretAccessKeyConfigured` 등 boolean으로 존재 여부만 노출). `accessKeyId`만 부분 마스킹되어 노출됩니다(`AKIA************3XYZ` 형식, 8자 이하면 `****`).

### 3.8 휴지통(Trash) 7일 보관

`Chat` 대화 삭제는 **soft delete**로 휴지통에 7일간 보관된 뒤 자동 영구 삭제됩니다(백엔드 스케줄러, `qeploy.chat.trash-cleanup-interval-ms`). 7일 이내에는 `POST /api/v1/trash/conversations/{id}/restore`로 복구할 수 있고, 즉시 영구 삭제하려면 `DELETE /api/v1/trash/conversations/{id}`를 호출합니다. 프로젝트를 `PROJECT_AND_REPOSITORY` 모드로 삭제하면 대화는 휴지통을 거치지 않고 **즉시** 영구 삭제됩니다(GitHub 저장소를 지우는 파괴적 작업과 함께 처리되므로).

---

## 4. 도메인별 엔드포인트 카탈로그 (§1 의 미수록 컨트롤러 참고)

각 표의 "요청"·"응답" 열은 핵심 필드만 나열합니다. 전체 필드/타입/예시 값은 Swagger UI에서 확인하세요.

### 4.1 Auth — `com.example.dvely.auth.presentation` (7)

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| GET | `/api/v1/auth/github/url` | GitHub OAuth 로그인 URL 발급 | - | `{ url }` | - |
| GET | `/api/v1/auth/github/callback` | OAuth 콜백 → 서비스 JWT 발급 | query: `code`, `state` | `{ accessToken, refreshToken, githubAppInstalled }` | 400(state 검증 실패) |
| GET | `/api/v1/auth/github/app/install-url` | GitHub App 설치 URL 발급 | Bearer 필요 | `{ url }` | 401 |
| GET | `/api/v1/auth/github/app/reauthorize-url` | GitHub App User Token 재인증 URL(재설치 불필요) | Bearer 필요 | `{ url }` | 401 |
| GET | `/api/v1/auth/github/app/callback` | GitHub App 설치/재인증 완료 콜백(GitHub이 호출, FE가 직접 호출 안 함) | query: `installation_id`, `setup_action`, `state`, `code` | 302 redirect(바디 없음, `@RawApiResponse`) | - |
| POST | `/api/v1/auth/refresh` | Access Token 재발급(rotation) | `{ refreshToken }` | `{ accessToken, refreshToken, githubAppInstalled }` | 401(`INVALID_TOKEN`/`EXPIRED_REFRESH_TOKEN`/`REVOKED_REFRESH_TOKEN`) |
| DELETE | `/api/v1/auth/logout` | 로그아웃(현재 accessToken 블랙리스트 + 전체 refreshToken 폐기) | Bearer 필요 | 없음(`ApiResponse<Void>`) | 401 |

### 4.2 User — `com.example.dvely.user.presentation` (1) + `com.example.dvely.withdrawal.presentation` (2)

| 메서드 | 경로 | 용도 | 응답(핵심 필드) |
|---|---|---|---|
| GET | `/api/v1/users/me` | 현재 로그인 유저 프로필 + GitHub App 연동 상태 | `{ id, username, avatarUrl, githubAppInstalled, githubAppTokenLinked, githubAppTokenExpired, githubAppReauthorizationRequired, githubAppAccessTokenExpiresAt, githubAppRefreshTokenExpiresAt }` (재인증 UI는 `githubAppReauthorizationRequired`로만 판단 — §2.6) |
| GET | `/api/v1/users/me/withdrawal` | 탈퇴를 막는 자원이 있는지(탈퇴 화면을 열 때) | `{ withdrawable, liveResources: [{ type, id, projectId, label, status }] }` (§2.7) |
| DELETE | `/api/v1/users/me` | 회원 탈퇴. 브라우저 로그인 전용(PAT 403) | 없음. 409 `WITHDRAWAL_BLOCKED` 면 `data` 에 남은 자원 목록 (§2.7) |

### 4.3 Project — `com.example.dvely.project.presentation` (+ Approval, Change) (24 + 4 + 3 = 31)

기본 경로 `/api/v1/projects`. 모든 엔드포인트는 `Authorization` 필요, 소유권 검증(`ownerUserId`) 포함.

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| POST | `/api/v1/projects` | 프로젝트 생성(DRAFT). **코드 생성은 시작하지 않음** — 대화로 첫 요청을 보낼 때 task가 제출된다 | `{ name, startMode(blank\|template), templateType?, draftMode(fast\|quality) }` | 202 `{ projectId, name, status }` | 400 |
| POST | `/api/v1/projects/{id}/repository` | GitHub 저장소 연결(신규 생성 또는 기존 import) | `{ repositoryMode(create\|existing), repositoryName?, repositoryFullName?, repositoryVisibility? }` | `{ projectId, repositoryFullName, repositoryVisibility, bindingStatus, repositoryHealth }` | 409(이미 연결됨), 400(저장소 접근 불가) |
| DELETE | `/api/v1/projects/{id}/repository` | 저장소 연결 해제(GitHub 저장소 자체는 삭제 안 함) | - | 204 | 404 |
| GET | `/api/v1/projects/github/repositories` | GitHub App으로 접근 가능한 내 저장소 목록. 응답은 **유저별로 60초 캐시**된다 | query: `refresh`(기본 `false`) — 사용자가 GitHub에서 저장소를 방금 만들고 돌아온 경우 `true`로 캐시를 버리고 다시 읽는다 | `[{ fullName, name, owner, visibility, defaultBranch, updatedAt }]` | - |
| GET | `/api/v1/projects` | 내 프로젝트 목록(최신 수정순) | - | `[{ projectId, name, deployStatus, currentUrl, updatedAt, updatedAtRelativeText, startMode, templateType }]` — `startMode`·`templateType` 는 상세와 같은 값(템플릿 없으면 `templateType` null) | - |
| GET | `/api/v1/projects/{id}` | 프로젝트 상세(메타데이터) | - | `{ projectId, name, status, startMode, templateType, draftMode, createdAt, updatedAt }` (`templateType`은 콘텐츠 템플릿 — 프레임워크가 아님, §5.1) | 404 |
| PATCH | `/api/v1/projects/{id}` | 프로젝트명 수정(현재 name만 수정 가능) | `{ name }` | `ProjectDetailResponse` (위와 동일 shape) | 400, 404 |
| GET | `/api/v1/projects/{id}/deletion` | 삭제 가능 여부(삭제를 막는 AWS 자원 목록, §2.8) | - | `{ deletable, liveResources: [{ type, id, projectId, label, status }] }` | 404 |
| DELETE | `/api/v1/projects/{id}` | 프로젝트 삭제 | query: `deleteMode`(`PROJECT_ONLY` 기본값 \| `PROJECT_AND_REPOSITORY`) | 204 | 404, 409(락 경합), 409 `PROJECT_DELETION_BLOCKED`(AWS 자원이 남음 — `data` 에 목록, §2.8) |
| GET | `/api/v1/projects/{id}/overview` | 개요(도메인/배포/커밋/저장소·클라우드 상태/운영조치) | - | `{ currentUrl, deployStatus, currentVersion, repositoryVersion, latestCommit, repositoryHealth, domainSummary, cloudSummary, operationActions[] }` | 404 |
| GET | `/api/v1/projects/{id}/activity-logs` | 활동 로그(Deployment/Change/Approval/Domain 통합) | - | `[{ type, message, occurredAt }]` — `type`은 고정 목록이 아니다(아래 참고) | - |

> **`activity-logs`의 `type`을 닫힌 enum으로 받지 마세요.** 값이 고정 목록이 아니라 접두사와 상태 enum의 조합으로 만들어집니다.
>
> ```
> "DEPLOYMENT_" + DeployStatus     DRAFT PENDING IN_PROGRESS PREVIEW_READY LIVE FAILED
> "CHANGE_"     + ChangeStatus     PREVIEW_READY DEPLOYED MERGED REJECTED
> "APPROVAL_"   + ApprovalStatus   PENDING APPROVED REJECTED CANCELLED
> "DOMAIN_"     + DomainStatus     REQUESTED PROVISIONING VERIFYING CONNECTED FAILED
> "PROJECT_CREATED"
> ```
>
> 네 enum 중 어디에 값이 하나 추가되면 새 `type`이 저절로 생깁니다. 실제로 FE가 이 값을 `z.enum(['PROJECT_CREATED'])`로 받고 있어서 다른 유형이 섞이는 순간 목록 전체가 파싱 실패로 사라진 적이 있습니다(2026-08-16). 화면이 이 값으로 분기하지 않는다면 열린 문자열로 받는 편이 안전합니다.

`message`는 이벤트 설명 뒤에 원문이 붙는 `"<라벨>: <본문>"` 구조입니다. `CHANGE_*` 계열은 에이전트 요약 마크다운이 통째로 들어가 30줄을 넘기도 하므로, 목록에서는 클램프하고 필요할 때 펼치는 식으로 다루세요. 서버는 자르지 않습니다 — 잘라서 보내면 상세를 볼 방법이 사라지기 때문입니다.
| GET | `/api/v1/projects/{id}/commits` | 연결 저장소 최근 커밋(미연결 시 빈 배열) | - | `[{ sha, message, author, committedAt, relativeTime }]` | - |
| GET | `/api/v1/projects/{id}/repository-health` | 저장소 접근 가능 여부 라이브 확인 | - | `{ health: HEALTHY\|REPOSITORY_NOT_FOUND\|ACCESS_DENIED\|PERMISSION_MISMATCH\|UNKNOWN_ERROR }` | - |
| GET | `/api/v1/projects/{id}/settings/chat` | Agent 승인 정책 조회 | - | `{ projectId, changeApprovalRequired, deploymentApprovalRequired, domainApprovalRequired, infraApprovalRequired, resultApprovalRequired }`(생성 시 전부 `true`. `REPOSITORY_BINDING`은 끌 수 없어 대응 필드가 없습니다 — §3.5③) | 404 |
| PATCH | `/api/v1/projects/{id}/settings/chat` | Agent 승인 정책 수정(`changeApprovalRequired`~`infraApprovalRequired` 4개 필드는 전체 필수 — 부분 수정 불가) | `{ changeApprovalRequired, deploymentApprovalRequired, domainApprovalRequired, infraApprovalRequired, resultApprovalRequired? }`(`resultApprovalRequired`만 예외적으로 nullable — 생략/`null`이면 현재 값 유지, 구버전 FE 호환용) | 위와 동일 shape | 400 |
| GET | `/api/v1/projects/{id}/settings/infrastructure` | 선택된 클라우드 연결 조회 | - | `{ projectId, cloudConnectionId, provider, displayName, region, status, lastCheckedAt, updatedAt }`(미선택 시 전부 null) | 404 |
| PUT | `/api/v1/projects/{id}/settings/infrastructure` | 클라우드 연결 선택(CONNECTED만 가능) | `{ cloudConnectionId }` | 위와 동일 shape | 409(대상이 CONNECTED 아님) |
| DELETE | `/api/v1/projects/{id}/settings/infrastructure` | 클라우드 연결 선택 해제(연결 자체는 유지) | - | 204(멱등) | - |
| GET | `/api/v1/projects/{id}/settings/infrastructure/configuration` | 인프라 설정(배포 아키텍처/컴퓨팅/스토리지/네트워크) 조회 | - | `{ projectId, configurable, settings, pendingChange }`(클라우드 미선택이어도 200, `configurable=false`) | 404 |
| PUT | `/api/v1/projects/{id}/settings/infrastructure/configuration` | 인프라 설정 저장/변경(정책 ON이면 승인 필요) | `{ deploymentArchitecture(SERVER\|CONTAINER\|SERVERLESS), computeTier(MICRO\|SMALL\|MEDIUM\|LARGE), storageType(NONE\|OBJECT_STORAGE), networkAccess(PUBLIC\|PRIVATE) }` | 위와 동일 shape(`pendingChange` 채워짐 또는 즉시 `settings` 반영) | 409(CONNECTED 미선택 또는 이미 대기 중인 변경 존재) |
| GET | `/api/v1/projects/{id}/settings/infrastructure/configuration/history` | 인프라 설정 변경 이력(모든 상태 포함, 감사용) | query: `limit`(기본 50, 최대 200) | `[{ changeId, action, status, deploymentArchitecture, computeTier, storageType, networkAccess, approvalId, actorUserId, createdAt, decidedAt }]` | - |
| GET | `/api/v1/projects/{id}/settings/cost-budget` | 비용 추정 + 예산 상태 조회 | - | `{ projectId, costAvailable, provider, currency, estimatedMonthlyCost, resourceCosts[], assumptions[], priceTableVersion, budget, budgetStatus, budgetUsagePercent }` | 404 |
| PUT | `/api/v1/projects/{id}/settings/cost-budget` | 월 예산 설정(upsert, 멱등) | `{ monthlyBudgetAmount, currency? }`(USD만 허용) | 위와 동일 shape(재계산 결과 포함) | 400 |
| DELETE | `/api/v1/projects/{id}/settings/cost-budget` | 예산 해제 | - | 204(멱등) | - |
| GET | `/api/v1/projects/{id}/settings/repository` | 저장소 연결 설정 조회(`defaultBranch`는 GitHub 라이브 조회, 실패 시 null) | - | `{ projectId, connected, repositoryFullName, repositoryUrl, defaultBranch, repositoryVisibility, bindingStatus, repositoryHealth, connectedAt, lastSyncedAt }` | 404 |
| GET | `/api/v1/projects/{id}/approvals` | 프로젝트 승인 목록(전체 상태) | - | `[ApprovalResponse]` | - |
| GET | `/api/v1/approvals/{approvalId}` | 승인 상세 | - | `{ approvalId, projectId, conversationId, taskId, type(CHANGE\|DEPLOYMENT\|DOMAIN_BINDING\|DOMAIN_UNBIND\|INFRA_OPERATION\|RESULT\|REPOSITORY_BINDING\|DATABASE_PROVISION\|SERVER_PROVISION), status(PENDING\|APPROVED\|REJECTED\|CANCELLED), summary, input, createdAt, decidedAt }`(`input`은 §3.5③ — 값을 함께 받아야 하는 승인에만 채워지고 나머지는 null) | 404 |
| POST | `/api/v1/approvals/{approvalId}/approve` | 승인(계획 승인은 모든 필요 승인 완료 시 task 자동 재개. `type=RESULT`는 단독 결정 — 즉시 preview→main 반영 후 task 재개, §3.5②. `type=REPOSITORY_BINDING`은 저장소 생성·연결 후 task 재개, §3.5③) | 선택 · `{ repositoryName? }`(`REPOSITORY_BINDING`에서만 의미 있음. 생략/`null`/공백이면 승인 요약의 후보 이름 사용. 다른 타입은 무시) | `ApprovalResponse` | 409(이미 처리됨, 또는 RESULT 반영 중 GitHub merge 충돌/실패로 PENDING 유지) |
| POST | `/api/v1/approvals/{approvalId}/reject` | 거절(task 취소. `type=RESULT`는 main 미반영 + Change=REJECTED. `option=KEEP`(기본)이면 변경은 preview 브랜치에 잔존, `REVERT`면 preview 를 main 과 같은 상태로 되돌린 뒤 거절. **`type=REPOSITORY_BINDING`만 task를 취소하지 않고** 그대로 재개·완료, §3.5③) | 선택 · `{ option? }`(`KEEP`\|`REVERT`, RESULT 에서만 의미 있음) | `ApprovalResponse`(+`rejectOption`) | 409(이미 처리됨), 409 `RESULT_REVERT_UNAVAILABLE`, 502 `RESULT_REVERT_FAILED`(둘 다 PENDING 유지, message 를 그대로 표시) |
| GET | `/api/v1/approvals/{approvalId}/result-scope` | RESULT 승인이 main 에 실제로 반영할 범위·거절 옵션(#532). 결과 카드를 열 때 호출. 응답 모양은 `.notion/api.md` §14.3 | - | `{ approvalId, base, head, status, scopeState(READY\|UNAVAILABLE\|DECIDED), notice, scope, decidedSnapshot, rejectOptions }` | 400(RESULT 아님), 404, 403 `GITHUB_APP_REAUTHORIZATION_REQUIRED` |
| GET | `/api/v1/projects/{id}/changes` | 프로젝트 코드 변경(Change) 목록 | - | `[ChangeResponse]` | - |
| GET | `/api/v1/changes/{changeId}` | Change 상세 | - | `{ changeId, projectId, conversationId, taskId, previewSessionId, status(PREVIEW_READY\|MERGED\|REJECTED\|DEPLOYED), summary, approvalId, prNumber, mergeCommitSha, mergedAt, createdAt, updatedAt }`(`approvalId`~`mergedAt`은 결과 승인 게이트가 발동하지 않은 legacy 변경이면 전부 null) | 404 |
| GET | `/api/v1/changes/{changeId}/diff` | Change의 git diff 텍스트 | - | `{ changeId, diff }` | 404 |

### 4.4 Chat — `com.example.dvely.chat.presentation` (9)

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| GET | `/api/v1/projects/{id}/conversations` | 프로젝트 대화 목록(휴지통 제외, 최신순) | - | `[ConversationResponse]` | - |
| POST | `/api/v1/projects/{id}/conversations` | 대화 생성 | - | 201 `ConversationResponse` | 403(소유자 아님) |
| GET | `/api/v1/conversations/{id}` | 대화 상세 | - | `ConversationResponse` | 404 |
| DELETE | `/api/v1/conversations/{id}` | 대화 삭제(휴지통 이동, soft delete) | - | 204 | 404 |
| GET | `/api/v1/trash/conversations` | 휴지통 대화 목록(삭제 후 7일 이내만) | - | `[ConversationResponse]`(`deleted=true`, `remainingRetentionDays` 포함) | - |
| POST | `/api/v1/trash/conversations/{id}/restore` | 휴지통 대화 복구(7일 경과 시 불가) | - | `ConversationResponse` | 404, 409(7일 경과) |
| DELETE | `/api/v1/trash/conversations/{id}` | 휴지통 대화 영구 삭제 | - | 204 | 404 |
| GET | `/api/v1/conversations/{id}/messages` | 대화 메시지 목록(생성순) | - | `[MessageResponse]` | 404 |
| POST | `/api/v1/conversations/{id}/messages` | 메시지 저장 + Decision Agent 동기 판단(승인 정책에 따라 Agent task 큐잉) | `{ content, aiProvider, pins? }` — **`aiProvider` 필수**(#364). `pins` 는 프리뷰에서 짚은 곳 5개까지(#575, 아래) | 201 `{ messageId, conversationId, role, content, tokenCount, createdAt, taskId, kind, pins }`(`taskId`는 판단 성공 시에만 채워짐, `pins` 는 칩 `[{position, label}]`) | 400, 404 |

### 4.5 Agent — `com.example.dvely.agent.presentation` (8)

기본 경로 `/api/v1/agent`.

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| POST | `/decision` | 자연어 요청 분석 → 실행 계획 수립 + 비동기 제출 | `{ content, aiProvider(ANTHROPIC\|OPENAI\|GLM\|CLAUDE_CODE\|CODEX), projectId?, conversationId?, model?, thinking? }` | `{ steps[], reasoning, aiProvider, taskId, status, approvalIds }` | 400, 401, 429/502/503(AI 제공자) |
| GET | `/tasks/{taskId}` | 태스크 상태 조회 | - | `{ taskId, status, previewCreated, summary, error, question, failureLog, suggestedFix, attempt, maxAttempts, retryable, pendingApprovalId }` | 404 |
| GET | `/tasks/{taskId}/events` | 영속 이벤트 목록(증분) | query: `afterEventId`(기본 0) | `[{ eventId, taskId, type, status, message, createdAt }]` | 404 |
| GET | `/tasks/{taskId}/events/stream` | SSE 이벤트 스트림 | query: `afterEventId` | `text/event-stream`(`@RawApiResponse`) | 404(emitter null) |
| POST | `/tasks/{taskId}/input` | `WAITING_INPUT` 상태의 태스크에 사용자 입력 제출 | `{ value }` | 204 | 400(WAITING_INPUT 아님), 404 |
| DELETE | `/tasks/{taskId}` | 대기/실행 중 태스크 취소 | - | 204 | 404 |
| POST | `/tasks/{taskId}/retry` | 실패한 태스크를 저장된 plan + 현재 step부터 재시도 | - | 202 | 409(PENDING 승인이 남아있거나 attempt가 maxAttempts에 도달함 — `retryable`이 `false`) |
| DELETE | `/session` | 현재 유저의 모든 PreviewSession 종료(Docker 컨테이너 정리) | - | 204 | 404(종료할 세션 없음) |

`TaskStatus` 전체 값: `PENDING · WAITING_APPROVAL · QUEUED · RETRY_WAIT · RUNNING · WAITING_INPUT · WAITING_RESULT_APPROVAL · DONE · FAILED · CANCELLED`. `WAITING_RESULT_APPROVAL`(#56)은 plan의 마지막 CODE step이 끝난 직후, 사람의 게이트 결정을 기다리는 상태입니다 — worker가 절대 claim하지 않는 상태이므로 사람의 승인/거절 없이는 자동으로 빠져나가지 않습니다. 저장소가 연결된 프로젝트는 결과(preview+diff) 반영을 위한 `RESULT` 승인(§3.5②), 미연결 프로젝트는 `REPOSITORY_BINDING` 승인(§3.5③)을 기다리며, **두 경우가 같은 상태 값을 공유**하므로 어느 쪽인지는 승인의 `type`으로 구분해야 합니다.

`pendingApprovalId`(nullable Long, #57): 이 태스크에 걸린 **PENDING 승인 중 가장 오래된 것의 ID**(예: 빌드 실패 자동복구가 만드는 CHANGE 승인, 또는 `WAITING_RESULT_APPROVAL` 상태의 RESULT·REPOSITORY_BINDING 승인). `WAITING_RESULT_APPROVAL` 상태에서는 이 시점 PENDING 승인이 정확히 1건(RESULT 또는 REPOSITORY_BINDING 중 하나 — 둘이 동시에 열리는 일은 없습니다)뿐이므로 항상 그 게이트 승인 ID를 신뢰할 수 있습니다 — 별도 `GET /projects/{id}/approvals` 조회 없이 바로 `POST /approvals/{pendingApprovalId}/approve`(`/reject`)를 호출하면 됩니다. null이면 승인 대기 없음.

`retryable`(boolean, #57): `POST /tasks/{taskId}/retry` 호출이 실제로 성공할지 여부 — `/retry`의 게이트(§4.5 위 표)와 **동일한 정의**를 read-only로 미리 보여주는 힌트입니다. `true`가 되려면 `status`가 `FAILED`이고, `pendingApprovalId`가 `null`(승인 대기 중인 건이 없음)이며, `attempt < maxAttempts`여야 합니다. `pendingApprovalId`가 채워져 있으면 이 값은 항상 `false`이며 `/retry`를 호출해도 409로 거부됩니다 — 먼저 그 승인을 approve/reject로 처리해야 합니다(승인 처리 자체가 재실행/재개를 트리거함).

`AgentType`(`POST /decision` 응답의 `steps[].agentType`으로 직접 노출됨. task 상태 폴링 응답에는 없음): `CHAT · CODE · DEPLOY · DOMAIN_BIND · INFRA_OPERATE`.

#### 모델·thinking 선택 (#86)

`POST /decision`의 `model`·`thinking`은 **둘 다 선택 항목**입니다. 보내지 않으면 기존과 동일하게 서버에 설정된 provider 기본 모델 + thinking 없음으로 동작하므로, 이 기능을 쓰지 않는 화면은 요청을 바꿀 필요가 없습니다.

- `model`(string, nullable): 사용할 모델 ID. 서버가 허용한 모델이 아니면 **400**입니다. 허용 목록은 배포 설정(`qeploy.ai.<provider>.allowed-models`)이며 기본값은 "설정된 기본 모델 하나"입니다 — 모델 선택 UI를 붙이려면 어떤 값을 노출할지 백엔드와 먼저 맞춰주세요.
- `thinking`(enum, nullable): `OFF · LOW · MEDIUM · HIGH`. 미지정은 `OFF`입니다. **해당 모델이 thinking을 지원하지 않으면 무시하지 않고 400을 반환합니다** — 조용히 무시하면 켜진 요청과 결과가 구분되지 않아, 동작하지 않는 컨트롤을 사용자에게 보여주게 되기 때문입니다.

확정된 설정은 그 태스크의 모든 단계에 그대로 적용됩니다(실행 도중 서버 설정이 바뀌어도 태스크가 모델을 갈아타지 않음). 400 응답의 `message`에 사용 가능한 값이 함께 담기므로 그대로 노출해도 됩니다.


#### 모든 AI 실행은 본인 키로 나갑니다 (#364, 2026-09-21)

**서버 키로 도는 경로가 없어졌습니다.** 예전에는 `aiProvider` 를 생략하거나 벤더(`ANTHROPIC`·`OPENAI`·`GLM`)를 지정하면 배포에 설정된 운영자 키로 실행되고 그 비용이 운영자에게 청구됐습니다. 지금은 **호출한 사용자가 등록한 키**로만 실행됩니다.

FE 가 실제로 바뀌어야 하는 것은 세 가지입니다.

- **프리뷰에서 짚기(#575, Dvely_FE #211).** 프리뷰 iframe 문서에는 짚기 브리지가 들어 있습니다(설계 `docs/device-preview-share-design.md` §16).
  - iframe 에 `postMessage({qeploy:'pin', v:1, type:'hello'}, '*')` 를 보내 `{qeploy:'pin', v:1, type:'ready', caps}` 가 오면 짚을 수 있습니다. 1.5초 안에 안 오면 짚기 버튼을 끕니다.
  - `hover {x, y}` → `hit {x, y, bounds?}`(테두리 그리기), `probe {id:'p1', x, y}` · `probe {id, rect:{x,y,w,h}}` · `probe {id, screen:true}` → `result {id, result}`, `scroll {dx, dy}`. 좌표는 iframe 뷰포트에 대한 0~1 비율입니다.
  - 받는 쪽은 `event.source === iframe.contentWindow` 이고 `data.qeploy === 'pin'` 인 것만 받습니다(origin 은 `"null"`). iframe 에 `sandbox` 속성은 달지 않습니다(쿠키가 빠져 401).
  - 보낼 때 `pins: [{result, scope, peers?}]`(`result` 는 받은 그대로, `scope` 는 고른 사다리 칸, `peers` 는 고른 칸에 `peers` 가 있을 때 "같은 것 모두"). 웹 결과에는 문장 칸(`kind: "text"`)이 요소 칸 앞에 올 수 있고 그때 `defaultScope` 는 1 이다(#694 PR-6). 형식이 틀리거나 6개 이상이면 400 이고 아무것도 저장되지 않으니 입력창을 지우지 않습니다.
- **`aiProvider` 를 생략할 수 없습니다.** `POST /conversations/{id}/messages` 에서도 필수가 됐습니다(예전에는 생략 시 서버 기본 제공자로 실행). 비워 보내면 **400** 입니다. `POST /agent/decision` 은 원래부터 필수였습니다.
- **`GET /agent/ai-providers` 의 의미가 바뀌었습니다.** 이제 "배포가 키를 가진 제공자"가 아니라 **"이 사용자가 키를 등록한 제공자"** 목록입니다. 키를 하나도 등록하지 않았으면 **빈 배열**이 옵니다 — 그 상태에서는 입력을 잠그고 키 등록(`/api/v1/ai-credentials`)으로 보내면 됩니다.
- **키가 없으면 `AI_CREDENTIAL_NOT_REGISTERED`(400)** 입니다. 코딩 에이전트뿐 아니라 **모든 AI 실행 경로**(계획·채팅·코드 생성)가 이 코드를 낼 수 있습니다. `message` 에 어느 벤더 키가 없는지 담기므로 그대로 안내해도 됩니다.

키는 **벤더 단위로 한 번만** 등록하면 됩니다. `CLAUDE_CODE` 는 Anthropic 키를, `CODEX` 는 OpenAI 키를 씁니다 — 같은 키가 그 벤더의 chat-completions 실행(계획·채팅)과 CLI 실행(코드 생성) 양쪽에 쓰입니다.

#### 코딩 에이전트 제공자

`aiProvider` 에 **코딩 에이전트**(`CLAUDE_CODE`·`CODEX`)를 지정할 수 있습니다(2026-09-11).

벤더 제공자와 다른 점은 하나입니다.

- **`model`·`thinking` 을 지정할 수 없습니다.** 코드 생성 단계는 벤더 CLI 가 모델을 정하므로 목록이 비어 오고(`models: []`, `defaultModel: null`), 지정해 보내면 **400** 입니다. 무시하지 않고 거절하는 이유는, 조용히 무시하면 사용자가 고르지 않은 모델을 골랐다고 믿게 되기 때문입니다.

> 계획(DECISION)과 채팅 단계는 CLI 가 아니라 그 벤더의 chat-completions 로 돕니다. 사용자가 등록한 같은 키를 쓰므로 추가로 등록할 것은 없습니다. **2026-09-21 이전에는 이 경로가 막혀 있어, 코딩 에이전트를 고르면 계획 단계에서 바로 실패했습니다** — 그 회귀는 해소됐습니다.

#### GLM 제공자

`aiProvider: "GLM"` 은 OpenRouter 를 거쳐 GLM 을 호출합니다. FE 관점에서는 기존 두 제공자와 계약이 완전히 같습니다 — 요청/응답 형태, `model`·`thinking` 규칙, 아래의 AI 제공자 오류 코드가 모두 그대로입니다.

- 기본 모델은 `z-ai/glm-4.6`(OpenRouter 모델 슬러그)이며, `model` 로 다른 값을 보내려면 다른 제공자와 마찬가지로 배포 설정의 허용 목록에 있어야 합니다.
- `thinking` 을 지원합니다. 다만 **서버가 어느 게이트웨이를 쓰도록 설정됐는지에 따라 단계의 의미가 달라집니다** — OpenRouter 경유면 `LOW·MEDIUM·HIGH` 가 그대로 전달되고, Z.ai 직결이면 게이트웨이에 단계 개념이 없어 세 값이 모두 같은 "켜짐"으로 처리됩니다. 단계를 노출하는 UI 를 만든다면 이 점을 백엔드와 먼저 확인해주세요.
- 오류 `message` 의 제공자 이름은 `GLM(OpenRouter)` 로 표기됩니다. 키·크레딧을 확인해야 하는 곳이 OpenRouter 이기 때문입니다.

#### AI 제공자 오류 (#85)

제공자(Anthropic/OpenAI/GLM) 쪽 사정으로 실패한 경우는 일반 500이 아니라 아래 코드로 구분되어 옵니다. **요청 자체는 정상이므로 요청 내용을 고쳐 재시도할 대상이 아닙니다.**

| code | HTTP | 의미 | FE 처리 |
|---|---|---|---|
| `AI_PROVIDER_UNAVAILABLE` | 503 | API 키 미설정 · 인증 실패 · **크레딧 부족** | 재시도 금지. `message`를 그대로 노출하고 **다른 provider 선택을 유도** |
| `AI_PROVIDER_RATE_LIMITED` | 429 | 요청량 한도 초과 | 잠시 후 재시도 가능 |
| `AI_PROVIDER_ERROR` | 502 | 제공자 장애 · 연결 실패 | 잠시 후 재시도 가능 |

`message`는 사유별로 완결된 안내 문장(예: `"OpenAI 크레딧이 부족해 요청을 처리할 수 없습니다. 다른 AI 제공자를 선택하거나 결제 상태를 확인해주세요."`)이므로 가공 없이 그대로 표시하면 됩니다.

비동기 실행(CODE/CHAT 단계) 중 같은 실패가 발생하면 태스크는 `FAILED`가 되고 **동일한 문장이 어시스턴트 채팅 메시지로** 저장됩니다. 이 경우는 build 실패가 아니므로 자동 재시도를 하지 않으며 `retryable`도 `false`입니다.

#### 동시 실행 상한 — 사용자별(#509)·서버 전체(#624)

한 사용자가 동시에 돌릴 수 있는 작업과 띄워 둘 수 있는 프리뷰에 상한이 있습니다(기본: 작업 2, 프리뷰 3). 넘으면 429 로 옵니다. `AI_PROVIDER_RATE_LIMITED` 와 달리 **시간이 지나서 풀리는 것이 아니라** 진행 중인 것이 끝나거나 닫혀야 풀리므로, 자동 재시도 대신 `message` 를 그대로 보여 주세요(지금 수·상한·다음 행동이 들어 있습니다).

| code | HTTP | 나오는 곳 | FE 처리 |
|---|---|---|---|
| `ACTIVE_RUN_LIMIT_EXCEEDED` | 429 | `POST /conversations/{id}/messages`, `POST /agent/tasks`, 도메인 연결·해제, `POST /agent/tasks/{taskId}/retry`, `POST /approvals/{id}/approve`(계획 승인이 작업을 시작시킬 때), `POST /agent/tasks/{taskId}/input` | `message` 표시. 아무것도 반영되지 않았다 — 메시지 전송이면 **메시지가 저장되지 않았으므로** 입력창을 지우지 않고, 승인이면 카드가 PENDING 그대로라 나중에 다시 누르면 되고, 되묻기 답이면 폼을 닫지 않는다 |
| `PREVIEW_LIMIT_EXCEEDED` | 429 | `POST /projects/{id}/preview-session` | `message` 표시. 열린 프리뷰를 닫을 수 있게 안내 — `GET /preview-sessions`(#651)로 내 프리뷰와 `closable` 을 보여 주고 `DELETE /preview-sessions/{id}` 로 닫는다 |
| `PREVIEW_CAPACITY_EXCEEDED` | 429 | `POST /projects/{id}/preview-session` | **서버 전체** 프리뷰 자리가 찼다(#624). 이 사용자가 아무것도 띄우지 않았어도 온다 — 위 행의 "프리뷰를 닫으라" 안내를 붙이지 말고 `message` 만 표시. 잠시 뒤 다시 시도하면 된다(다른 사용자의 프리뷰가 닫히면 풀린다). 아무것도 반영되지 않았다 |
| `PREVIEW_IN_USE` | 409 | `DELETE /preview-sessions/{id}`, `POST /projects/{id}/preview-session?force=true`, `DELETE /agent/session` | 진행 중이거나 결정을 기다리는 작업이 쓰는 프리뷰라 **아무것도 닫지 않았다**(#650). `message` 를 그대로 보이고(결과 승인 대기면 "결과 승인을 먼저 결정해 주세요"), `data.blocked[]`(`sessionId`·`projectId`·`taskId`·`taskStatus`)로 어느 작업인지 보여 준다. 결과 승인 카드로 보내거나 작업 취소를 안내 |

- 승인·되묻기를 기다리는 작업은 "진행 중"으로 세지 않습니다. 작업 상한은 `PENDING`·`QUEUED`·`RETRY_WAIT`·`RUNNING` 만 셉니다. 대신 기다리던 작업을 다시 돌리는 순간(계획 승인, 되묻기 답, 재시도)에 상한을 봅니다. 결과 승인·저장소 연결 승인은 상한을 보지 않습니다.
- 프리뷰는 자리가 없으면 서버가 먼저 **끝난 작업의 프리뷰**를 오래 안 본 순서로 닫습니다(`EXPIRED`). 그래서 대개는 거절 없이 새로 뜨고, 대신 오래된 작업 결과 프리뷰가 닫혀 있을 수 있습니다. 닫힌 프리뷰는 TTL 로 만료된 것과 똑같이 보입니다(닫힌 이유는 따로 내려가지 않습니다):
  - 다시 열기 `POST /preview-sessions/{id}/access` → **409** `CONFLICT`, `message` "종료된 프리뷰입니다. 프리뷰를 다시 띄워 주세요."(준비 중이면 "아직 준비 중인 프리뷰입니다. 준비가 끝나면 다시 열어 주세요.") — 문장을 그대로 헤드라인으로 써도 되고, 프로젝트 프리뷰라면 `POST /projects/{id}/preview-session` 으로 다시 띄우게 안내
  - 상태 `GET /preview-sessions/{id}/status` → 200, `sessionStatus: "EXPIRED"`, `containerRunning: false`
  - 이미 떠 있던 iframe 은 다음 문서 요청부터 게이트웨이 **404**
  - `GET /projects/{id}/preview-session` 은 닫힌 세션을 고르지 않는다(남은 세션이 있으면 그것, 없으면 204)
- CODE 단계가 프리뷰 상한에 걸리면 위 AI 제공자 오류와 같은 방식입니다: 태스크가 `FAILED` 가 되고 같은 문장이 `TASK_FAILED` 어시스턴트 메시지로 남습니다.
- **서버 전체 상한(#624)** — 사용자별 상한과 별도로 서버 전체의 프리뷰 수(기본 4)와 동시에 도는 코딩 에이전트(`CLAUDE_CODE`·`CODEX`, 기본 2) 수에 상한이 있습니다. 서버가 찼으면 끝난 작업의 프리뷰를 사용자와 상관없이 오래 안 본 순서로 닫아 자리를 만들고, 그래도 없을 때만 거절합니다. 프리뷰 띄우기는 `429 PREVIEW_CAPACITY_EXCEEDED`, CODE 단계는 위와 같이 `FAILED` + `TASK_FAILED` 로 옵니다. 코딩 에이전트 자리가 없을 때도 CODE 단계 실패로만 옵니다("변경은 반영하지 않았습니다. 잠시 뒤 다시 시도해주세요.") — `retryable` 이면 재시도 버튼으로 다시 돌리면 됩니다.

### 4.6 Deployment — `com.example.dvely.deployment.presentation` (10)

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| POST | `/api/v1/projects/{id}/deployments` | GitHub Pages 배포 요청(영속 Job, 즉시 PENDING) | `{ deployTargetType(LATEST\|VERSION), versionName? }` | 202 `{ deploymentId, projectId, deployTargetType, versionName, status, pagesUrl, createdAt }` | 400 |
| GET | `/api/v1/deployments/{id}` | 배포 상태 조회(진행 중이면 GitHub Actions 실시간 buildStatus 포함) | - | `{ historyId, projectId, deployTargetType, versionLabel, deployedUrl, status(PENDING\|IN_PROGRESS\|LIVE\|FAILED), buildStatus, buildConclusion, triggeredAt, updatedAt }` | 404 |
| GET | `/api/v1/projects/{id}/deployments` | 배포 이력 목록(최신순, 한 번에 최대 200건 — #625) | query: `limit`(기본·최대 200), `after`(이전 응답의 `X-Qeploy-Next-Cursor`) | `[{ historyId, projectId, deployTargetType, versionLabel, deployedUrl, status, triggeredAt, updatedAt, retriedFromHistoryId }]` | - |
| GET | `/api/v1/projects/{id}/versions` | merge 커밋 기준 버전 목록 | - | `[{ versionId, versionName, commitSha, title, deployStatus, mergedAt }]` | - |
| GET | `/api/v1/projects/{id}/deployment-candidates` | 재배포/롤백 가능한 성공(LIVE·PREVIEW_READY) 버전만 | - | `[{ versionId, versionName, commitSha, title, deployStatus, deployedUrl, deployedAt }]` | - |
| GET | `/api/v1/deployments/{id}/logs` | GitHub Actions 빌드 로그(Job/Step 상태 + 전체 로그 텍스트) | - | `{ historyId, workflowRunId, jobs[{ jobId, name, status, conclusion, steps[] }], logText }` | 404 |
| POST | `/api/v1/deployments/{id}/retry` | 실패한 배포를 새 이력으로 재큐잉(기존 이력 보존) | - | 201 `DeployResponse` | 409(대상이 FAILED 아님) |
| POST | `/api/v1/deployments/{id}/failure-analysis` | 실패 원인 분석 실행(룰 기반, 이미 있으면 멱등 재사용) | - | `{ deploymentId, summary, logExcerpt, suggestedFix, analysisSource(항상 RULE_BASED), analyzedAt }` | 409(대상이 FAILED 아님) |
| GET | `/api/v1/deployments/{id}/failure-analysis` | 저장된 분석 결과만 조회(부작용 없음) | - | 위와 동일 shape | 404(분석 이력 없음 — 먼저 POST 필요) |
| GET | `/api/v1/versions/{versionId}` | 버전 상세(merge 유저/PR/배포 URL) | - | `{ versionId, versionName, commitSha, title, description, deployStatus, deployedUrl, mergedBy, mergedByAvatarUrl, prNumber, mergedAt }` | 404 |

### 4.7 DomainBinding — `com.example.dvely.domainbinding.presentation` (7)

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| GET | `/api/v1/domain-search` | 관리형 서브도메인 사용 가능 여부 검색 | query: `keyword` | `{ keyword, results[{ type, hostname, available, price, currency }] }` | - |
| GET | `/api/v1/projects/{id}/domains` | 프로젝트 연결 도메인 목록 | - | `[DomainResponse]` | - |
| POST | `/api/v1/projects/{id}/domains` | 도메인 연결 요청(Agent task로 비동기 처리) | `{ type(managed_subdomain\|custom_domain\|purchasable_domain), label?, hostname?, verificationMethod?(CNAME\|A), hostingTarget?(GITHUB_PAGES\|AWS\|GCP) }` | 202 `{ taskId, status, approvalIds }` | 400 |
| GET | `/api/v1/domains/{id}` | 도메인 상태 조회 | - | `{ domainId, projectId, type, hostingTarget, hostname, status(REQUESTED\|PROVISIONING\|VERIFYING\|CONNECTED\|FAILED), verificationMethod, dnsTarget, httpsEnforced, certificateStatus, certificateExpiresAt, lastCheckedAt }` | 404 |
| GET | `/api/v1/domains/{id}/verification-guide` | DNS에 등록할 A/CNAME 레코드 안내 | - | `{ hostname, verificationMethod, records[{ type, host, value }] }` | 404 |
| POST | `/api/v1/domains/{id}/verification-checks` | DNS 검증 재시도(현재 DNS 조회해 상태 갱신) | - | `DomainResponse` | 404 |
| DELETE | `/api/v1/domains/{id}` | 도메인 연결 해제 요청(Agent task로 비동기 처리) | - | 202 `{ taskId, status, approvalIds }` | 404 |

### 4.8 Environment — `com.example.dvely.environment.presentation` (5)

기본 경로 `/api/v1/projects/{id}/environment-variables`.

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| GET | `(기본 경로)` | 환경변수 목록(scope 필터, scope asc → key asc 정렬) | query: `scope?`(PREVIEW\|PRODUCTION) | `[{ environmentVariableId, scope, key, value(secret이면 항상 null), secret, createdAt, updatedAt }]` | - |
| GET | `/history` | 변경 이력(값 자체는 기록 안 함) | query: `limit?`(기본 50, 최대 200) | `[{ historyId, environmentVariableId, scope, key, action(CREATED\|UPDATED\|DELETED), secret, valueChanged, actorUserId, createdAt }]` | - |
| POST | `(기본 경로)` | 환경변수 생성 | `{ key, value, scope(PREVIEW\|PRODUCTION), secret }` | 201 위 목록 항목 shape | 409(동일 프로젝트+scope+key 중복) |
| PATCH | `/{variableId}` | value/secret만 수정(key·scope 불변) | `{ value?, secret? }`(PATCH 시맨틱: 생략=유지) | 위와 동일 shape | 400(secret true→false 시도) |
| DELETE | `/{variableId}` | 삭제 | - | 204 | 404(멱등 아님) |

### 4.9 CloudConnection — `com.example.dvely.cloudconnection.presentation` (7)

기본 경로 `/api/v1/cloud-connections`.

> **⚠️ AWS 임시 자격은 400 입니다.** `accessKeyId` 가 `ASIA` 로 시작하면(STS 임시 자격) 거부합니다 — 세션 토큰은 15분~36시간 뒤 만료되고 갱신되지 않아, 연결이 등록 직후 검증을 통과한 뒤 **며칠 뒤 조용히 죽습니다**(배포는 전부 AWS 403, 연결 화면은 "연결됨"). 장기 키(`AKIA`)에 `sessionToken` 이 붙어 와도 거부합니다(장기 키는 세션 토큰을 쓰지 않습니다).
>
> FE 안내 문구는 **IAM 사용자의 장기 Access Key(`AKIA`) 또는 역할 ARN(권장)** 으로 유도하면 됩니다. 400 응답의 `message` 가 그대로 쓸 수 있는 문장입니다.
>
> 이미 임시 자격으로 등록된 연결은 남아 있고, 만료되면 상태가 `INVALID_CREDENTIAL` 로 바뀝니다(최대 1시간). **그때는 재등록이 아니라 `PUT /{id}/credentials`(자격 교체)로 유도합니다(#491)** — 그 연결로 만든 DB·서버·CDN 은 연결 id 로만 다뤄서, 새 연결을 만들면 기존 리소스를 지울 수 없게 되고 사용자 AWS 에 과금 리소스로 남습니다.

| 메서드 | 경로 | 용도 | 요청 | 응답(핵심 필드) | 주요 에러 |
|---|---|---|---|---|---|
| GET | `(기본 경로)` | 내 클라우드 연결 목록 | - | `[CloudConnectionResponse]` | - |
| POST | `(기본 경로)` | AWS/GCP 연결 등록(형식 검증만, 실 권한 확인은 별도 Job). **AWS 임시 자격은 거부됩니다** — 아래 주의 | `{ provider(AWS\|GCP), displayName, region, accountId?, roleArn?, awsCredentialType?(ACCESS_KEY\|ROLE_ARN), accessKeyId?, secretAccessKey?, sessionToken?, gcpCredentialType?(SERVICE_ACCOUNT_KEY\|SERVICE_ACCOUNT_EMAIL), serviceAccountKeyJson?, projectId?, serviceAccountEmail? }` | 201 `{ cloudConnectionId, provider, status(보통 VALIDATED), jobId }` | 400 |
| GET | `/{id}` | 연결 상세 조회 | - | `CloudConnectionResponse`(시크릿은 `*Configured` boolean으로만) | 404 |
| GET | `/{id}/health` | 저장된 마지막 상태 조회(재검증 아님) | - | `{ cloudConnectionId, provider, status, message, checkedAt }` | 404 |
| POST | `/{id}/verification-jobs` | 실 권한 확인 Job 생성 | - | 202 `{ jobId, cloudConnectionId, status, connectionStatus, message, attempt, createdAt, startedAt, completedAt }` | 404 |
| GET | `/api/v1/cloud-connection-verification-jobs/{jobId}` | 검증 Job 상태 폴링 | - | 위와 동일 shape(`status`: PENDING\|RUNNING\|SUCCEEDED\|FAILED) | 404 |
| PUT | `/{id}/credentials` | **자격 교체**(#491). 연결 id·리전 유지, AWS 자격만 바꾸고 세션 토큰은 지움. 상태 VALIDATED + 검증 Job. `INVALID_CREDENTIAL` 연결의 조치 버튼 | `{ awsCredentialType?(ACCESS_KEY\|ROLE_ARN, 생략 시 현재 방식), accountId?, roleArn?, accessKeyId?, secretAccessKey? }` | 202 검증 Job(아래 verification-jobs 와 같은 shape) | 400(ASIA·형식·**연결의 accountId 와 다른 계정**·GCP 연결) / 404 |
| DELETE | `/{id}` | 연결 정보 삭제(실 클라우드 리소스는 삭제 안 함). **그 연결로 만든 리소스가 남아 있으면 409**(#495) — 만료 안 된 DB, 종료 안 된 서버(FAILED 포함), 프로젝트가 이 연결을 고른 CloudFront 도메인, 정리 대기 중인 CDN. `message` 에 남은 개수와 '자격 교체' 안내가 있어 그대로 보여주면 된다 | - | 204 | 404 / 409 |

**연결 가이드 `GET /requirements?provider=AWS&credentialType=…`** (#493 추가 필드, 기존 필드는 그대로)
- `credentialCases[]`: `{ type(ROLE_ARN|ACCESS_KEY|TEMPORARY), label, lifetime, supported, recommended, summary, howToGet[], caution }`. 자격 종류 카드용. `TEMPORARY` 는 항상 `supported=false` — 받지 않는 이유와 대안을 보여주는 카드다(AWS Academy·SSO·`aws sts` 키가 여기 해당). `ROLE_ARN.supported` 는 환경에 위임이 준비됐는지에 따른다(false 면 비활성 카드). `recommended` 는 정확히 하나
- `policyModules[]`: `{ key, label, description, required, defaultSelected, statements[] }`. 체크박스용. `required` 는 체크 해제 불가(`core`). **조합**: 고른 묶음의 `statements` 를 `Sid` 기준으로 중복 제거해 합치고 `{ "Version": "2012-10-17", "Statement": [...] }` 로 감싼다 — 그 JSON 을 복사해 IAM 정책 생성에 붙여넣는다. `defaultSelected` 묶음을 전부 고른 결과는 `recommendedPolicy` 와 같다(BE 테스트가 고정). `ecrImages` 는 기본 꺼짐(서버가 ECR 전송일 때만)
- 정책 내용을 FE 에 하드코딩하지 않는다 — BE 가 AWS 액션을 늘리면 이 응답만 바뀐다

`CloudConnectionStatus` 전체 값: `VALIDATED · VERIFYING · CHECKING · CONNECTED · PERMISSION_MISSING · BILLING_DISABLED · REGION_UNSUPPORTED · INVALID_CREDENTIAL · UNKNOWN_ERROR`.

### 4.10 Preview — `com.example.dvely.preview.presentation` (8개 논리 엔드포인트, 프록시가 경로 패턴 2개를 가져 Swagger에는 9개로 집계)

| 메서드 | 경로 | 용도 | 인증 | 응답 |
|---|---|---|---|---|
| GET | `/api/v1/projects/{projectId}/preview-session` | **프로젝트의 현재 프리뷰 조회(진입 시 호출)** | Bearer | 200 `ProjectPreviewSession` / **204**(띄워진 프리뷰 없음) / 404(프로젝트 없음) |
| POST | `/api/v1/projects/{projectId}/preview-session` | **프리뷰 띄우기(버튼)** — preview 브랜치 현재 상태를 clone→빌드→서빙 | Bearer | 200(이미 떠 있는 세션에 붙음) / **202**(준비 시작·진행 중) / 409(저장소 미연결, 또는 `?force=true` 인데 작업이 쓰는 프리뷰가 있어 `PREVIEW_IN_USE`) / **503**(서버의 Docker 실행 환경 문제 — 재시도가 아니라 운영자 조치 필요) / 404 |
| GET | `/api/v1/previews/{sessionId}/{accessToken}/**` | Docker 프리뷰 컨테이너로 리버스 프록시(HTML/JS/CSS 등 원본 그대로) | URL 내장 토큰 + **소유권 쿠키** | 프리뷰 앱 응답 그대로(`@RawApiResponse`) + CSP `sandbox` 헤더. 세션 없음/토큰 불일치 404, **쿠키 없음/불일치 401** |
| GET | `/api/v1/preview-sessions` | **내 프리뷰 목록**(#651) — 살아 있는 것(ACTIVE·PROVISIONING)을 오래 안 본 순으로. 상한(`PREVIEW_LIMIT_EXCEEDED`)에 걸렸을 때 무엇을 닫을지 고르는 화면용 | Bearer · PAT(READ) | `{ maxLivePreviews, items[{ sessionId, status, projectId, projectName, taskId, taskStatus, closable, closeBlockedReason, lastAccessedAt, expiresAt, createdAt }] }` — 아래 "내 프리뷰 목록" |
| POST | `/api/v1/preview-sessions/{sessionId}/access` | **프리뷰 열람 권한 발급(iframe 표시 전 필수)** | Bearer | `{ sessionId, previewUrl, expiresAt }` + 소유권 쿠키(`Set-Cookie`). 404(없음/타 유저), 409(종료·준비 중) |
| DELETE | `/api/v1/preview-sessions/{sessionId}` | 세션 종료 + 컨테이너 정리 | Bearer | 204(404: 없음/타 유저 소유). **409 `PREVIEW_IN_USE`**: 진행 중이거나 결정(결과 승인 등)을 기다리는 작업의 프리뷰라 닫지 않음 — 아래 "프리뷰 닫기" |
| GET | `/api/v1/preview-sessions/{sessionId}/status` | 컨테이너 실행 여부·리소스 사용량 조회(p95 ~1.5초 — 폴링은 5초 이상 권장) | Bearer | `{ sessionId, projectId, taskId, sessionStatus(ACTIVE\|PROVISIONING\|CLOSED\|EXPIRED\|FAILED), containerRunning, oomKilled, exitCode, startedAt, expiresAt, resources{ memoryUsageBytes, memoryLimitBytes, memoryUsagePercent, cpuPercent } }`(resources는 미실행/조회 3초 초과 시 null) |
| GET | `/api/v1/preview-sessions/{sessionId}/logs` | 컨테이너 stdout/stderr 텍스트 조회(영속화 안 됨) | Bearer | `{ sessionId, containerRunning, logText }`(query: `tail`(기본 200, [1,2000] 클램프), `sinceSeconds`) |

**내 프리뷰 목록(#651).** `GET /api/v1/preview-sessions` 는 내 살아 있는 프리뷰를 오래 안 본 순(상한 회수가 고르는 순서)으로 줍니다. 화면을 열 때와 429 `PREVIEW_LIMIT_EXCEEDED` 를 받았을 때 부르고, 폴링한다면 10초 이상 간격으로 합니다.
- `maxLivePreviews` 는 사용자 상한입니다(서버 전체 수는 내려가지 않습니다). `items.length` 와 비교해 "3개 중 3개" 처럼 보여 주면 됩니다
- `taskId` 가 null 이면 작업 없이 띄운 프로젝트 프리뷰, `taskStatus` 는 프로젝트 프리뷰이거나 작업 기록이 없으면 null 입니다. `projectName` 은 프로젝트를 찾지 못하면 null 이지만 항목은 그대로 있습니다(닫을 수 있어야 하므로)
- `closable` 은 `DELETE /preview-sessions/{id}` 와 **같은 규칙**입니다. 버튼 잠금에 그대로 쓰세요. 닫을 수 없으면 `closeBlockedReason` 이 작업 상태 이름(`WAITING_RESULT_APPROVAL` → "결과 승인을 먼저 결정해 주세요", 그 밖 → "작업이 끝나거나 취소한 뒤")이거나, 준비 중이면 `PROVISIONING` 입니다
- `taskStatus` 가 `FAILED` 면 닫을 수 있지만, 그 작업의 재시도가 처음부터 시작된다고 경고해 주세요
- 열 주소는 없습니다. 열려면 `POST /preview-sessions/{id}/access`. 서버가 Docker 를 조회하지 않으므로 컨테이너가 막 사라진 항목이 잠깐 보일 수 있고, 닫아도 해가 없습니다

**프리뷰 닫기(#650).** 작업 프리뷰의 작업물은 컨테이너 안에만 있어서, 서버가 작업 상태를 보고 닫을지 정합니다. 끝난 작업(`DONE`·`CANCELLED`)·실패한 작업(`FAILED`)·프로젝트 프리뷰는 닫히고, 그 밖의 상태(진행 중, 승인·입력·결과 승인 대기)는 **409 `PREVIEW_IN_USE`** 입니다. 실패한 작업의 프리뷰를 닫으면 그 작업의 재시도가 처음부터 시작되니, 닫기 전에 경고하는 것이 좋습니다. FE 에서 버튼을 미리 잠가도(Dvely_FE#184) 상태 조회 주기만큼 늦을 수 있으므로 409 를 받을 자리를 남겨 두세요.

```json
// 409
{ "status": 409, "code": "PREVIEW_IN_USE",
  "message": "진행 중이거나 결정을 기다리는 작업이 쓰는 프리뷰라 닫을 수 없습니다. 결과 승인을 먼저 결정해 주세요.",
  "data": { "blocked": [ { "sessionId": "…", "projectId": 12, "taskId": "…", "taskStatus": "WAITING_RESULT_APPROVAL" } ] } }
```

`ProjectPreviewSession` = `{ sessionId, projectId, taskId, status(ACTIVE|PROVISIONING|FAILED), expiresAt, failureReason }`
— `taskId`가 `null`이면 프로젝트 단위로 띄운 "현재 상태" 프리뷰, 값이 있으면 그 Agent 작업이 만든 프리뷰입니다.

> **프리뷰 주소는 이 응답에 없습니다(#392 완료).** 예전에는 `previewUrl`이 있었는데, 이름이 `access` 응답의 것과 같아서 읽는 쪽이 계약도 같다고 가정했습니다. 이 값은 회전과 함께 갱신되므로 **낡지는 않았지만 쿠키 없이는 열리지 않았습니다** — 문서 탐색에는 접근 쿠키가 필요하고(#77 G2) 그것은 `access` 호출만 발급합니다. 그래서 실패가 404가 아니라 **401**로 났습니다.
>
> 게다가 **dev 에서 시험하면 반드시 통과했습니다.** `require-access-cookie`가 dev 는 `false`, 운영은 `true`라서, dev 에서 iframe 에 넣으면 열리고 **운영에서만 401**이었습니다.
>
> 지금 볼 수 있는지는 `status`가 말하고, 열 주소는 `access`가 줍니다.

#### 프리뷰가 만들어지는 두 경로

1. **작업 결과 프리뷰**(기존): Agent CODE 스텝이 내부적으로 생성합니다. 별도 생성 API는 없고, 세션 식별자는 `GET /api/v1/agent/tasks/{taskId}` 응답에서 얻습니다.

   **이 응답은 프리뷰 주소를 주지 않습니다(#392 완료).** 대신 `previewCreated`(boolean)가 있습니다 — 프리뷰가 만들어졌는지만 말합니다. iframe에 넣을 주소는 **항상 `access` 응답의 것**입니다(아래 4번 예시).

   예전에는 여기에 `previewUrl`이 있었고 **실제로 사고를 냈습니다**(2026-09-25). `POST /preview-sessions/{sessionId}/access`가 accessToken을 회전시키므로(G4, #77), 사용자가 프리뷰를 한 번 열면 그 이전에 받은 주소는 즉시 404입니다. 승인 메시지에 박혀 있던 그 주소를 눌러 404가 났고 — 대화 이력은 남으므로 **영구히 죽은 링크**였습니다. 먼저 메시지에서 주소를 뺐고(#391), 이제 응답에서도 뺐습니다.

   `previewCreated`는 **폴링을 멈출 신호**로 쓰기에 맞습니다. 판단에 주소가 필요하지 않고, 주소를 들고 가면 회전 뒤 404를 잡습니다. 공백 문자열은 서버가 `false`로 접어 주므로 `.trim()`이 필요 없습니다.

   이름이 `previewReady`가 아니라 `previewCreated`인 것에 이유가 있습니다. 근거가 되는 컬럼(`agent_run.preview_url`)은 **프리뷰가 회수돼도 지워지지 않으므로**, `true`가 "지금 볼 수 있다"를 뜻하지 않습니다. 지금 상태는 `GET /projects/{projectId}/preview-session`의 `status`가 말합니다.
2. **현재 상태 프리뷰**(신규): 작업 지시 없이 `POST /api/v1/projects/{id}/preview-session`으로 띄웁니다. `preview` 브랜치를 그대로 clone → (build 스크립트가 있으면) 빌드 → 서빙하므로, 저장소를 막 연결한 직후에도 배포 전에 현재 화면을 볼 수 있습니다.

두 종류 모두 같은 게이트웨이로 서빙되고 같은 TTL(기본 30분, `qeploy.preview.ttl`)로 회수되며, 프리뷰를 보는 동안에는 접근할 때마다 만료가 연장됩니다.

`previewUrl`의 오리진은 서버 설정(`qeploy.preview.gateway-base-url`, 운영은 `https://qeploy.com`)에서 옵니다 — 받은 주소를 그대로 열면 되고, FE에서 직접 조립하지 마세요.

**프리뷰 문서는 격리된 컨텍스트에서 실행됩니다.** 게이트웨이가 모든 프록시 응답에 `Content-Security-Policy: sandbox allow-scripts allow-forms allow-popups allow-modals; frame-ancestors 'self'`를 붙입니다(Issue #102). 프리뷰 URL이 서비스와 같은 오리진이라 격리가 없으면 프리뷰로 서빙되는 코드가 부모 창의 `localStorage`(서비스 JWT)에 접근할 수 있기 때문입니다. FE 입장에서 달라지는 점은 두 가지입니다.

- iframe에 `sandbox` 속성을 따로 걸 필요가 없습니다(걸어도 무해합니다).
- 프리뷰 **앱 자신의** `localStorage`·쿠키는 동작하지 않습니다(불투명 오리진). 미리보기 대상 앱이 로그인 상태 저장 같은 기능을 쓰면 그 부분만 보이지 않습니다.

#### 프리뷰를 열기 전에 반드시 권한을 발급받으세요 (Issue #77)

게이트웨이는 URL만으로 열리지 않습니다. `POST /api/v1/preview-sessions/{sessionId}/access`를 먼저 호출해 소유권 쿠키를 받아야 하며, 쿠키 없이 프리뷰 URL을 열면 **401**입니다.

```ts
// iframe 을 띄우기 직전 1회. axios 는 이미 withCredentials: true 이므로 쿠키는 자동 저장됩니다.
const { previewUrl } = await postPreviewAccess(sessionId);
setIframeSrc(previewUrl);   // ← 반드시 이 응답의 previewUrl 을 사용
```

- **이 호출은 accessToken을 회전시킵니다.** 응답의 `previewUrl`이 **유일하게 유효한 주소**이고, 이전에 이 엔드포인트에서 받은 주소는 즉시 404가 됩니다. (예전에는 작업 응답과 세션 응답도 같은 이름의 주소를 줬고 그것이 함정이었습니다 — #392 로 둘 다 제거했습니다.) 채팅 기록·브라우저 히스토리로 흘러나간 예전 주소를 닫기 위한 동작입니다.
- 쿠키는 `HttpOnly`이며 `Path=/api/v1/previews/{sessionId}/`로 좁혀져 있어 FE가 값을 다룰 일은 없습니다. 새 탭으로 열어도 같은 브라우저이므로 그대로 동작합니다.
- 프리뷰를 다시 열거나 새로고침할 때마다 이 호출을 앞에 두면 됩니다(비용이 낮고, 만료 걱정도 사라집니다).
- 401을 받으면 권한이 만료·회전된 것이므로 다시 발급받아 `previewUrl`을 갱신하세요.

**FE 권장 흐름**

```
① 프로젝트 진입
   GET /api/v1/projects/{id}/preview-session
     → 200 status=ACTIVE       : previewUrl을 iframe/새 탭으로 바로 표시
     → 200 status=PROVISIONING : 준비 중 표시 후 ③으로 폴링
     → 200 status=FAILED       : failureReason 표시 + "다시 시도" 버튼(②)
     → 204                     : "프리뷰 띄우기" 버튼 표시(②)

② 버튼 클릭
   POST /api/v1/projects/{id}/preview-session
     → 200 : 이미 떠 있던 세션에 붙음 — previewUrl 즉시 사용
     → 202 : 준비 시작(status=PROVISIONING, previewUrl=null) → ③
     → 409 : GitHub 저장소 미연결 — 저장소 연결 화면으로 유도

③ 폴링(5초 이상 권장)
   GET /api/v1/projects/{id}/preview-session  (또는 /preview-sessions/{sessionId}/status)
     → status=ACTIVE 가 되면 ④로

④ 표시 직전 권한 발급 (필수)
   POST /api/v1/preview-sessions/{sessionId}/access
     → 응답의 previewUrl 을 iframe src 로 사용(쿠키는 브라우저가 자동 보관)
```

세션 행은 남아 있는데 컨테이너만 사라진 경우(데몬 재시작 등), 조회 API가 그 세션을 정리하고 204로 응답합니다 — 죽은 URL이 iframe에 걸리는 일은 없습니다. 요청이 겹쳐도(버튼 더블클릭) 프로젝트당 컨테이너는 하나만 남습니다.

컨테이너는 살아 있는데 그 안의 앱만 죽은 경우 게이트웨이는 502 를 주고, 일시 실패가 아니면 세션을 정리해 다음 조회가 204 가 됩니다. **단, 작업이 끝나지 않은(`DONE`·`CANCELLED` 가 아닌) 작업 세션은 정리하지 않습니다(#678).** 작업물이 그 컨테이너에만 있어서입니다(결과 승인을 기다리는 작업이면 승인·거절이 그 작업물을 씁니다). 이 동안 iframe 은 계속 502 를 받습니다. 작업이 끝나면 다음 요청에서 정리됩니다.

### 4.11 Webhook — `com.example.dvely.webhook.presentation` (1)

| 메서드 | 경로 | 용도 |
|---|---|---|
| POST | `/api/v1/webhook/github` | GitHub App webhook 수신 전용(**FE에서 호출하지 않음**). `X-Hub-Signature-256` HMAC 서명 검증 후 push/pull_request/installation 이벤트 처리 |

### 4.13 ApiToken — `com.example.dvely.apitoken.presentation` (3)

에이전트·CLI 용 개인 액세스 토큰(PAT). 브라우저 JWT 는 1시간이라 헤드리스 클라이언트가 쓸 수 없어 이 토큰을 쓴다. `Authorization: Bearer qp_...` 형태로 기존 API 를 그대로 호출한다.

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/v1/api-tokens` | 본인이 발급한 토큰 목록(평문 없음) |
| POST | `/api/v1/api-tokens` | 발급. **평문은 이 응답에서만 한 번** |
| DELETE | `/api/v1/api-tokens/{apiTokenId}` | 폐기. 미발급 ID 면 404 |

```
POST /api/v1/api-tokens
{ "scope": "READ", "label": "내 노트북 Claude Code", "expiresInDays": 90 }
  → 201 { "token": "qp_...", "info": { "apiTokenId": 1, "tokenPrefix": "qp_a1b2c3d4", ... } }
```

**평문은 발급 응답에서만 볼 수 있다.** 서버는 해시만 보관하므로 재조회가 불가능하고, 잃어버리면 새로 발급해야 한다. 목록에는 `tokenPrefix`(앞 11자)만 나온다 — 어느 토큰인지 알아보기 위한 것이지 재노출이 아니다.

**스코프는 HTTP 메서드로 강제된다.** `READ` 토큰은 GET 만 가능하고 POST·PUT·PATCH·DELETE 는 **403**(`FORBIDDEN`)이다. 401 이 아닌 이유는 인증 자체는 성공했기 때문이며, 재인증하러 보낼 일이 아니다.

만료·폐기·미상 토큰은 전부 **401** 로 동일하게 응답한다(어느 쪽인지 구분해 알려주지 않는다).

**만료 한도는 스코프마다 다르다.**

| 스코프 | 기본 | 최대 |
|---|---|---|
| `READ` | 90일 | 365일 |
| `WRITE` | 30일 | 90일 |

`WRITE` 가 짧은 이유는 유출됐을 때 할 수 있는 일이 다르기 때문이다 — 배포하고 환경변수를 바꾸고 도메인을 붙인다. 범위를 벗어나면 **400** 이고 메시지에 스코프가 들어 있으니 그대로 보여주면 된다. 발급 UI 의 만료일 입력은 선택한 스코프에 따라 상한을 바꿔야 한다.

**`WRITE` 도 모든 쓰기가 아니다(#453).** PAT 로 통과하는 쓰기는 배포 생성·재시도, 환경변수 추가·수정, 도메인 추가, 내 기기 공유 만들기·끝내기, 짚기 피드백 고침 표시 여덟 개뿐이고, 승인·토큰 발급/폐기·AI 키·클라우드 연결·회원 탈퇴·삭제 등 나머지는 403 이다. 브라우저 로그인(JWT)은 영향이 없다. 발급 UI 에서 `WRITE` 를 설명할 때 "모든 작업" 처럼 쓰지 말 것.

### 4.14 DeviceShare — `com.example.dvely.deviceshare.presentation` (3 + 짚기 피드백 7)

내 기기 프리뷰 공유(#652·#656·#662). 내 기기의 앱 화면을 링크로 공유하고, 보는 사람이 조작권을 받아 제어한다. CLI(`qeploy share web <url>`, `share android`, `share ios`)가 만들고 뷰어 페이지도 서버가 공유 오리진(`<토큰>.share.qeploy.com/__qeploy/view`)에서 내보낸다. **FE 는 지금 링크 목록·끝내기 화면만 붙이면 된다**(Dvely_FE 별도 이슈).

| 메서드 | 경로 | 용도 |
|---|---|---|
| POST | `/api/v1/device-shares` | 공유 만들기 `{kind, targetLabel, ttlMinutes?}`(kind 는 `"WEB"`·`"ANDROID"`·`"IOS"`) → `201 {shareId, viewUrl, controlUrl, tunnelUrl, expiresAt}`. 평문은 이 응답에만 |
| GET | `/api/v1/device-shares` | 내 공유 최근 50개 `{shareId, kind, targetLabel, tokenPrefix, status, deviceConnected, viewers, expiresAt, revokedAt, lastViewedAt, createdAt}` |
| DELETE | `/api/v1/device-shares/{shareId}` | 끝내기 → `204`. 연결된 기기·보는 사람이 바로 끊긴다 |

- `status` 는 `ACTIVE`·`EXPIRED`·`REVOKED`. 사용자당 살아 있는 링크 5개, 넘으면 `429 DEVICE_SHARE_LIMIT_EXCEEDED`(메시지 그대로 표시).
- `kind` 는 `WEB`(웹 앱, `targetLabel` 은 주소)·`ANDROID`(에뮬레이터, `targetLabel` 은 `<기기 이름> · <패키지>`)·`IOS`(시뮬레이터, `<시뮬레이터 이름> · <번들 ID>`). 목록에서 종류별 아이콘 정도로 나누면 된다.
- `controlUrl` 은 주인 전용(열면 바로 조작). 화면에 보여 줄 때도 "남에게 주지 마세요" 를 붙인다. 목록 응답에는 링크가 다시 나오지 않는다(해시만 저장).

#### 짚기 피드백 (#681, Dvely_FE #210)

보는 사람이 공유 화면의 한 지점을 짚어 남긴 피드백. 짚기·보내기·확인은 서버의 뷰어 페이지가 한다. **FE 는 주인 쪽 목록·상세·받기/무시·고침 표시·프롬프트 복사를 붙인다.** 모양은 `api.md` §20.6.

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/v1/device-shares/{shareId}/feedback` | 공유 하나의 피드백 최근 100개 `[{feedbackId, shareId, kind, status, authorRole, authorName, screenLabel, label, component, body, createdAt, updatedAt}]` |
| GET | `/api/v1/device-share-feedback?status=NEW,ACCEPTED&limit=20` | 내 모든 공유의 피드백(기본 `ACCEPTED`, 최대 50) |
| GET | `/api/v1/device-share-feedback/{feedbackId}` | 상세 `{feedback, element, notes, hasCrop, hasScreen}` |
| GET | `/api/v1/device-share-feedback/{feedbackId}/prompt` | `{markdown}` — "프롬프트로 복사" 는 이 값을 그대로 복사한다 |
| GET | `/api/v1/device-share-feedback/{feedbackId}/image?kind=crop` | `image/jpeg` 바이트(envelope 없음). 인증 헤더가 필요해 `<img src>` 로는 안 된다 — `fetch` → blob URL. `kind=screen` 은 화면 전체. 없으면 404 |
| PATCH | `/api/v1/device-share-feedback/{feedbackId}` | `{status: "ACCEPTED" \| "DISMISSED" \| "CONFIRMED"}` → 상세 |
| POST | `/api/v1/device-share-feedback/{feedbackId}/fixed` | `{note?}`(300자) → 상세. 고쳤다고 표시, 메모는 짚은 사람에게 보인다 |

- `status`: `NEW`(받기 전, 강조) · `ACCEPTED`(받음) · `DISMISSED`(무시함) · `FIXED`(고침) · `CONFIRMED`(확인됨). 버튼은 `NEW` → 받기·무시, `DISMISSED` → 받기, `ACCEPTED` → 고침 표시·무시, `FIXED` → 확인·다시 받기(`ACCEPTED`).
- **받기 전 글은 에이전트에게 나가지 않는다.** 받기를 누르는 것이 "이 글을 에이전트에게 넘겨도 된다" 는 뜻이라고 화면에 적는다. `body` 는 손님이 쓴 글이라 텍스트로만 그린다.
- `label`(`<button> "저장"`)이 `null` 이면 "요소를 찾지 못함 — 짚은 위치와 이미지만" 으로 보인다.
- **`label` 은 손님이 고른 범위의 이름이다**(#694). 범위를 넓혀 골랐으면 `컴포넌트 ProfileForm`·`폼 #profile`, 화면 전체면 `화면 전체` 다. `image?kind=crop` 도 그 범위의 그림이다(화면 전체면 화면). 그대로 보이면 된다. 상세 `element` 의 `scopes`·`scope` 로 "처음 짚은 것" 을 함께 보일 수 있다(`scopes[0]` 이 처음 짚은 요소). 끌어서 고른 영역이면 `label` 이 `영역 · 요소 3개`·`빈 자리` 이고 `scopes[0].kind` 가 `region`, 상세 `element.members`(영역 안 요소)·`element.near`(빈 자리 둘레)가 있다.
- **여러 곳(#694 PR-5)**: 손님이 ①②… 여러 곳을 짚어 보낼 수 있다. 목록·상세의 `label` 은 "① 컴포넌트 ProfileForm 외 1곳" 이다. 상세 `marks: [{n, label, hasCrop}]` 로 곳마다 이름을 보이고, 그림은 `image?kind=crop&mark=n`(n=1 은 지금 `crop` 과 같다). `hasAnnotated` 면 `image?kind=annotated` 가 곳마다 테두리와 번호를 그린 화면이다 — 자세히 화면에서 이것을 먼저 보이면 번호와 위치가 한눈에 맞는다. 한 곳이면 `marks` 가 하나라 지금 화면 그대로 두면 된다.
- 409 `DEVICE_SHARE_FEEDBACK_INVALID_TRANSITION`: 그 사이 다른 곳(기기 터미널·에이전트)에서 상태가 바뀌었다. 목록을 다시 읽는다.
- 살아 있는 공유가 있으면 지금처럼 10초마다 다시 읽으면 된다(새 피드백·에이전트의 고침 표시가 반영된다).

### 4.12 AiCredential — `com.example.dvely.aiaccount.presentation` (3)

사용자 본인 AI API 키(BYOK) 관리. 등록한 키로 `CLAUDE_CODE` · `CODEX` 코딩 에이전트가 실행되고, 사용량은 사용자 계정으로 직접 청구된다.

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/v1/ai-credentials` | 본인이 등록한 키 목록. 소유자는 토큰에서만 오므로 남의 키를 조회할 경로가 없다 |
| PUT | `/api/v1/ai-credentials/{provider}` | 등록/교체. 벤더당 키 하나라 등록과 교체가 같은 동작이다 |
| DELETE | `/api/v1/ai-credentials/{provider}` | 삭제. 미등록이면 404 |

**`{provider}` 는 벤더만 받는다** — `ANTHROPIC` · `OPENAI` · `GLM`. `CLAUDE_CODE` 는 Anthropic 키를, `CODEX` 는 OpenAI 키를 쓰므로 실행 모드로는 등록할 수 없고 400 이 온다. 사용자는 벤더당 키를 한 번만 넣으면 된다.

**평문 키는 어떤 응답에도 없다.** `maskedApiKey` 는 앞 6자만 남긴다(`sk-ant****`) — 어느 키를 넣었는지 알아보되 꼬리(실제 엔트로피)는 노출하지 않는다.

```
PUT /api/v1/ai-credentials/ANTHROPIC
{ "apiKey": "sk-ant-api03-...", "label": "개인 계정" }
  → 200 { "aiProviderCredentialId": 1, "provider": "ANTHROPIC",
          "maskedApiKey": "sk-ant****", "label": "개인 계정", ... }
```

키를 등록하지 않은 채 AI 실행을 요청하면 `400 AI_CREDENTIAL_NOT_REGISTERED` 가 온다. 코딩 에이전트뿐 아니라 **벤더 제공자를 지정한 계획·채팅·코드 생성도 마찬가지**다(#364) — 서버가 운영자 키로 대신 채워주는 경로 자체가 없다(제공사 약관상 사용자를 대신한 결제·중개가 금지되고, 공개 운영에서는 로그인한 누구나 운영자에게 과금할 수 있는 구멍이 된다). FE 는 이 코드를 받으면 키 등록 화면으로 보내면 된다.

키에 공백·제어문자가 있으면 400 이다. 컨테이너 환경변수로 그대로 주입되는 값이라, 개행이 섞여 붙여넣어진 키를 조용히 받지 않는다.

**코딩 에이전트 기본 스킬(#725)** — `com.example.dvely.agentskill.presentation` (2). 등록한 키로 도는 `CLAUDE_CODE` · `CODEX` 에 기본으로 붙는 스킬과 그 스위치다. 기본은 켜짐이고, 끄면 다음 실행부터 아무것도 붙지 않는다. 응답은 다른 API 와 같은 envelope 다(`data` 안, `ai-providers` 와 같은 방식). 자세한 계약은 `api.md` §9.7.

| 메서드 | 경로 | 용도 |
|---|---|---|
| GET | `/api/v1/agent/skills` | `data: {enabled, appliesTo, skills[{name, summary, source, sourceUrl, license}]}`. 한 번도 바꾸지 않았으면 `enabled: true` |
| PUT | `/api/v1/agent/skills` | `{"enabled": false}` → `data` 에 같은 모양으로 바뀐 값. `enabled` 가 없으면 400. PAT 로는 못 바꾼다(403) |

`skills` 는 꺼져 있어도 같은 목록이 온다(켜면 무엇이 붙는지 보여 주는 용도). `sourceUrl` 은 Qeploy 가 쓴 스킬이면 `null` 이다.

---

## 5. 핵심 플로우 예시

아래 예시는 실제 DTO 필드명과 일치합니다(테스트/문서 목적의 예시 값 사용). 모든 요청에 `Authorization: Bearer {accessToken}` 헤더가 필요합니다(명시 생략).

### 5.1 프로젝트 생성 → 첫 요청 → 승인 → agent task 폴링 → preview

```
① POST /api/v1/projects
{ "name": "my-landing", "startMode": "blank", "templateType": null, "draftMode": "fast" }

→ 202
{ "status": 202, "code": "SUCCESS", "message": "요청이 접수되었습니다", "data": {
    "projectId": 12, "name": "my-landing", "status": "DRAFT"
} }
```
**프로젝트 생성은 코드 생성을 시작하지 않습니다.** 프로젝트 행만 만들어지고, Agent task는 사용자가 대화로 첫 요청을 보낼 때 제출됩니다(②). `startMode`/`templateType`은 프로젝트에 저장되지만 현재 이 값을 실제로 적용하는 코드 생성 경로는 없습니다.

> **`templateType`은 빌드 프레임워크가 아닙니다.** 사용자가 고른 **콘텐츠 템플릿**(랜딩·포트폴리오 등)을 담는 자리이고, 여기에 `nextjs`·`vite` 같은 프레임워크 이름을 넣지 마세요.
>
> 배포 워크플로의 publish 디렉터리는 **저장소에서 자동 감지한 프레임워크만으로** 결정됩니다(감지 실패 시 `./dist`). 예전에는 감지가 실패하면 `templateType`으로 폴백했는데, 어휘가 맞지 않아 `landing` 같은 값이 들어오면 publish 디렉터리를 잘못 골라 **배포는 성공하는데 산출물만 비는** 상태가 될 수 있었습니다. 그래서 그 폴백을 제거했습니다.

> 이전에는 이 응답에 `taskId` / `taskStatus` / `approvalIds`가 있었고 생성 시점에 초기 코드 생성 task가 제출됐습니다. 그 task는 `conversationId` 없이 제출돼 안내 메시지가 채팅에 남지 않았고, 결과적으로 **아무도 볼 수 없는 승인 뒤에서 한 번도 실행되지 않은 채** `WAITING_APPROVAL`로 쌓이기만 했습니다. 세 필드는 응답에서 제거됐습니다.

```
② POST /api/v1/conversations/{conversationId}/messages
{ "content": "간단한 랜딩 페이지를 만들어줘" }
→ 201  { "data": { "messageId": 3001, "taskId": "a1b2c3d4e5f6", ... } }

   대화가 없으면 먼저 POST /api/v1/projects/12/conversations 로 만듭니다.
   승인이 필요한 계획이면 taskId가 WAITING_APPROVAL로 시작하고,
   승인 ID는 GET /api/v1/agent/tasks/{taskId}의 pendingApprovalId(§4.5)로 얻습니다.

③ POST /api/v1/approvals/34/approve
→ { "approvalId": 34, "status": "APPROVED", ... }
   (내부적으로 taskId=a1b2c3d4e5f6이 QUEUED로 전환되어 worker가 실행 시작)

④ GET /api/v1/agent/tasks/a1b2c3d4e5f6   (수 초 간격 폴링)
→ status: QUEUED → RUNNING → DONE
   DONE 시: { "status": "DONE", "previewUrl": "https://qeploy.com/api/v1/previews/101/abcdef.../", "summary": "..." }
```

```
⑤ (선택) previewUrl을 iframe/새 탭으로 열어 결과 확인
⑥ (선택) 실제 GitHub 배포를 하려면 저장소를 먼저 연결:
   POST /api/v1/projects/12/repository
   { "repositoryMode": "create", "repositoryName": "my-landing-repo", "repositoryVisibility": "PRIVATE" }
```

CODE 단계는 GitHub 저장소 연결과 무관하게 동작합니다(Docker 프리뷰 컨테이너 기반) — 저장소 연결은 실제 배포(§5.4)를 위해서만 필요합니다.

### 5.2 Chat 메시지 → taskId 폴링

```
① POST /api/v1/conversations/101/messages
{ "content": "랜딩 페이지에 FAQ 섹션을 추가해줘" }

→ 201
{ "data": {
    "messageId": 3001, "conversationId": 101, "role": "user",
    "content": "랜딩 페이지에 FAQ 섹션을 추가해줘", "tokenCount": 0,
    "createdAt": "2026-07-18T10:00:00", "taskId": "b2c3d4e5f6a1"
} }
```
`taskId`가 `null`이면 Decision Agent 판단에 실패한 것(메시지 자체는 저장됨) — 이 경우 재요청을 안내하세요.

```
② GET /api/v1/agent/tasks/b2c3d4e5f6a1  (§3.6 폴링 또는 SSE)
→ DONE 시 summary/previewUrl 확인
```
프로젝트에 저장소가 연결(BOUND)되어 있고 `resultApprovalRequired` 정책(기본 `true`)이 켜져 있으면, CODE 작업 완료 시 바로 `DONE`이 아니라 `WAITING_RESULT_APPROVAL`을 먼저 거칩니다. 저장소가 아직 연결되지 않았다면 같은 자리에서 대신 저장소 연결 승인이 발동합니다 — 두 흐름 모두 §5.3을 참고하세요.

### 5.3 CODE 실행 후 2단계 게이트 — 결과 승인(RESULT) / 저장소 연결 승인(REPOSITORY_BINDING)

§3.5②에서 설명한 2단계 게이트의 실제 호출 예시입니다. 전제: 프로젝트(예: §5.1 ⑤에서 저장소를 연결한 프로젝트 12)에 저장소가 BOUND 상태이고, `resultApprovalRequired` 정책이 `true`(기본값)입니다.

```
① POST /api/v1/conversations/101/messages
{ "content": "버튼 색을 파란색으로 바꿔줘" }

→ 201 { "data": { "messageId": 3010, "conversationId": 101, "role": "user", ..., "taskId": "e5f6a1b2c3d4" } }

② GET /api/v1/agent/tasks/e5f6a1b2c3d4   (§3.6 폴링)
→ status: QUEUED → RUNNING → WAITING_RESULT_APPROVAL
{ "taskId": "e5f6a1b2c3d4", "status": "WAITING_RESULT_APPROVAL",
  "previewUrl": "https://qeploy.com/api/v1/previews/205/token.../", "summary": "버튼 색을 파란색으로 변경",
  "retryable": false, "pendingApprovalId": 52 }
```
`WAITING_RESULT_APPROVAL`은 plan의 마지막 CODE step이 끝나 변경 사항이 이미 `preview` 브랜치에 push된 뒤 진입하는 상태입니다(컨테이너가 이후 만료돼도 반영 여부와 무관). 이 시점 `pendingApprovalId`(52)가 새로 생성된 RESULT 승인의 ID입니다 — `WAITING_RESULT_APPROVAL` 상태에서는 PENDING 승인이 정확히 이 1건뿐이므로 항상 신뢰할 수 있습니다.

```
③ (선택) previewUrl로 결과 확인 + GET /api/v1/changes/{changeId}/diff 로 변경 diff 확인
   (changeId는 GET /api/v1/projects/12/changes 목록에서 taskId=e5f6a1b2c3d4로 매칭)
```

```
④-A 승인: POST /api/v1/approvals/52/approve
→ { "approvalId": 52, "type": "RESULT", "status": "APPROVED", "decidedAt": "..." }
   (내부적으로 preview→main PR 생성+merge, 해당 Change.status=MERGED,
    잔여 step이 있으면 task는 QUEUED로 재개, 없으면 바로 DONE)

④-B 거절: POST /api/v1/approvals/52/reject
→ { "approvalId": 52, "type": "RESULT", "status": "REJECTED", "decidedAt": "..." }
   (main에는 반영되지 않음 — 변경은 preview 브랜치에 그대로 남고, 해당 Change.status=REJECTED, task=CANCELLED)
```

```
⑤ (승인 시) GET /api/v1/agent/tasks/e5f6a1b2c3d4  (폴링 계속)
→ 잔여 step 없으면 바로 DONE. DEPLOY step이 남아 있으면 QUEUED → RUNNING → DONE
   (재개된 DEPLOY step은 merge를 다시 하지 않고, 이미 반영된 main을 그대로 공개만 합니다)

⑥ GET /api/v1/changes/{changeId}
→ { "status": "MERGED", "approvalId": 52, "prNumber": 12, "mergeCommitSha": "abcd123...", "mergedAt": "..." }
```

거절된 변경은 삭제되지 않고 preview 브랜치에 누적됩니다 — 같은 대화에서 이어서 요청하면 그 위에서 작업이 계속되고, 다음 결과 승인은 (과거 거절분을 포함한) 그 시점 preview 브랜치 전체 상태를 기준으로 main에 반영됩니다. `resultApprovalRequired=false`로 끄면 이 게이트 없이 CODE 완료 시 바로 `DONE`으로 진행하고(현행 유지), 실제 GitHub 반영은 배포(`POST /projects/{id}/deployments`, §5.4) 시점에 이루어집니다.

**저장소 미연결(NOT_BOUND) 프로젝트 — 저장소 연결 승인(§3.5③)**

프로젝트에 아직 저장소가 없으면 위 RESULT 게이트 대신 이쪽이 발동합니다. 반영할 main이 없으니 묻는 것도 "main에 반영할까?"가 아니라 "저장소를 만들어 연결할까?"입니다. 정책으로 끌 수 없으므로 이 상황에서는 항상 발동합니다.

```
② GET /api/v1/agent/tasks/e5f6a1b2c3d4
→ status: QUEUED → RUNNING → WAITING_RESULT_APPROVAL
{ "taskId": "e5f6a1b2c3d4", "status": "WAITING_RESULT_APPROVAL",
  "previewUrl": "https://qeploy.com/api/v1/previews/205/token.../", "pendingApprovalId": 53 }

③ GET /api/v1/approvals/53
→ { "approvalId": 53, "type": "REPOSITORY_BINDING", "status": "PENDING",
    "summary": "[저장소 연결] my-project" }
```
`type`으로 두 게이트를 구분하세요 — `status`만 보면 RESULT 승인과 똑같습니다. `summary`의 `my-project`가 기본 저장소 이름 후보(프로젝트 이름을 소문자·하이픈으로 정규화한 값)이며, 같은 안내가 대화 메시지로도 전달됩니다.

```
④-A 승인(기본 이름 그대로): POST /api/v1/approvals/53/approve
   (본문 없음)

④-A' 승인(이름 지정): POST /api/v1/approvals/53/approve
{ "repositoryName": "apgujeong-hyundai" }

→ { "approvalId": 53, "type": "REPOSITORY_BINDING", "status": "APPROVED", "decidedAt": "..." }
   (저장소 생성·연결 후 작업물을 preview 브랜치에 push, task는 QUEUED로 재개)

④-B 거절: POST /api/v1/approvals/53/reject
→ { "approvalId": 53, "type": "REPOSITORY_BINDING", "status": "REJECTED", "decidedAt": "..." }
   (저장소를 만들지 않음. task는 취소되지 않고 그대로 재개되어 DONE으로 끝납니다 —
    이벤트 스트림에는 RESULT_APPROVED가 아니라 RESULT_DECLINED가 기록됩니다)
```

```
⑤ GET /api/v1/projects/{id}/settings/repository   (승인한 경우)
→ { "connected": true, "repositoryFullName": "octo/apgujeong-hyundai", "bindingStatus": "BOUND", ... }
```

거절해도 작업 자체는 성공으로 끝나지만, 작업물은 preview 컨테이너에만 남고 TTL(기본 30분) 만료와 함께 사라집니다. 나중에 연결하려면 프로젝트 설정의 저장소 연결(`POST /projects/{id}/repository`)이나 배포 요청을 쓰면 됩니다 — 다만 그 시점의 프리뷰 작업물은 복구되지 않습니다. 한편 승인 대기 중에 다른 경로로 저장소가 이미 연결된 경우, 승인해도 새 저장소를 만들지 않고 기존 연결을 그대로 사용합니다.

### 5.4 배포 → 실패 분석 → 재시도

```
① POST /api/v1/projects/12/deployments
{ "deployTargetType": "LATEST" }
→ 202 { "deploymentId": 501, "status": "PENDING", "pagesUrl": null, ... }

② GET /api/v1/deployments/501   (폴링)
→ status: PENDING → IN_PROGRESS(buildStatus: queued → in_progress → completed) → LIVE 또는 FAILED

③ (FAILED인 경우) POST /api/v1/deployments/501/failure-analysis
→ (룰 기반 분석, 로그 수집 시간만 소요) { "summary": "...", "suggestedFix": "...", "analysisSource": "RULE_BASED" }

④ 같은 분석 재조회: GET /api/v1/deployments/501/failure-analysis  (즉시 응답, 재분석 없음)

⑤ POST /api/v1/deployments/501/retry
→ 201 { "deploymentId": 502, "projectId": 12, "deployTargetType": "LATEST", "status": "PENDING", "pagesUrl": null, "createdAt": "..." }
   (501은 FAILED 상태 그대로 감사 목적으로 보존됨. 이후 GET /api/v1/deployments/502 로 새 이력을 계속 폴링.
    GET /api/v1/projects/12/deployments 로 이력 목록을 다시 조회하면 502 항목의 retriedFromHistoryId가 501을 가리킴)
```

### 5.5 Environment secret CRUD (마스킹)

```
① POST /api/v1/projects/12/environment-variables
{ "key": "STRIPE_SECRET_KEY", "value": "sk_live_...", "scope": "PRODUCTION", "secret": true }
→ 201 { "environmentVariableId": 7, "scope": "PRODUCTION", "key": "STRIPE_SECRET_KEY",
         "value": null, "secret": true, ... }   // value는 즉시 null

② GET /api/v1/projects/12/environment-variables?scope=PRODUCTION
→ [{ ..., "value": null, "secret": true, ... }]   // 목록에서도 절대 노출 안 됨

③ PATCH /api/v1/projects/12/environment-variables/7
{ "value": "sk_live_new..." }   // secret 생략 → 기존 true 유지
→ { ..., "value": null, "secret": true, ... }

④ GET /api/v1/projects/12/environment-variables/history
→ [{ "action": "UPDATED", "valueChanged": true, "secret": true, ... }]   // 값 자체는 없음, 변경 여부만

⑤ DELETE /api/v1/projects/12/environment-variables/7
→ 204
```

### 5.6 Infra configuration → 승인

```
① GET /api/v1/projects/12/settings/infrastructure
→ { "cloudConnectionId": null, ... }   // 아직 클라우드 연결 미선택

② PUT /api/v1/projects/12/settings/infrastructure
{ "cloudConnectionId": 3 }   // 3번 연결은 반드시 status=CONNECTED
→ { "cloudConnectionId": 3, "provider": "AWS", "status": "CONNECTED", ... }

③ GET /api/v1/projects/12/settings/infrastructure/configuration
→ { "configurable": true, "settings": null, "pendingChange": null }

④ PUT /api/v1/projects/12/settings/infrastructure/configuration
{ "deploymentArchitecture": "CONTAINER", "computeTier": "SMALL", "storageType": "OBJECT_STORAGE", "networkAccess": "PUBLIC" }
→ infraApprovalRequired=true(기본값)이면:
   { "configurable": true, "settings": null,
     "pendingChange": { "changeId": 9, "approvalId": 41, "action": "CREATED", ... } }
   → 즉시 반영되지 않음. 아래로 승인 필요:

⑤ POST /api/v1/approvals/41/approve
→ 승인 후 다시 GET configuration 하면 settings가 채워지고 pendingChange는 null

⑥ GET /api/v1/projects/12/settings/infrastructure/configuration/history
→ [{ changeId: 9, status: "APPLIED", ... }]
```

동일 값으로 다시 PUT하면 이력·승인 없이 현재 상태 그대로 반환(no-op)되고, 이미 대기 중인 변경이 있으면 409입니다(먼저 처리 필요).

`computeTier` 는 AWS 서버를 만들 때의 기본 사양입니다(#597). `POST /api/v1/projects/{id}/servers` 에서 `instanceType` 을 비우면 적용된 등급으로 띄웁니다.

| computeTier | 띄우는 EC2 |
|---|---|
| `MICRO` | `t3.micro` |
| `SMALL` | `t3.small` |
| `MEDIUM` | `t3.medium` |
| `LARGE` | `t3.large` |

- `instanceType` 을 직접 보내면 그 값이 등급보다 우선합니다.
- 인프라 설정이 없거나 웹 전용 서버(`webOnly=true`)면 `t3.micro` 입니다.
- 승인 대기 중인 설정 변경(`pendingChange`)은 쓰지 않습니다. 승인돼 `settings` 에 들어간 값만 씁니다.
- 승인 카드 요약에 사양과 출처가 같이 나옵니다. 예: `EC2 백엔드 서버 생성 (t3.large · 인프라 설정 LARGE, 과금)`. 출처는 `요청 지정` · `인프라 설정 <등급>` · `기본값` 중 하나입니다. 응답 필드는 바뀌지 않았습니다.

### 5.7 Cost-budget 조회/설정

```
① GET /api/v1/projects/12/settings/cost-budget
→ { "costAvailable": true, "provider": "AWS", "estimatedMonthlyCost": 26.15,
     "resourceCosts": [{ "resourceType": "COMPUTE", "description": "SERVER · SMALL (AWS)", "monthlyCost": 17.00 }, ...],
     "budget": null, "budgetStatus": "NO_BUDGET", "budgetUsagePercent": null }

② PUT /api/v1/projects/12/settings/cost-budget
{ "monthlyBudgetAmount": 50.00, "currency": "USD" }
→ { ..., "budget": { "monthlyBudgetAmount": 50.00, "currency": "USD", "updatedAt": "..." },
     "budgetStatus": "WITHIN_BUDGET", "budgetUsagePercent": 52.3 }

③ DELETE /api/v1/projects/12/settings/cost-budget
→ 204(예산 해제, 멱등)
```
`estimatedMonthlyCost`는 정적 가격표 기반 **가정 추정치**이며 실시간 클라우드 청구 금액이 아닙니다. 인프라 미구성/클라우드 미연결 상태여도 200과 `costAvailable=false`로 응답합니다(추정 필드는 null/빈 배열). AWS `SERVER` 의 `COMPUTE` 금액은 서버 생성이 쓰는 등급→인스턴스 표(위 5.6)와 같은 출처라, 등급을 바꾸면 추정과 실제로 뜨는 사양이 함께 바뀝니다. 실제 가격은 연결한 계정의 리전마다 다를 수 있습니다.
`budgetStatus`: `NO_BUDGET`(예산 미설정) · `WITHIN_BUDGET` · `OVER_BUDGET` · `NOT_EVALUABLE`(예산은 있지만 추정 불가 상태).

### 5.8 Cloud Ops (자연어 chat 경유 — INFRA_OPERATE)

인프라 운영(상태 확인/로그 조회/장애 분석/재시작)은 **전용 HTTP API가 없고 오직 Chat 자연어 요청**으로만 실행됩니다(Decision Agent가 `INFRA_OPERATE`로 분류).

```
① POST /api/v1/conversations/101/messages
{ "content": "지금 서버 상태 알려줘" }
→ 201 { "taskId": "c3d4e5f6a1b2", ... }

② GET /api/v1/agent/tasks/c3d4e5f6a1b2   (폴링)
→ DONE, summary: "배포: LIVE(v3) ... / Preview: 실행 중 ... / 클라우드 연결: AWS CONNECTED ...
   / 저장된 인프라 설정의 실 클라우드 리소스는 아직 프로비저닝되지 않았습니다."
```
`STATUS_CHECK`/`LOG_VIEW`/`FAILURE_ANALYSIS`는 읽기 전용이라 승인 없이 바로 실행됩니다. 서비스에 영향을 주는 `RESTART`(현재 지원되는 유일한 조작형 작업 — preview 컨테이너 한정)는 `infraApprovalRequired` 정책(기본 `true`)에 따라 일반 플로우와 동일하게 승인을 거칩니다:

```
① POST /api/v1/conversations/101/messages
{ "content": "preview 서버 재시작해줘" }
→ 201 { "taskId": "d4e5f6a1b2c3", ... }

② GET /api/v1/agent/tasks/d4e5f6a1b2c3
→ status: "WAITING_APPROVAL"  (Approval.type = "INFRA_OPERATION", summary에 "[서비스 영향]" 마커 포함)

③ POST /api/v1/approvals/{approvalId}/approve
④ GET /api/v1/agent/tasks/d4e5f6a1b2c3 → DONE, summary: "preview 서버를 재시작했습니다 ..."
```
리소스 스펙 변경(RESOURCE_SCALING)·오토스케일링·리소스 정리는 아직 실행이 지원되지 않아, 요청 시 승인 없이 즉시 "아직 지원하지 않음 + 대체 경로 안내"(예: §5.6의 인프라 설정 API로 유도)가 반환됩니다. 실 클라우드 서버 프로비저닝(BI-130)은 아직 구현되지 않았으므로, 모든 응답에 이 사실이 명시됩니다.

---

## 6. 참고

- 이 문서의 모든 필드명·상태값은 각 컨트롤러·DTO(`src/main/java/com/example/dvely/**/presentation/**`)와 일치합니다. 스키마가 바뀌면 이 문서도 함께 갱신해야 합니다.
- 통합 테스트/수동 시나리오는 **구** FE 저장소 `Dvely_FE_test` 의 `API_TEST_FLOW.md`(2026-07-19 이후 갱신 없음 — 지금의 정본은 `Dvely_FE` 다. 그 문서는 거기에만 있어 경로는 유지한다)(콘솔 기반 수동 QA 흐름)도 함께 참고하세요.
- Swagger UI 상단 Info 블록(SwaggerConfig)에도 이 문서의 §3(공통 규약) 요약이 markdown으로 포함되어 있습니다.
