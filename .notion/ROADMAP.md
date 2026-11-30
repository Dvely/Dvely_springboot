# Qeploy 단위(Unit) 파이프라인 로드맵

> 기준일: 2026-11-17 · 기준 커밋: e8ee1849(develop) · 코드 실측 기반

이 문서는 `danto/<도메인>` 단위 작업 파이프라인의 SSOT다. 우선순위, 진행 상태, 세션 인계 정보를 이 문서 하나로 관리한다.

새 세션은 `/resume` 직후 이 문서의 "1. 현재 상태"부터 확인한다. 세션을 마칠 때는 "1. 현재 상태"를 갱신한 뒤 `/save-session`을 실행한다.

---

## 1. 현재 상태

- 2026-11-30(저녁): **12/1 본선 준비를 마쳤다. 본선 시연 영상 v3.1(한 앱 "오늘의 커피"로 만들기 → 짚기 → 비교 → 저장소 → 서버·DB → AWS → 도메인 → 터미널 MCP·휴대폰 → push, 3분 52초)을 렌더했고, 녹화에서 찾은 프리뷰 감지 결함을 #733 으로 고쳤다.** develop 최신 **V79**, #733 은 마이그레이션 없음
  - **11/27~29 병합(본선 전 다듬기)**: #718(Claude Code 거절될 명령, #717) · #720(타임라인 문구, #719) · #722(변경 전후 비교·되돌리기, #721) · #724(build 없는 package.json 정적 루트, #723) · #726(코딩 에이전트 기본 스킬 + 끄기, **V79**, #725, `state.md` §4.89) · #728(비교 그림 웹 글꼴, #727) · #730(코딩 에이전트 결과도 build 스크립트가 있으면 프리뷰 전에 빌드, #729) · #732(빌드 컨테이너 null 사용자 — AWS 배포 빌드가 모두 막히던 것, #731 은 main 릴리스 때 닫힘). FE: #222(#221) · #224(비교, #223) · #227(#225) · #228(기본 스킬 화면, #226) · #232(새로고침한 대화의 서버·DB 생성 승인, #231) · #230(입력창 예시 칩 제거, #229, 11/30 병합)
  - **실제 배포 리허설(11/30)**: 시연 계정 GitHub cukity + AWS Academy(임시 자격은 로컬 전용 설정, 올리지 않음) + Cloudflare 로 저장소 → RDS → EC2(2분) → `cafe-menu.qeploy.com` 까지 실제로 했다. 그 과정에서 #731·FE #231 을 찾아 고쳤다. Academy 랩이 끝나 EC2 가 꺼졌으므로 `cafe-menu.qeploy.com` 은 화면만 GitHub Pages(cukity/cafe-menu `gh-pages`, a6fe552 빌드)로 돌렸다 — 주문 API 는 없다
  - **#733**(`state.md` §4.90): `PreviewRuntimeDetector` 가 프레임워크가 있어야만 NODE_SERVER 로 봐서, 에이전트가 쓴 `node:http` + `mysql2` 서버가 정적으로 떠 주문 API 가 죽었다. `start` 가 있고 프레임워크·DB 드라이버(dependencies)·`node <파일>` 실행 중 하나면 NODE_SERVER. 로컬 실측으로 프리뷰 주문 저장까지 확인
  - **녹화에서 본 남은 것(본선 뒤, 이슈 미작성)**: 서버가 RUNNING 이 돼도 대화에 알리는 메시지가 없다 · 도메인 연결 메시지가 VERIFYING/PENDING 에서 갱신되지 않는다 · 배포를 마쳐도 프로젝트 `deploy_status` 가 DRAFT 로 남는다
  - **다음**: #733 PR 병합(사용자 승인). 12/1 본선. 그 뒤 위 세 가지 이슈화, develop → main 릴리스(#731 닫힘), dependabot·라이선스(특허 출원 뒤). A1 자리(재시도 계속)

- 2026-11-26(새벽): **프리뷰 짚기를 실제 Claude Code(사용자 키, 로컬)로 끝까지 확인했고, 짚기 범위 PR-6(같은 것 모두 · 고칠 글)을 웹·서버·뷰어·프리뷰에 넣었다(#694).** 마이그레이션 없음
  - 실측: 「저장」 짚고 "① 버튼만 더 크게" → `styles.css` 에 `#profile-form .actions .btn-primary` 규칙 하나(18초), 메뉴 「주문」 `같은 것 3개 모두` + "모두 굵게" → 공통 규칙 `.main-nav a` 만(12초). 로컬에서 에이전트를 돌리는 우회(이미지·2단 중계·세션 잇기)는 메모리 `preview-pin-server-preview`
  - 프리뷰 짚기 소스 후보(§4.82, BE PR-2): CODE 직전 프리뷰 컨테이너에서 id·클래스·글을 찾아 "소스 후보" 로. BusyBox grep 함정
  - PR-6 상세 `state.md` §4.80(#708·Dvely_FE #219 병합). Android·iOS 같은 것은 §4.81(iOS SwiftUI 의 이름 없는 행은 행마다 같은 자리 요소로 센다, #709 병합). 웹 textarea `NO_ELEMENT` 는 실측 좌표 실수였다
  - 소스 후보 #710 병합(e68e8346). **코딩 에이전트 진행 실시간 표시(#600 PR-1, §4.83)**: Claude Code stream-json → `CODING_*` 태스크 이벤트 → 기존 SSE·타임라인. 사용자 키로 로컬 실측 두 번. #711 병합(b35d86ca). **CODE 결과 요약이 영어로 나오던 것(#712, §4.84)**: 계획의 `userSummary` 글자로 말을 정해 지시 끝에 못박는다. #713 병합(e99cea0b). FE 묶어 보기(Dvely_FE #189) FE #220 병합(59992077). **Codex 진행 표시(#600 PR-2, §4.85)**: `exec --json` → 같은 `CODING_*`(+`CODING_DELETE`), 실패 이유는 스트림에서. 키 없이 고정 판을 가짜 Responses API 에 붙여 실측. #714 병합(98d231a9). **세션 이어 가기 실측(#600 PR-3, §4.86)**: 후속 요청을 바로 이어 가면 $0.061 → $0.031·17초 → 10초, 6분 뒤면 $0.065(같음) → 지금은 넣지 않고 조건부 구현은 #715(대회 뒤). 실행마다 사용량 로그. #716 병합(2ede8ceb), #600 닫음. **거절될 명령에 차례를 버리던 것(#717, §4.87)**: 지시문에 Claude 의 방(Edit 로 파일, `node --check` 가능)을 적고 의존성 설치 문장을 뺐다, `--allowedTools "Bash(node --check *)"`. 실측 거절 2 → 0, $0.132·41초 → $0.073~0.080·23초, "확인 못 했다" 문장 사라짐. #718 병합(941b938d). **본선 시연 화면 다듬기**: 타임라인 생명주기 문구(#719, §4.88) + FE #221(주소창 토큰 숨김·진행 줄 아이콘·우리말 라벨). **다음**: PR 병합(사용자 승인) → 시연 영상 v5(웹 프리뷰 짚기·실시간 진행 장면). A1 자리(재시도 계속)

- 2026-11-26: **졸업작품 경진대회 예선 통과 → 12/1 본선. 본선 전 추가 개발로 "서버 프리뷰에서 짚기"(#575 · Dvely_FE #211)를 시작했다.** 설계 `docs/device-preview-share-design.md` §16. Flyway **V78**(머지 직전 번호 확인)
  - **방향**: #576(프리뷰 전용 오리진)을 기다리지 않는다. 지금의 CSP sandbox 문서에 게이트웨이가 짚기 브리지를 넣고(프리뷰 코드와 같은 권한), FE 는 `event.source` 로, 서버는 `PinResultSanitizer` 로, 프롬프트는 펜스로 결과를 데이터로만 다룬다(§16.2)
  - **BE PR-1**(`danto/preview-pin`): 설계 + 브리지 주입(`pin-bridge.js`, CLI `inspectPoint` 그대로·동기화 테스트) + `POST /conversations/{id}/messages` 의 `pins`(5개, 하나라도 틀리면 400) + `chat_message_pins` + 계획(지금 요청만 블록)·CODE(지시 뒤 블록) 프롬프트. 상세 `state.md` §4.79
  - BE PR #707, FE PR Dvely_FE #218(짚기 모드·범위 칩·영역·①~⑤·입력창·말풍선 칩). 로컬 FE·BE + 예제 앱 컨테이너 프리뷰로 짚기 → 칩 → 메시지 `pins` 까지 실측했고, 그때 프리뷰 열람 토큰이 "화면:" 줄로 새는 것을 찾아 고쳤다(`state.md` §4.79)
  - **다음**: 두 PR 병합(사용자 승인, BE 직전에 Flyway 번호 확인) → AI 키가 있는 계정으로 "짚고 더 크게 → 그 버튼만 바뀜" 실측. A1 자리(재시도 계속)

- 2026-11-17: **다음 기능을 "짚기 피드백"으로 정했다(#681 서버·뷰어, #682 CLI 요소 풀기, #683 MCP·CLI 내보내기, Dvely_FE #210 주인 목록, #211 서버 프리뷰에서 짚기). 첫 PR 은 설계 §14 다.** 코드 변경 0, 마이그레이션 없음(develop 최신 **V75**)
  - **방향(사용자 결정)**
    - Qeploy 는 Claude Code·Codex 를 대신하지 않고 보완한다. 개발·로컬 실행·MCP 로 배포 연결은 그쪽으로도 된다
    - 비어 있는 것은 "어디를 고쳐 달라"를 넘기는 일이다. 공유한 화면의 한 지점을 짚으면 요소·화면·컴포넌트·소스 후보·이미지가 에이전트용 프롬프트가 된다
    - 개발자 혼자 QA 할 때도, 기획자·고객이 링크로 QA 할 때도 같다
    - 쿠버네티스는 대회(11/24) 전에는 하지 않는다. 보이지 않고, 서버가 한 대이고, 일정 위험이 크다
  - **설계 요점**(`docs/device-preview-share-design.md` §14)
    - 짚기는 입력이 아니라 읽기라서 보기 링크도 짚는다
    - 터널 `0x66`~`0x69`, 뷰어 `pin-*`·`feedback-*`
    - 손님 글은 주인이 받아야(기기 터미널 `y` 또는 웹) 에이전트로 간다. PAT 로는 받기 전 글을 읽을 수 없게 서버가 막는다
    - 소스 후보는 기기가 찾고 손님 뷰어로는 보내지 않는다
    - 프롬프트 Markdown 은 서버 한 곳에서 만든다
  - **대회 필수**: #681 전부, #682 웹·Android, #683, FE #210. 여유분은 #682 iOS, 대회 뒤는 FE #211
  - 11/16 의 FE 삭제 확인 창(Dvely_FE #186)은 PR #209 로 main 에 병합·배포했다(중단 중이라 재개 때 보인다)
  - 설계 PR #684 병합(32d613c7). **#681 서버(PR-2)**: 짚기·저장·주인 API·에이전트 문(PAT 로는 받기 전 글 404)·확인 키·프롬프트·14일 보존. 마이그레이션 **V76**(develop 최신이 V75 라 그대로, 머지 직전 다시 확인). 상세 `state.md` §4.68, api.md §20.6
  - 서버 PR #685 병합(c585d82f). **#681 뷰어(PR-3)**: 짚기 모드(조작권이 있어도 입력을 보내지 않음)·테두리·글 쓰는 창·내 피드백(확인 키 localStorage)·고침 알림·확인·다시 열기. 연결이 끊기면 쓰던 글을 두고 같은 자리를 다시 짚는다. 서버 코드·마이그레이션 변경 없음. 로컬 서버 + 가짜 기기로 브라우저 실측(데스크톱·폰 폭 라이트·다크). 상세 `state.md` §4.69
  - 뷰어 PR #686 병합(0540e17c). **#682 PR-1(CLI 웹 요소 풀기)**: `share web` 이 짚기에 답한다(요소·React/Vue/Svelte 컴포넌트·소스 후보·잘라 낸 이미지), 손님 피드백을 터미널에서 받기, `--project`. 서버 변경 없음. 실제 CLI + Vite·React 19 예제로 실측. 상세 `state.md` §4.70
  - 웹 PR #687 병합(fb2ab8a1). **#682 PR-2(Android)**: `share android` 가 짚기에 답한다(`uiautomator`·Activity·`screencap` → CLI 가 직접 JPEG). 소스 후보는 Activity·id·`strings.xml` 이름을 쓰는 레이아웃까지. 실제 에뮬레이터 + 손수 빌드한 예제 APK 로 실측. 상세 `state.md` §4.71
  - Android PR #688 병합(bbe59c8f). **#683(MCP·CLI)**: MCP 도구 `qeploy_share_feedback_list`·`_get`(프롬프트+잘라 낸 이미지)·`_fixed`(쓰기), CLI `qeploy feedback list·show·fixed`. 받기·무시는 사람만(도구 없음). 실제 MCP 서버를 SDK 클라이언트로·CLI 로 실측. 상세 `state.md` §4.72
  - MCP PR #689 병합(e8ee1849, 첫 CI 는 무관한 `AgentPlanExecutorTest` 로그 검사가 한 번 깨지고 재실행 통과). FE #210 → Dvely_FE #212 병합(68cf392). **Claude Code 실측 완료**: "받은 피드백 반영해 줘" 한 줄로 목록 → 열기 → 이 프로젝트 것만 골라 `SaveButton.jsx` 수정 → 고침 표시 → 손님 뷰어 알림 → 확인. 그 실측에서 찾은 잘라 내기 버그(CDP clip 이 공유 화면을 확대된 장으로 멈춤)를 #690 으로 고침. 상세 `state.md` §4.73
  - #690 병합(d3916b77). 대회 시연 대본(Claude Docs)·포스터 1117 판(Fig3c 짚기 캡처)에 짚기 흐름 반영. **#682 PR-3(iOS)**: `share ios` 가 짚기에 답한다(AXe `describe-ui`·`screenshot`, `accessibilityIdentifier`·레이블·번들 ID·내비게이션 제목, 입력란 값은 안 보냄). 소스 후보에 SwiftUI·UIKit·스토리보드·React Native id 패턴. 서버 변경 없음. 실제 CLI + `swiftc` 로 빌드한 SwiftUI 예제·전용 시뮬레이터로 손님 짚기 → 받기 → 프롬프트까지 실측(짚기 하나 0.4~0.7초). 상세 `state.md` §4.74
  - iOS PR #691 병합(c269d50f), #682 닫음. **`AgentPlanExecutorTest` 불안정 원인 확인**: `OrchestrationConcurrencyIntegrationTest` 가 재시도·회수로 QUEUED 에 돌려놓은 태스크를 캐시된 컨텍스트의 `AgentRunWorker` 가 1~3초 뒤 `agent-N` 스레드에서 실행하고, 키가 없어 같은 `AgentPlanExecutor` 로거에 ERROR 를 남긴다(로컬 전체 실행에서 이 테스트 앞뒤 0.7초·1초에 찍힘). 그 줄이 "ERROR 가 없다" 검사 사이에 떨어지면 깨진다. 테스트가 부른 스레드의 로그만 보게 `support/CapturedLogs` 를 두었다(`SentSql` 과 같은 이유)
  - 로그 검사 PR #693 병합(36311816), #692 닫음. 시연 대본(Claude Docs)·포스터 `_1117_2` 에 iOS 짚기 반영
  - **#694 짚기 범위 설계**(사용자: "딱 그 요소 하나일 때도, 일정 부분의 범위일 때도 있다. 컴포넌트 단위는 예였다"): 설계 §15. 한 번 짚으면 기기가 좁은→넓은 후보(범위 사다리)를 한꺼번에 보내고 사람이 짚은 뒤 고른다. 손짓 셋(탭 요소·끌기 영역·더 짚기 ①②) + 화면 전체. 기능 알림을 `pin-scope`·`pin-screen`·`pin-region` 으로 나눠 옛 CLI·뷰어·저장 행과 함께 돈다. 고른 범위가 주인 알림·목록·잘라 낸 그림·프롬프트에 똑같이 나오고, 화면에서 읽은 글은 펜스 블록(데이터). 코드 대조 검토 15건 반영
  - 설계 PR #695 병합(1070931b). **#694 PR-2**: 웹 범위 사다리(요소 → 폼·컴포넌트 → 화면, 짚은 뒤 칩·Alt+↑↓ 로 고름) + 세 플랫폼 "화면 전체" + 기능 알림 `pinCaps` + 고른 범위가 주인 알림·목록·잘라 낸 그림(서버가 화면에서 자름)·프롬프트에 그대로. 프롬프트의 화면 글은 펜스 블록. 마이그레이션 없음. 실제 `share web`·`share ios` 로 실측. 상세 `state.md` §4.75
  - PR-2 #696 병합(a428f079). 시연 대본(Claude Docs)에 범위 막대(핵심판)·범위 고르기 1분(확장판) 반영. **#694 PR-3**: Android·iOS 범위 사다리(공통 `scope.js`, 앞 칸보다 작은 상자는 칸이 아님), 넓은 칸의 id 로 찾은 소스 후보에 칸 번호를 달아 고른 칸의 후보를 맨 앞에. iOS 실측(카드 id 를 붙인 예제)에서 고른 묶음의 `accessibilityIdentifier` 줄이 후보 1번. Android 는 디스크 여유(4.4GB) 때문에 픽스처로만. 상세 `state.md` §4.76
  - PR-3 #697 병합(1c722102). 디스크 여유가 442MB 까지 떨어져(대부분 다른 프로젝트 세션의 임시 폴더) 사용자 승인으로 구버전 Supabase Docker 이미지 6개를 지웠다(여유 7.4GB). **#694 PR-4**: 끌기로 영역(안의 요소·품은 칸·가운데 요소), 빈 자리면 네 방향 둘레, 빈 곳 탭에도 둘레. 웹 앱 틀 탭 = 빈 곳, `contenteditable` 친 글 비노출도 함께 고침. 실제 `share web` 으로 카드·빈 곳 끌기 실측. 상세 `state.md` §4.77
  - PR-4 #698 병합(907b5ac2). **#694 PR-5**(사용자 요청으로 대회 전에): 여러 곳 ①~⑤(+ 더 짚기·Shift, 번호 배지, 번호를 글에 넣기, 짚기마다 `ref`), 서버 보관을 보는 사람마다 5개·공유 20개·`pin-keep` 15분으로, 화면이 바뀌면 묻기(서버가 화면 JPEG 로 만든 지문 — 세로 이웃 dHash), 곳마다 그림·번호 그린 화면·프롬프트 번호. **V77**(`element_json` MEDIUMTEXT, `annotated`, `device_share_feedback_mark_images`). 실제 `share web` 으로 ①② 보내기와 스크롤 뒤 묻기 실측. 상세 `state.md` §4.78
  - **다음**: PR-5 병합(사용자 승인, 직전에 Flyway 번호 확인). PR-6(같은 것 모두·글자 일부)은 대회 뒤. FE(Dvely_FE) 여러 곳·번호 그린 화면 보기. A1 자리(재시도 계속). 시연 서버가 20일까지 없으면 발표 노트북 + 터널

- 2026-11-16: **#595 사용자 AWS 에 서버·DB 가 남은 프로젝트는 지우지 않는다(PR-1).** 서비스를 다시 열기 전에 고칠 버그로 골랐다. 마이그레이션 없음(develop 최신 **V75**)
  - 정책은 이슈 권장 (a): 막고 `409 PROJECT_DELETION_BLOCKED` 에 남은 자원 목록. 미리 보기 `GET /projects/{id}/deletion`. GitHub 저장소 삭제보다 먼저 본다
  - 판정은 탈퇴(#613)와 같은 조건을 `cloudresource` 패키지로 옮겨 같이 쓴다. CDN 은 삭제가 스스로 정리하므로 보지 않는다
  - 상세는 `state.md` §4.67, api.md §6.4·§13.13, FE 가이드 §2.8
  - 같이 고른 "재개 전 버그" 가운데 #620(LLM 읽기 타임아웃 재시도, PR #632)·#616(정리 cron, PR #636)은 11/07 에 이미 develop 에 들어가 있다. #615(kaniko 상한)는 새 서버가 ARM + `IMAGE_BUILD_LOCATION=TARGET` 이라 컨트롤 플레인에서 kaniko 가 돌지 않고, 11/13 #556 코멘트로 unhak 에게 "이번에 손대지 않는다" 고 했으므로 두었다
  - **다음**: PR 병합(사용자 승인) → FE 삭제 확인 창(Dvely_FE #186). PR-3(이미 삭제된 프로젝트의 남은 자원 점검)은 운영 재개 때 운영 DB 에서. A1 자리(재시도 계속)

- 2026-11-15: **#678 게이트웨이의 무응답 회수가 작업 상태를 보게 했다.** 안쪽 앱이 죽어도 작업이 끝나지 않은 세션은 지우지 않고 502 만 준다. 결과 승인을 기다리는 작업물이 프리뷰를 여는 순간 사라지던 것을 막는다. 마이그레이션 없음(develop 최신 **V75**)
  - FE #184 실측 중 발견했다. FE 쪽(Dvely_FE #205·#208)은 main 에 병합·배포됐다
  - 규칙은 상한 회수와 같다(`PreviewClosePolicy`). 프로젝트 프리뷰는 지금처럼 회수해 FE 가 새 빌드로 돌아간다
  - 상세는 `state.md` §4.66, api.md 게이트웨이 응답 코드
  - **다음**: PR 병합(사용자 승인), 남긴 세션이 502 일 때 FE 안내(필요하면 Dvely_FE 이슈), A1 자리(재시도 계속)

- 2026-11-14: **#651 내 프리뷰 목록 `GET /api/v1/preview-sessions` 를 만들었다.** 항목마다 지금 닫을 수 있는지와 이유를 닫기 가드(#650)와 같은 규칙으로 준다. Docker 를 부르지 않는다. 마이그레이션 없음(develop 최신 **V75**)
  - 상세는 `state.md` §4.65, api.md §13.4
  - **다음**: FE 프리뷰 닫기 화면(Dvely_FE#184)이 이 목록과 409 를 쓴다. A1 자리(재시도 계속)

- 2026-11-14: **#650 사람이 프리뷰를 닫는 세 경로(단건·일괄·force 리빌드)가 작업 상태를 보게 했다.** 진행 중이거나 결정을 기다리는 작업의 프리뷰는 409 `PREVIEW_IN_USE` 로 닫지 않는다. 마이그레이션 없음(develop 최신 **V75**)
  - 규칙은 `PreviewClosePolicy` 한 곳에 있다. 상한 회수와의 차이는 `FAILED` 하나다
  - `DELETE /agent/session` 응답이 204 → 200 `{closed, kept}`(FE 호출 0건)
  - 상세는 `state.md` §4.64, api.md §13.4
  - **다음**: #651 내 프리뷰 목록 API(같은 규칙으로 `closable`), A1 자리(재시도 계속)

- 2026-11-14: **에이전트 도구 0.2.0 배포를 준비했다(#668). npm 업로드는 서비스를 다시 열 때 한다.** 백엔드 코드 변경 0
  - client·mcp·cli 를 0.2.0 으로 올렸다. cli 가 공유 API 없는 client 0.1.3 을 의존하던 것을 바로잡았다
  - API 기본 주소는 `https://api.qeploy.com` 이다. 예전 기본값 `qeploy.com` 은 새 주소로 읽고, 중단 안내는 `qeploy.com/status.json` 에서 읽는다
  - 상세는 `state.md` §4.63, 배포 절차는 `agent-tools/README.md` "0.2.0 배포"
  - **다음**: 서비스를 다시 열 때 서버 응답 → FE `status.json` operational → Actions 로 npm 배포

- 2026-11-14: **내 기기 화면 공유를 web·Android·iOS 모두 develop 에 넣었다(#663·#664·#665, 클립보드 경고 #666). FE 링크 관리 화면을 Dvely_FE #206 → PR #207 로 올렸다(병합은 사용자 승인).** 백엔드 코드 변경 0, 마이그레이션 없음(develop 최신 **V75**)
  - **FE 링크 관리 화면**(PR #207)
    - 설정의 빈 자리 "My Computer" 를 "기기 화면 공유" 로 바꿨다(`?section=device-shares`)
    - 터미널로 만든 링크의 기기 연결·접속 수·남은 시간을 보고, 확인을 거쳐 끝낸다
    - 살아 있는 링크가 있는 동안 10초마다 다시 읽는다. 시작 안내(CLI 명령·준비물)도 있다
    - 로컬 서버와 실제 브라우저로 확인했다. 웹에서 끝내면 터미널의 `share web` 도 멈춘다
  - **Android 클립보드**(#666): 창으로 띄운 에뮬레이터는 에뮬레이터에서 복사한 것이 Mac 클립보드로 넘어온다(반대 방향은 안 넘어감). `-no-window` 로 띄운 경우가 아니면 CLI 가 경고한다
  - **다음**
    - PR #207 병합(사용자 승인)
    - 서비스를 다시 열 때 `@qeploy/cli` 를 새로 배포한다. npm 은 아직 0.1.4 라 `share` 명령이 없고, FE 안내의 `npx @qeploy/cli share …` 가 동작하지 않는다
    - A1 자리(재시도 계속)
    - 뒤에 있는 주인 탭이 다시 연결되던 원인은 아직 확정하지 못했다(서버 INFO 로그로 지켜본다)

- 2026-11-13(저녁): **내 기기 화면 공유 2단계(Android)를 병합하고(#657·#658·#659), 실측에서 찾은 두 가지를 고쳤다(#660 한글 붙여넣기 간격, #661 다시 들어온 주인이 손님 조작권을 빼앗지 않음). 3단계(iOS 시뮬레이터)는 #663(설계·서버·뷰어)·#664(CLI)·이 문서 PR 로 올렸다(#662).** 마이그레이션 없음(develop 최신 **V75**)
  - **3단계 요점**
    - 사용자가 설치한 AXe 2.x 로 시뮬레이터 화면(JPEG)을 받고 입력을 넣는다. 서버는 1단계 JPEG 경로 그대로다
    - 한/영은 화면 키보드를 읽어 Caps Lock 으로 바꾸고, 한글은 2벌식 키 순서로 넣는다
    - 앱 묶기는 pid 로 본다
    - 상세는 `state.md` §4.62, 설계 §13
  - **실측 환경**(이 맥)
    - AXe 는 Homebrew 가 기본 Xcode(26.6)를 이유로 설치를 막았다. formula 와 같은 파일·sha256·서명으로 `~/.local/opt/axe-2.0.4` 에 설치했다(실행 파일 `~/.local/bin/axe`)
    - 확인용 시뮬레이터 "Qeploy Share Test"(iPhone 17 Pro, iOS 26.5)를 따로 만들었다. 원래 켜져 있던 시뮬레이터 4대는 사용자의 다른 작업용이라 건드리지 않는다
  - **포스터 최종본**: `~/Downloads/2026 졸업작품 포스터_컴소_YJ_Dvely_최종.{pptx,pdf}`(사용자 요청)
    - 핵심기술 2번 절 그림 4 를 Android 공유 화면으로 바꿨다. iOS 는 확인 전이라 넣지 않았다
    - 출력은 11/16~20, 제출은 11/20
  - **열린 문제**
    - 뒤에 있는 주인 탭이 다시 연결되던 원인을 확정하지 못했다. 이제 끊긴 이유가 서버 로그(INFO)에 남는다
    - Android 에뮬레이터의 호스트 클립보드 공유 여부를 확인해야 한다
  - **다음**
    - #663 → #664 → 문서 PR 순서로 병합(사용자 승인)
    - 포스터에 iOS 를 더할지(사용자 결정)
    - A1 자리(재시도 계속), FE 링크 관리 화면

- 2026-11-13: **내 기기 화면 공유 2단계(Android 에뮬레이터)를 만들었다 — PR #657(설계 §12·서버 H.264 중계·뷰어 WebCodecs), #658(CLI `qeploy share android`), 문서 #659(#656).** 병합은 사용자 승인 대기. 마이그레이션 없음(develop 최신 **V75**). #648·#655 를 병합했고, #556 에 운영 env `IMAGE_BUILD_LOCATION=TARGET` 협의 코멘트를 올렸다
  - **2단계 요점**
    - 사용자가 설치한 scrcpy(4.x·5.x, `brew install scrcpy`)의 서버만 써서 에뮬레이터 화면을 H.264 로 받는다
    - 서버는 GOP(2MiB)와 보는 사람별 순서 큐(3MiB)로 나눠 주고, 뷰어는 WebCodecs 로 푼다
    - 입력은 scrcpy 제어 메시지로 바꾼다. 한글은 에뮬레이터 클립보드 붙여넣기다
    - 에뮬레이터만 받고, 공유를 앱 하나로 묶는다(앱 밖이면 1초 안에 되돌린다)
    - 상세는 `state.md` §4.61, 설계 §12
  - **실측 환경**(이 맥)
    - Android SDK 에 emulator 와 `system-images;android-35;google_apis;arm64-v8a` 를 깔았다
    - AVD `qeploy_test`(Pixel 7, 데이터 2GB)를 `-no-window` 로 띄웠다. 디스크 여유는 약 15GB 다
    - 에뮬레이터 Chrome 의 첫 실행 화면은 `/data/local/tmp/chrome-command-line` 으로 껐다
  - **실측에서 찾은 것**
    - 한글을 한 글자씩 빠르게 넣으면 마지막 글자만 남았다 → 붙여넣기 사이 200ms
    - 캡처 전 `RESET_VIDEO` 에 scrcpy 5.0.1 서버가 죽었다 → 첫 장 전에는 보내지 않는다
  - **다음**
    - #657 → #658 → #659 순서로 병합(사용자 승인)
    - A1 자리(재시도 계속)
    - 포스터 확정(사용자 "다 되면 확정")
    - FE 링크 관리 화면
    - 3단계 iOS 시뮬레이터

- 2026-11-11~12: **방향을 바꿨다 — 서버리스 전환은 보류하고, 기존 백엔드를 Oracle Cloud Always Free 로 다시 띄우며, 프리뷰를 핵심 기능으로 앞세운다. 첫 단계로 "내 기기 앱 화면 공유·제어" 1단계(웹)를 develop 에 넣었다 — PR #653·#654(#652), 문서 #655.** develop 최신 마이그레이션은 **V75**. 서비스는 아직 중단 상태다
  - **방향(사용자 결정)**
    - 디스코드·줌처럼 내 기기 화면을 웹 링크로 공유한다. 보는 사람이 조작권을 받아 제어까지 한다
    - 범위는 컴퓨터 전체가 아니라 앱 화면 단위다(dev 브라우저 → Android 에뮬레이터 → iOS 시뮬레이터)
    - 개편안·계획·리뷰는 아티팩트 "Qeploy 개편안"(2판)과 "Qeploy 개선 계획"에 있다
    - 특허 청구항 내용은 출원(11/23) 전까지 공개 문서에 쓰지 않는다
  - **#652 1단계(#653 설계, #654 구현)**
    - `qeploy share web <url>` 이 보기 링크와 내 제어 링크를 낸다
    - 링크마다 `<토큰>.share.qeploy.com` 오리진을 쓴다. 서버가 화면 프레임을 나눠 주고, 조작권은 한 사람이 갖는다(손님은 CLI 에서 승인)
    - 서버 26건·CLI 185건 테스트를 더했다. 로컬 서버 + 실제 Chrome 으로 주인 조작·한글 입력·손님 승인 흐름을 실측했다
    - 상세는 `state.md` §4.60, `api.md` §20
  - **#649 서버 재호스팅**
    - Oracle 계정(`danto7632`, 홈 리전 **도쿄**)을 만들었다. 서울·춘천은 무료 가입 목록에 없었다. 실측 RTT 는 서울 7ms · 도쿄 37ms · 오사카 44ms 다
    - A1(2 OCPU·12GB)은 `Out of host capacity` 라 `deploy/oci-create-instance.sh` 가 재시도 중이다(사용자가 포기를 말할 때까지 2·12 유지)
    - 셋업 스크립트·문서는 브랜치 `danto/oracle-hosting`(PR 전, 실서버 검증 뒤 올린다)에 있다
    - API 주소는 `api.qeploy.com` 이다
  - **#614 최적화**: 새 서버에 필요한 것만 지금 한다. ARM 서버라 배포 이미지 빌드는 TARGET 으로 두고(unhak 협의 코멘트 사용자 확인 대기), 서버 밖 DB 백업(#569)과 메모리·지표를 챙긴다. 나머지는 운영 재개 뒤 측정하고 정한다
  - **포스터**(졸업작품 경진대회)
    - 핵심기술 2번 절을 "프리뷰 (세션별 격리 · 내 기기 화면 공유)"로 바꾸고 실제 공유 화면을 넣은 초안을 만들었다
    - 파일은 `~/Downloads/…_1112.{pptx,pdf}`, 원고는 `.agent-team/06-research/2026-11-tasks/grad-poster/src/build.py` 다
    - 사용자 말 "다 되면 확정하자" 에 따라 아직 확정하지 않았다
  - **다음**
    - A1 자리를 받으면 셋업 → DNS(`api`·`*.share`) → 와일드카드 인증서 → 운영 env(`QEPLOY_DEVICE_SHARE_*`) → FE `VITE_API_URL` → `status.json`
    - 2단계 Android 에뮬레이터(scrcpy)
    - FE 링크 관리 화면(Dvely_FE 이슈)
    - 11/23 특허 마감, 11/24 대회

- 2026-11-09~10: **회원 탈퇴(#613)·서버 전체 컨테이너 상한과 프리뷰 SSE(#624)·성능 진단 P2 의 DB·쿼리 묶음(#625)·테스트 인프라(#645)·보존 스윕 후속(#618)을 develop 에 넣었다 — PR #637~#647.** 서비스는 여전히 중단 상태이고 main 에는 나가지 않았다. #613·#624 는 사용자 요청으로 닫았다. develop 최신 마이그레이션은 **V74**
  - #613 탈퇴(#637·#638·#639): `GET /users/me/withdrawal`(막는 자원 조회)·`DELETE /users/me`(브라우저 로그인 전용, PAT 403). 사용자 AWS 에 살아 있는 자원(5종)이 있으면 `409 WITHDRAWAL_BLOCKED` 에 목록을 싣는다(오류 응답 중 `data` 가 있는 유일한 코드). 토큰 폐기·작업 정리·감사(ACCOUNT) 뒤 FK 순서로 지운다. 공개 엔드포인트 121개. FE 쪽은 Dvely_FE#203 에 API 요약과 약관·처리방침 고칠 자리를 코멘트로 남겼다. 남은 것: 지운 프로젝트에 CloudFront 도메인이 남으면 탈퇴가 막히고 풀 길이 없다(#595 와 같은 뿌리)
  - #624 상한(#640·#641): 서버 전체 프리뷰 4·코딩 에이전트 2(`QEPLOY_LIMITS_GLOBAL_*`, 넘으면 `429 PREVIEW_CAPACITY_EXCEEDED` / CODE 스텝 실패). 프리뷰 SSE 프록시는 청크마다 flush(Spring 7.0.6 은 `getBody()` 가 flush 를 무시한다), 5분 타임아웃 뒤 503, MVC 비동기는 가상 스레드 상한 200·SSE 100. LOCAL DB·kaniko 컨테이너는 이 상한 밖이다
  - #625 P2 의 DB·쿼리(#642·#643·#644): V73 `chat_messages` 인덱스를 `(chat_session_id, message_id)` 로 교체하고 LLM 대화 창을 DB 에서 자른다 / 매일 토큰 정리를 READ COMMITTED 로(다른 사용자의 회전이 잠금 대기로 실패하던 것) / 배포 이력 목록 limit 200·커서(`X-Qeploy-Next-Cursor`), 활동 로그의 `projects` 조회 5→1
  - #645 테스트 인프라(#646): 테스트 JVM 의 Hikari `minimum-idle=1`(`build.gradle`) — 컨텍스트 8개가 MySQL 한도 151 에 붙어 있었다(최대 동시 연결 152→19). `select last_insert_id()` 를 따로 읽던 테스트 5곳을 `support/JdbcRows.insert` 로, `LastInsertIdGuardTest` 가 재발을 막는다
  - #618 후속(#647): V74 `agent_runs.payload_purged_at` + `idx_agent_runs_retention`. 비우기는 잠그지 않는 고르기 + PK 고치기 두 문장이다. 합성 10만 행에서 매시 읽는 행 99,909→11. #646 에서 발견했다 — RC 의 잠긴 행 건너뛰기는 클러스터 인덱스 훑기에서만 일어나고, 범위 UPDATE 는 범위 바로 다음 행까지 잠그려 한다(이 PR 의 첫 버전이 CI 에서 그렇게 실패했다)
  - 로컬 전체 빌드는 2,245건 중 `ContainerGitCredentialsHardeningTest` 4건만 실패한다(로컬 git 경로 차이, CI 통과). 테스트 DB 는 Docker `qeploy-test-mysql`(13306)
  - **다음**: #625 나머지는 셋으로 갈린다.
    - 운영 설정 승인 필요: `@DynamicUpdate`+binlog, `readOnlyPropagatesToServer`
    - 측정이 먼저: 대형 컬럼 보존, 프리뷰 RSS·npm 캐시·미리 구운 이미지
    - 코드만: docker exec 링버퍼, JGit 스트리밍, 무한히 자라는 맵 2개, 개요의 GitHub 호출 병렬화, 완료 배포 로그 캐시, 관측 지표
    - 그 밖에 #623 PR-2(`node_modules` 제외 수신)는 unhak 조율, P0 #615 는 unhak 구역, #595. 서비스 재개 때 `binlog_format=ROW` 확인(#618·#625 의 RC 전제)

- 2026-11-08: **성능 진단 P0·P1 일부를 develop 에 넣었다 — PR #630~#636.**
  - #617: 툴 로그·실패 요약·지시문 로그에서 파일 내용과 긴 원문을 빼고(#630), `write_file` 을 archive 업로드로 써서 96KiB 넘는 파일도 쓰며 실패를 모델에게 알린다(#631)
  - #620: 요청이 전달된 뒤의 LLM 실패는 자동 재시도하지 않고, POST 읽기 타임아웃을 번역한다(#632)
  - #618 PR-1: 보존 스윕을 READ COMMITTED 로, 이벤트 DELETE 를 `created_at` 인덱스 범위로(V72, #633)
  - #619: 태스크 상태 조회를 읽기 전용 트랜잭션 하나·프로젝션 1회로(#634)
  - #623 PR-1: 결과 승인 게이트가 같은 CODE 스텝의 서버 측 검사를 다시 하지 않는다(#635)
  - #616: 서버 정리 cron 이 코딩 에이전트 이미지를 지우지 않게 한다(#636)

- 2026-11-07: **공식 연락 메일·약관·처리방침·GA 를 FE 에 올리고(Dvely_FE #199·#200 → PR #201·#202, main 배포), 성능·비용 진단 결과를 이슈로 남겼다(#614 + 하위 #615~#625). 백엔드 코드 변경 0.**
  - 메일: Cloudflare Email Routing — `contact@`·`support@`·`privacy@`·`security@qeploy.com` → `qeploy.official@gmail.com`(인증 완료, catch-all 끔). MX 3·SPF·DKIM 이 zone 에 추가됐다. 로컬 설정의 Cloudflare 토큰에는 Email Routing 권한이 없어 대시보드로 했다
  - `/terms`·`/privacy`: 백엔드 실제 수집 항목 기준의 약식 문서(사용자: "실제 서비스 단계가 아니니 약식으로"). 탈퇴는 "privacy@ 로 요청" 으로 적었다 → 탈퇴 API #613 / FE Dvely_FE#203. 처리방침 6항의 운영 서버 위치는 옛 운영 기준 **AWS 싱가포르** — 재호스팅 리전이 바뀌면 고친다
  - GA4: 계정 `Qeploy`(qeploy.official), 측정 ID `G-V1KCLNVSWW`, 보존 14개월, 향상된 측정은 스크롤·동영상만, Google 신호 끔. query·hash 는 보내지 않는다(`src/lib/analytics.ts`)
  - 진단(#614): 유휴 DB 부하는 약 72문장/분으로 병목이 아니다. P0 — kaniko 빌드 상한 없음 #615, 정리 cron 이 코딩 에이전트 이미지 삭제 #616, FE 폰트가 첫 방문 전송의 91%(Dvely_FE#146 코멘트). P1 — #617~#624, P2 묶음 #625. Rust·Wasm 은 부적합(CPU 연산 수십 ms 단위). #615·#621·#622 는 provisioning(unhak) 구역
  - **다음**: 재개 전 P0(#615·#616) → #595. 진단 P1 은 운영 재개 후 측정(#614 §6)과 함께

- 2026-11-04: **#596 — Claude Code 를 저장소 설정 없이, 그리고 실제로 파일을 쓸 수 있게 실행한다.** 작업 환경은 Mac mini 로 옮겼고 서버는 여전히 없다(로컬 실행으로 확인).
  - 인자: `claude --bare -p --permission-mode acceptEdits --permission-prompts none --setting-sources user --max-turns 40 --no-session-persistence --max-budget-usd 3`. `--bare` 만으로는 저장소 settings 의 env 블록이 남아 `--setting-sources user` 를 같이 쓴다. dev·prod yml 기본값이 `claude,-p` 로 덮어쓰고 있던 것도 맞췄다(`CodingAgentProfileDefaultsTest`)
  - 이미지에 bash 추가 — 없으면 Claude Code Bash 도구가 "No suitable shell found"(#242 부터 운영에서도 그랬다). 자동 허용 범위 적정성은 #570
  - 실 CLI 통합 테스트 4건(OpenRouter 키): 수정 전 인자 4건 실패 → 수정 후 4건 통과. 실측 기록 `docs/byok-coding-agent-design.md`

  **다음 세션이 볼 것**: ①#570 셸 허용 범위(eval) ②#598 `--bare` 가 CLAUDE.md 를 읽지 않는 것의 제품 영향 ③CLI 버전을 올릴 때 게이트웨이 경로 테스트는 문서에 없는 `--bare`+AUTH_TOKEN 동작에 기댄다

- 2026-10-31: **서비스 일시 중단 — AWS 계정 지원이 10-30 에 끝나 FE 만 GitHub Pages 로 옮겼고(Dvely_FE #194), 백엔드는 옮길 곳이 정해지지 않아 어디에서도 서비스되지 않는다.** 10-29 항목의 "서버 이전" 은 결정 없이 기한을 넘겼다.
  - `qeploy.com`(Cloudflare DNS only) → GitHub Pages. HTTPS 강제, `www` → apex 301. 랜딩·템플릿 화면만 동작한다. FE 쪽 중단 안내(배너·로그인 차단)와 `https://qeploy.com/status.json` 은 FE 저장소에서 올린다
  - `qeploy.com/api/v1/...` 는 Pages 가 답한다 — GET 은 HTML 404, POST·PATCH·DELETE 는 본문 없는 405. 로그인·프로젝트·배포·도메인·MCP·CLI·GitHub App 웹훅이 모두 멈췄다
  - 옛 운영 EC2 는 10-31 확인 기준 아직 켜져 응답한다(nginx + Spring). DNS 가 더는 가리키지 않을 뿐이다 — 데이터 백업·인스턴스 정리 여부는 사용자 결정 대기. `deploy-ec2.yml`·`deploy-ec2-dev.yml` 은 그 인스턴스가 사라지면 실패한다(손대지 않았다)
  - #604: agent-tools client 가 API 가 아닌 응답(HTML·빈 본문)이나 연결 실패를 받으면 `<API 주소>/status.json` 을 토큰 없이 읽고 `suspended` 면 그 안내문으로 오류를 바꾼다(`SERVICE_SUSPENDED`, CLI 종료 코드 1). client·mcp 0.1.3, cli 0.1.4 — **npm 배포는 develop 머지 뒤 Actions 로 별도**. README·npm 패키지 README·이 문서·`state.md` 에 중단 안내

  **다음 세션이 볼 것**: ①백엔드 호스팅 결정 — 다시 띄우면 `api.qeploy.com` 같은 별도 호스트에 두고 FE 저장소 변수 `VITE_API_URL` 변경·재배포, CORS 에 `https://qeploy.com`, GitHub App 웹훅·OAuth 콜백 주소 갱신, 그리고 `status.json` 을 `operational` 로 ②옛 EC2 데이터 백업·정리(사용자) ③재개 전까지 10-29·10-28 의 "다음 세션이 볼 것" 은 보류

- 2026-10-29: **#511 P2 묶음을 develop 에 넣었다 — B11 #562 · B13 #563 · B10 #564·#565 · B7 #566 · B12 #567. refresh 토큰 HttpOnly 쿠키·프리뷰 전용 오리진은 FE 협의 과제로 이관.** 같은 날 #557(#556 대상 EC2 빌드 플래그)·#559(#558 목록 템플릿 정보)·#561(#560 기본 사용자 자동 구성 끔) 머지, #513 소급 점검(대상 5건 모두 일치, 불일치 0)으로 종료.
  - B11: 워크플로 `uses:` 18곳 커밋 SHA 고정(`WorkflowPinningTest`), Dependabot(actions·gradle·npm, develop 대상), agent-tools lock 커밋 + `npm ci --ignore-scripts`, bcpkix 1.78.1 → 1.86. 고정된 SHA 로 dev 배포 성공
  - B13: `.DS_Store` 추적 해제, `RepositoryHygieneTest`(git 인덱스에 로컬 전용 파일 없음), `.gitignore` 보강
  - B10: 컴파일 대상 21 → 25(툴체인·CI·서버 런타임과 같게), JaCoCo 0.8.15 리포트(라인 66.9%, 게이트 없음, CI 아티팩트). 배포 결과 확정을 조건부 UPDATE 로 한 번만(state 4.49). `OrphanCloudFrontSweeper` 는 리퍼가 멱등이라 유지, ShedLock 은 다중 인스턴스 때
  - B7: JDK·라이브러리 출처 IAE/ISE 는 고정 문장(state 4.50). B12: 실행 스레드 로그에 `task=`·`deploy=`, JSON 은 `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`(state 4.51)
  - 저장소 보안 설정(secret scanning·push protection·Dependabot security updates)이 꺼져 있다 — 켜는 것은 사용자 작업(저장소 설정)
  - 운영·dev 서버를 옮긴다(현재 AWS 계정 10-30 종료). 이전 대상은 기획 세션 결정 대기. 백업·이전 문서는 저장소 밖에 둔다. 8차 릴리스 조건은 이전 뒤 다시 정한다

  **다음 세션이 볼 것**: ①호스팅 결정 → 새 서버 부트스트랩·복원·컷오버 ②#511 이관 두 건을 FE 협의 이슈로 ③10-28 목록(8차·#545·#509 nginx·기본 모델 상향)은 이전 뒤 재평가

- 2026-10-28: **서버 측 git(#523 P0) 운영 완결 — push·clone 플래그 모두 ON, 결과 승인 반영 범위(#532) 운영 반영. 빌드 격리(#507)·계획 재적용(#546)·thinking 형식(#510)·사용자별 동시 상한(#509)은 develop.**
  - 운영 릴리스 6차 #540(#537 결과 승인 반영 범위·거절 REVERT, V69·V70 / #539 서버 push 가 준비 뒤 바뀐 원격을 되돌리지 않게) · 7차 #543(#538 서버 측 clone·fetch 플래그 / #542 이미지 빌드 대기 상한 30분)
  - 운영 env: `QEPLOY_GIT_SERVERSIDE_PUSHENABLED`(10-28 09:57) · `…_CLONEENABLED`(16:16) 둘 다 true. 백업 `ecosystem.config.js.bak-20261028095646` · `.bak-20261028161613`. dev 도 둘 다 ON
  - dev 실측 통과: #537(READY·REVERT·KEEP·DECIDED, FE 카드 #159 포함) / #539(작업 도중 원격 커밋 → push 거부, 원격 보존) / #538(서버 checkout, 작업 공간 전부 node 소유, 컨테이너 인증 git 0, base 표시 갱신)
  - develop 에만 있음(8차 대기): #544 build-isolation 기본 KANIKO + `ghcr.io/osscontainertools/kaniko` v1.29.0 digest 고정 + 호스트 docker build 폴백은 `allow-native-build=true` 일 때만 / #547 계획 입력의 지난 요청에 결과(되돌림·거절·취소·실패 → 다시 적용하지 말 것) 표시 + 프롬프트 규칙 / #549 원격이 바뀌어 멈춘 push 를 오류 아닌 안내로(#541) / #550 Anthropic thinking 모델별 형식(4.6+ adaptive+effort, 4.5 이하 budget — 기본 모델 4.5 라 기본 경로 불변. 기본 모델 상향은 사용자 결정 대기) / #551 사용자별 동시 런 2·프리뷰 3 상한, 넘으면 429 `ACTIVE_RUN_LIMIT_EXCEEDED`·`PREVIEW_LIMIT_EXCEEDED` / #552 #545 설계 문서
  - dev 확인(10-28 22:40, develop `8c2d6d20` = #551 까지): 배포 성공, health UP, 기동 뒤 ERROR 0. 429 동작 자체는 단위·MySQL 통합 테스트로만 확인했다(dev 실측은 FE 429 처리 뒤에)
  - **8차 조건(10-28 수정)**: FE #161 + **FE 429 처리**(지금 FE 는 메시지 전송 429 에 입력을 비우고, 되묻기 답 429 에 일반 메시지로 재전송한다 — #551 이 운영에 나가기 전에 FE main 반영 필수) → 버튼으로 EC2 Docker e2e → 8차
  - 운영 사실(10-28 확인): build-isolation 미설정 → 8차 전까지 운영 이미지 빌드는 기존 경로(호스트 `docker build`) 그대로. 운영 컨트롤 플레인에 AWS 자격이 없어 ROLE_ARN 방식 클라우드 연결이 운영에서 동작하지 않을 수 있음(확인 필요). 보안 관련 확인 결과는 비공개 Advisory 에만 둔다
  - 이슈: #545(설계 머지됨 — 결정 4개 사용자 대기, 결정 전 구현 착수 금지) · #509(앱 PR-1 머지, nginx `limit_req` 는 dev·운영 서버 작업이라 사용자 결정 대기) · FE #161(서버 생성 요청에 deployMode·bundledDbEngine 없음)

  **다음 세션이 볼 것**: ①FE #161 + FE 429 처리 → 버튼으로 프로젝트 42 EC2 Docker 배포 e2e(번들 MySQL, t3.micro, 1시간 안 정리) → 8차(#544·#547·#549·#550·#551) ②운영 인스턴스 설정 변경 1건(사용자 결정 — 비공개 Advisory 참고) — 결정 전 운영 무변경 ③#547 dev 실측(되돌린 요청 뒤 새 요청, BYOK) ④운영 clone 첫 실사용(checkout·CODE·결과 게이트 각 1건 이상, ERROR 0) 관찰 → 옛 경로 제거 PR(`ContainerGitCredentials`·컨테이너 push 분기) → #523·#508 종료, Advisory 정리 ⑤#545 결정 → 구현 이슈 ⑥#509 nginx `limit_req`(사용자 결정) ⑦기본 모델 상향(사용자 결정)

  **실측에서 두 번 잘못 읽었다** — README 에 거절된 줄이 다시 보인 것을 "git 누수"로, 그다음 "지시문이 과거 문구를 나열"로 읽었다. 실제는 계획 단계가 이력을 취합한 것(#546). 결과를 해석하기 전에 CODE 로그의 instruction 과 사용자 원문을 먼저 대조한다.

- 2026-10-23(2차): **만료된 자격 확인 → 연결 자격 교체·가이드 체크박스·해제 가드.** 로그 전수: 만료 연결은 dev 연결 2(임시 자격, 10-04 ExpiredToken) 하나, 그로 묶인 실패 자원은 DB 12(`qeploy-49-fgqtk7wo`). 운영은 자격 오류 0. 그런데 **자격을 바꾸는 API 가 없어** 자원(연결 id 에 묶임)을 되찾을 길이 없었다 → #491/PR #492 `PUT /cloud-connections/{id}/credentials`(id·리전·계정 고정, ASIA 거부, 세션 토큰 비움). 사용자 요청으로 대화 우측 연결 가이드를 자격 종류 카드 + 권한 체크박스로 → #493/PR #494 `credentialCases`·`policyModules`(`aws/qeploy-aws-policy-modules.json`, 기본 묶음 합 = 전체본 테스트). SDK 호출 전수 대조 중 **서빙 정책에 `iam:CreateServiceLinkedRole`(RDS 첫 사용 계정) 누락** 발견·수정. FE 세션 질문으로 **연결 해제가 자원을 고아로 만듦**(자원 테이블에 연결 FK 없음) 발견 → #495/PR #496 409. 409 문구의 '자격 교체' 안내는 **FE 버튼이 운영에 나간 뒤 넣는다**(운영 FE 가 message 를 그대로 띄우므로, FE 세션 요청). FE(dvely-fe-a1): Session Token 칸 제거·해제 두 단계 확인(푸시 승인 대기), 카드·체크박스·교체 버튼은 dev 배포 후. **남은 것**: dev 연결 2 자격 교체 → DB 12 삭제(사용자 키 발급 후), 409 문장 추가(FE 운영 후), 운영 릴리스(사용자).
- 2026-10-23: **`#344` 9-2(AWS 클라이언트 재사용)는 측정 후 닫았다(not planned).** 호출마다 새 클라이언트 vs 재사용: 서울 40ms→12ms, 싱가포르 270ms→85ms — 20~30초 주기 폴러에서는 무의미하고, S3 업로드는 이미 업로드당 클라이언트 하나다(PUT 마다 핸드셰이크 여부는 가짜 자격으로 판단 불가 — 업로드가 느리다는 관측이 생기면 실자격으로 다시 잰다). 측정 중 찾은 진짜 문제: 자격이 만료된 연결로 도는 폴러가 30초마다 WARN(dev 하루 ~2,800줄) — #487 / PR #488: #429 `AwsCredentialFailureReporter` 를 `RdsProvisionStatusWorker`·`DockerDbProvisionStatusWorker`·`CdnDeletionReaper`·`ServerReplacementService` 에 연결(확정적 자격 실패면 연결을 `INVALID_CREDENTIAL` 로 표시하고 debug, 재시도는 유지). `S3CdnProvisionWorker`(시한 후 FAILED)·`ProvisionedDatabaseExpiryWorker`(1회 실패로 EXPIRED)·`DeploymentCommandService`(폴러 아님)는 제외. `RdsProvisionStatusWorkerTest` 가 로그를 직접 본다(되돌리면 실패). dev 배포 완료, 운영 릴리스 PR #489 대기. **dev DB 12 는 여전히 PROVISIONING** — 그 연결의 자격을 갱신하면 이어지고, 아니면 삭제(사용자 결정, 데이터 손대지 않음). **남은 것**: #489 운영 머지(사용자), WRITE PAT 403 실측·Cloudflare(사용자).
- 2026-10-22(2차): **npm 배포본 점검(서브에이전트 보안·기능 2개) → Medium 두 건 수정 → Trusted Publishing 첫 실배포.** 점검: 배포본에 비밀·lifecycle 스크립트 없음, tarball = 저장소 src, `npm audit` 0. Medium ①MCP 인자 경로 주입(`projectId:"../api-tokens?x="` → 임의 GET) ②`QEPLOY_API_URL` 만 바꿔 저장 토큰을 다른 호스트로 보낼 수 있음 — #482 / PR #483: client 의 `pathId()`(양의 정수만, 요청 전 거절), 파일 토큰은 저장한 apiUrl 로만(`resolveToken(env, apiUrl)`), https 강제(loopback 예외), `/api/v1` 붙인 주소 거절, 로그인 없음 exit 3. **dev(`http://54.251.165.129`)로는 CLI·MCP 를 못 쓴다**(http) — 우회 옵션은 막은 구멍을 다시 여는 것이라 두지 않았다. 백엔드 `JwtAuthenticationFilterTest` 가 client 소스를 정규식으로 읽어 PAT 허용 목록을 대조하는데 `${pathId('…')}` 안의 따옴표에서 끊겨 CI 가 깨졌다 — 정규식이 `${…}` 를 통째로 읽게 고쳤다(쓰기 5개 그대로 대조). 배포: npmjs.com Trusted Publisher 의 **Allowed actions → "Allow npm publish" 가 기본 꺼짐**이라 OIDC 서명 후 `403 OIDC permission denied for this action` — 사용자가 세 패키지 모두 체크한 뒤 성공(run `39772203228`, client·mcp 0.1.1 / cli 0.1.2, **provenance 붙음**). client 만 레지스트리 반영이 ~8분 늦어 그동안 `npx` 가 ETARGET 이었다 — 재배포하지 않고 기다렸다. 레지스트리 실물로 거절 동작·MCP 주입 차단 확인. 같은 날 Low 정리 #484(0.1.3): PAT 붙여넣기 로그인이 토큰 목록에서 자기 행을 찾아(`tokenPrefix` 단일 일치만) logout 이 `#id (qp_xxxxxxxx…)` 로 폐기 대상을 짚는다(서버 변경 없음 — PAT 로 `GET /api-tokens` 가 된다), `env:set KEY` 는 값을 숨김 입력·stdin 으로(argv 는 `ps`·히스토리), 사람이 보는 출력에서 ANSI/OSC 제거(`--json` 은 `JSON.stringify` 가 이미 이스케이프), 세 패키지 LICENSE. 승인 유형 Swagger 허용값 9개(#481). **남은 것**: `#344` 9-2(측정 선행), WRITE PAT 403 실측·Cloudflare(사용자).
- 2026-10-22: **npm Trusted Publisher 를 세 패키지(`@qeploy/client`·`mcp`·`cli`)에 등록했다(사용자, 저장소 `Dvely/Dvely_springboot` · 워크플로 `agent-tools-publish.yml` · environment 없음).** Actions **Publish agent-tools to npm** 을 develop 에서 돌려 성공(run `39733109271`, 테스트 81개) — 세 버전 모두 이미 있어 건너뛰었다. **그래서 OIDC 인증 자체는 아직 실측되지 않았다** — 건너뛰는 실행은 `npm publish` 에 닿지 않는다. 다음에 버전을 올려 처음 배포할 때가 첫 확인이고, 막히면 등록값(저장소명·파일명·environment 비움)부터 본다. 10-20 에 남은 것으로 적은 FE login 문구 두 줄은 FE #134(10-19 머지)로 이미 끝나 있었다. 같은 날 FE 세션이 운영 OpenAPI 의 `ApprovalResponse.type` 허용값이 6개라 `DOMAIN_UNBIND` 가 아직 안 나간다고 읽었다 — 코드는 9개 전부 보내고 있었고 손으로 적은 `allowableValues` 만 멈춰 있었다. 9개로 맞추고 `ApprovalResponseSchemaTest` 로 enum 과 묶었다(되돌리면 실패). **남은 것**: `#344` 9-2(측정 선행), WRITE PAT 403 실측·Cloudflare(사용자), `qeploy logout` 이 붙여넣은 PAT 의 토큰 id 를 몰라 폐기 대상을 못 짚는 것(FE 제안, 검증 응답에 id 가 필요 — cli 다음 버전 때).
- 2026-10-20(2차): **#469 의 실제 원인 — 플래너가 쓰는 `instruction` 의 언어 — 을 고쳐 운영에 올렸다 — main 배포 완료 — PR #476 `ec99acf`(#475 `02a2240`).** 아래 1차의 #470 은 Codex·Claude Code 경로(`CodingAgentWorkspaceBridge`)만 고쳤는데, 영어 요약이 관측된 GLM 과 OpenAI·Anthropic 의 CODE 는 `CodeAgentService` 툴 루프를 탄다. 툴 루프는 이미 "요청과 같은 언어로" 를 요구하지만 모델이 보는 '요청' 은 사용자 원문이 아니라 플래너(`DecisionAgentService`)가 쓴 `instruction` 이었고, 플래너는 `userSummary` 에만 언어를 지정하고 있었다 — 한국어 요청 → 영어 instruction → 영어 요약. 플래너 프롬프트에 "instruction 도 사용자가 쓴 언어로" 를 넣었다(`DecisionAgentServiceTest`, 되돌리면 실패). dev 실측(`02a2240`, GLM, 프로젝트 8): 한국어 요청의 결과 승인 카드 요약이 한국어로 나왔다 — **표본 1건**. 배포 직후 운영 API 200×3. DB 마이그레이션 없음. 이슈 #469 종료(10-20). **남은 것**: Trusted Publisher 등록(사용자), FE login 문구 두 줄(FE 세션), `#344` 9-2(측정 선행, 이슈는 열려 있음), WRITE PAT 403 실측·Cloudflare(사용자). **미릴리스 없음**(develop = main 트리 `02a2240`).
- 2026-10-20: **agent-tools 를 npm 에 공개하고(#451), 결과 요약 언어(#469)·`qeploy login` PAT 붙여넣기(#471)와 함께 운영에 올렸다 — main 배포 완료 — PR #473 `f33735c`.** npm `@qeploy/client`·`@qeploy/mcp` 0.1.0, `@qeploy/cli` 0.1.1(조직 `qeploy`, 계정 2FA 보안 키). 레지스트리 실물로 `npx` 실행 확인. FE #132 로 "준비 중" 덮개를 걷었다. 다음 버전부터는 Actions **Publish agent-tools to npm**(Trusted Publishing, `workflow_dispatch`) — **npmjs.com 의 세 패키지 각각에 Trusted Publisher 등록이 필요하다(미등록)**. 손으로 올릴 때는 일반 터미널에서(에이전트 셸은 `EOTP`). `agent-tools/.gitignore` 가 lock 을 빼고 있어 워크플로는 `npm ci` 가 아니라 `npm install` 이다. #469 는 코딩 에이전트 프롬프트에 응답 언어를 적은 것으로, **모델이 실제로 따르는지는 미확인**(dev 프론트는 로컬 실행, `VITE_API_URL=http://54.251.165.129/api/v1`). 같은 릴리스에 팀원 #467(프리뷰 egress 세션별 접속 상한, 설정 3개 기본값 있음). 이슈 #429·#332·#413 종료. **남은 것**: #469 실측, Trusted Publisher 등록(사용자), FE login 문구 두 줄(FE 세션), `#344` 9-2(측정 선행), WRITE PAT 403 실측·Cloudflare(사용자). **미릴리스 없음**.
- 2026-10-18: **승인 안내 메시지 정리(#457)와 작업물 없이 마감한 태스크(#461)를 운영에 올렸다 — main 배포 완료 — PR #459 `99a0102` · #463 `1f229c1`.** #457: 승인 대기 채팅 메시지에서 카드와 겹치는 줄·원시 enum 을 빼고 `ApprovalTypeLabel`(FE `approvalCopy.ts` 제목과 같은 문구) 한 줄로 바꿨다. #461: 시스템이 `REPOSITORY_BINDING` 승인을 닫아(프리뷰 회수·7일 방치) 작업물이 사라진 태스크에는 `AGENT_RESULT` 를 붙이지 않고(`RepositoryBindingGate.closedWithoutArtifact`), 마감 안내는 새 kind `TASK_CLOSED` 로 남긴다 — 사용자가 직접 거절한 경우는 결과를 그대로 낸다. DB·FE 변경 없음(FE 는 모르는 kind 를 기본 무게로 그린다). **#401 운영 확인 완료**(승인 #49, 10-15 19:39 `CANCELLED`, 태스크 `DONE`). 이슈 #429·#332·#413 은 코드·main 기준으로 끝난 것을 확인하고 닫았다. **남은 것**: 실제 WRITE PAT 로 403 실측(사용자 토큰 필요), npm 배포(#451, 보류 — `@qeploy` 스코프 선점은 사용자), `#344` 9-2(측정 선행), Cloudflare 라우팅(사용자), BYOK 모델이 결과 요약을 영어로 쓰는 문제(범위 밖, 미등록), `TASK_CLOSED` 화면 확인(FE, 자연 발생 시). **미릴리스 없음**.
- 2026-10-15: **WRITE PAT 가 브라우저와 같은 쓰기 권한이던 구멍을 막았다(#453) — main 배포 완료 — PR #455 `aeea6a6`.** PAT 쓰기는 허용 목록 5개(배포 생성·재시도, 환경변수 추가·수정, 도메인 추가)만 통과, 승인·토큰 발급/폐기·AI 키·클라우드 연결·삭제는 403. 목록은 `JwtAuthenticationFilter.PAT_WRITABLE`, agent-tools 클라이언트와 테스트로 대조. FE: MCP 안내 "준비 중" 덮개 운영 반영(FE #128), 주석 PR FE #130 사용자 머지 대기. **남은 것**: dev/운영에서 실제 WRITE PAT 로 403 확인(사용자 토큰 필요, 미실측), npm 배포(#451, 보류 결정), ~~FE #401 화면 확인~~ → 10-15 운영 확인, ~~`unhakjace` 설치 재승인(#414)~~ → 14:58 재승인 확인(probe `어긋난 설치 0개`), #414 종료. **미릴리스 없음**.
- 2026-10-04: **SSE 끊김 ERROR·docker-java 핀·App 권한 실측을 운영에 올리고, 자격 실패가 조용히 묻히던 것을 고쳤다 — main 배포 완료 — PR #436 `90338cd`(#423 #425 #414) · #439 `cb00d87`(#429 B안) · #444 `31d2d0f5`(#429 A안) · #447 `0ad2b0d1`(배포 경로 감지) · #449 `b221d137`(문서). **미릴리스 없음**.

  **다음 세션이 볼 것**: 코드로 할 것은 비어 있다. 남은 셋은 ~~①계정 `unhakjace` 설치 재승인/제거~~ 10-15 해결 ②Cloudflare 라우팅 — 장애 아니고 품질 문제(`colo=LAX`·`loc=KR`, 사용자) ③`#344` 9-2(측정 선행, 권하지 않음). `#413` 토큰 전환은 **하지 않기로** 결론났다(`docs/pending-actions.md` §0-1).

  **오늘 네 번 "전제가 틀렸다" 가 나왔다** — `#332`·`#344`·`#154` 는 끝난 일을 안 끝났다고 기록하고 있었고, `#413` 은 축소 대상이 엉뚱했다(컨테이너는 사용자 OAuth 토큰을 쓴다). 전부 **이슈·문서를 먼저 읽고 코드를 나중에 본** 탓이고, `#154` 는 그 때문에 사용자에게 불필요한 결정을 물었다. **이슈·문서보다 코드가 먼저다.**

  **#423** SSE 를 보던 브라우저가 떠나면 `AsyncRequestNotUsableException` 이 catch-all 에 걸려 `ERROR Unexpected error` 로 남았다. 반환형 `void` 가 핵심이다 — 이 예외는 "응답을 더 쓸 수 없다" 는 뜻이라 `ResponseEntity` 를 돌려주면 죽은 응답에 쓰려다 2차 실패를 낸다. **결함이 로그 레벨이므로 테스트도 로그를 본다**(`ListAppender`). 그리고 단위 테스트가 증명하지 못하는 것이 하나 남아 있었다 — 죽은 응답에 정말 아무것도 쓰지 않는가. 죽은 응답은 목으로 만들 수 없어서 **실제 Tomcat 에 소켓을 붙이고 `SO_LINGER=0` 으로 RST** 를 보냈다(`ClientDisconnectRealSocketIntegrationTest`). 되돌림 세 방향 전부 확인.
  **dev 에서 "ERROR 0" 은 증거가 아니었다.** 기저율이 11시간에 2건이고 둘 다 FE 가 앱을 쓰는 창 안이었다 — 끊김이 아예 없었던 것과 구별되지 않는다. dev 에 매달리다 접었고, CI 안에서 영구히 도는 쪽이 더 나은 자리였다.

  **#425 는 `#413` 이 만든 드리프트다.** `com.github.dockerjava.core.command: WARN` 핀 주석이 "남은 것은 프리뷰 DB 비밀번호" 라고 말하는데 **이제 GitHub 토큰도 그 exec env 를 탄다.** 누출은 없다(우리 로거는 command 만 찍고 핀이 reflection 덤프를 막는다) — 즉 **설정 한 줄이 비밀을 막고 있었고** 그걸 지키는 건 `AGENTS.md` 의 한 문장뿐이었다. `DockerJavaLoggerPinTest` 를 넣었다. **`isDebugEnabled()` 가 false 인지만 보는 검사는 아무것도 증명하지 않는다**(기본 INFO 면 핀 없이도 false) — 상위 로거를 DEBUG 로 내려 위협 상황을 만들고 자식이 조용한지 본다.

  **#414** "현재 권한은 대시보드에만 있다" 가 틀렸다 — `GET /app`·`GET /app/installations` 가 돌려준다(`GithubAppPermissionProbeIntegrationTest`, `-Dgithubapp.it=true`). **`checks` 권한 + `check_run` 구독이 불필요로 확정**됐다(`src/main` 에 Checks API 호출 0건, `WebhookEventHandler` 에 `check_run` case 없음). 그리고 이 이슈의 경고가 거꾸로였다 — **권한 제거는 즉시 적용되고 재승인이 필요 없다.** 재승인이 필요한 쪽은 추가다.
  **App 등록은 둘이고 설정은 동일하다**(대시보드 직접 확인) — dev `dvely-test-app`(개인) / 운영 `dvely-github-app`(org `Dvely`). 웹훅 URL 이 각각 dev·운영을 가리켜 등록이 둘임을 증명하고, 권한 8개·이벤트 4개는 글자 하나까지 같다. **둘이 동시에 참이라 "같게 처리했으니 한 번만 끄면 된다" 가 성립하지 않는다.** 운영 설치는 깨끗하다(8개 전부 허용, 보류 없음, 저장소 2개 한정).
  **여기서 두 번 넘겨짚었다** — ①"대시보드에만 있다" ②"`GITHUB_APP_ID` 가 환경변수에서 오므로 등록이 갈린다"(환경변수라는 사실은 값이 다르다는 뜻이 아니다). ②는 결론만 맞았다. 사용자가 "운영·개발 똑같이 처리했다" 고 되짚어 준 덕에 다시 쟀다.

  **#429** 저장된 임시 AWS 자격이 만료되면 연결이 영원히 "연결됨" 으로 남고 배포가 전부 403 으로 죽었다. **장치는 이미 양쪽에 있었다** — 분류기(`ExpiredToken → INVALID_CREDENTIAL`)와 표시 자리(FE DTO) 모두. **그 사이가 끊겨 있었다**: 분류기 시그니처가 `StsException` 전용이라 실제 작업의 `CloudFrontException` 이 닿지 못했다. `AwsCredentialFailureReporter` 를 새로 두고 고아 스윕 둘에서 부른다.
  **두 환경에서 errorCode 가 달랐다** — 로컬 `InvalidClientTokenId`("invalid") / dev `ExpiredToken`("expired"). SDK v2 의 예외 메시지에는 errorCode 가 없어 로그만으로는 알 수 없었고, **하나만 넣었으면 한쪽을 놓쳤다.** dev 검증에서 또 한 번 속았다 — 머지 직후 본 "Deploy 성공" 이 **이전 커밋** 것이었고 앱은 아직 재시작 전이었다(SHA 대조로 잡았다).

  **남은 것**: `#429` A안(임시 자격 입력 거부)은 제품 결정. `checks`+`check_run` 제거는 **두 등록 각각**(영향 0). `#413` 의 남은 항목(installation 토큰 축소)은 **전제가 틀렸다** — 컨테이너에 들어가는 것은 사용자 OAuth 토큰이라 installation 을 좁혀도 노출이 줄지 않는다. 진짜 축소는 컨테이너에 installation 토큰을 주는 것이고, 운영 설치가 `selected` 라 새 저장소 흐름이 깨진다(`docs/pending-actions.md` §0-1). `#344` 는 9-2 만 남았고 측정 없이 권하지 않는다(제목이 지목한 STS·ECR 은 이미 끝났다). `#332` 는 구현·실측 완료(다만 userns 가 꺼져 있어 컨테이너 uid 1000 = 호스트 `ubuntu`). **`#154` 는 이미 끝났다**(PR #220, 2026-09-04) — 프록시를 유지하고 `httpsEnforced` 를 실제 https 프로브로 상향 보정하며 `certificateStatus` 는 GitHub 관점으로 둔다. 이슈만 안 닫혀 있었고, 내가 본문만 읽고 사용자에게 A/B 결정을 물었다. **오늘 같은 형태를 세 번 봤다**(#332 `미구현` 표기 · #344 제목이 끝난 일 지목 · #154) — 이슈·문서보다 코드가 먼저다. Cloudflare 3단계는 여전히 대시보드·콘솔.

- 2026-10-01: **컨테이너 git 자격을 파일에서 env 로 옮기고, 배포 스코프 누출을 막고, 로그 신호 두 개를 바로잡았다 — main 배포 완료(#413 PR #418·#419, #414 PR #420, #415 PR #416, AiProvider 주석 PR #421 → 릴리스 `340e8a7`). `#423`·`#425` 는 develop**.

  **#415** `BackendDeployRunner` 가 `findByProjectIdOrderByScopeAscKeyAsc(projectId)` 로 **모든 스코프**를 끌어와 PREVIEW 변수가 운영 배포에 섞여 들어갔다. `EnvironmentValueResolver.resolve(projectId, PRODUCTION)` 로 바꿨다. **내가 처음 쓴 진단이 틀렸다** — `state.md` §3 에 "`PRODUCTION` 주입이 아예 없다"고 적었는데(`resolve()` grep 하나로), 주입은 있고 **포트를 우회**하고 있었다. "연결되지 않았다"와 "연결됐지만 틀렸다"가 같은 관측으로 보인다.

  **#413** 컨테이너 안의 `/tmp/.git-credentials` 를 없애고 env + 인라인 credential helper 로만 넘긴다. git 의 `credential.helper` 가 `!` 로 시작하면 **셸 명령으로 실행**되므로 env 를 읽을 수 있다 — 파일이 필요 없다. 프리뷰 컨테이너는 사용자 코드를 돌리므로(`npm install` 의 postinstall) 거기 남는 자격 파일은 그 코드가 읽을 수 있다. `npm install` 을 자격 구간 **밖으로** 뺀 것도 같은 이유다.
  `authed()` 가 `git clone` → `git -c credential.helper='…' clone` 으로 바꾸므로 **`"git clone"` 이 더는 연속된 부분문자열이 아니다** — 리터럴을 보던 테스트 5개가 깨졌다. 호출부 16곳에는 목이 아니라 **진짜 `ContainerGitCredentials`** 를 줬다(목은 람다를 건너뛰어 아무것도 안 지킨다).
  FE 세션과 dev 에서 함께 검증했다(10:27~10:36) — 프리뷰 SHA `661bdc8ecfbc` → `5a2b65672a4e`, 감사 로그 29→30, 실제 컨테이너에 자격 파일 없음, `exitCode=128` 0건, FE 가 프리뷰 DOM 에서 `© 2026 오늘의 할 일` 렌더를 확인(= "성공했는데 결과가 빈" 경우가 아니다).
  **관측 장치가 먼저 고장 났다.** `^qeploy-preview-[0-9a-f]` 로 컨테이너를 골랐는데 `e` 가 16진수라 `qeploy-preview-egress`(프록시)가 걸렸다. 5분간 그것을 보며 `cred=없음` 을 185번 찍었다 — **넓은 필터는 0건이 아니라 그럴듯한 값을 계속 낸다.** 진짜 컨테이너는 `exciting_hertz` 였고, FE 의 지적으로 `docker ps` 전체를 보고서야 알았다.

  **#421** "GLM 은 엄밀히는 BYOK 가 아니다"라고 답했는데 **틀렸다.** 근거로 삼은 `AiProvider` enum 주석이 낡은 것이었고, 사용자가 "A도 내 키 올려놓은 형식일텐데"로 되짚어 줬다. `UserAiKeyResolver:38` 이 "서버 키로 도는 경로는 없습니다"라고 적고 있다(`#365` 가 서버 키 경로를 없앴다). 주석을 고쳤다.

  **#423** SSE 를 보던 브라우저가 떠나면 `AsyncRequestNotUsableException` 이 catch-all 에 걸려 `ERROR Unexpected error` + 스택트레이스로 남았다. 실측하니 **dev ERROR 2건이 전부 이것**이고 운영은 3건 중 1건이다(나머지 둘은 `WebhookService` 의 낙관적 락 재시도로 의도된 기록). **정상 동작이 ERROR 를 만들면 ERROR 수를 건강 신호로 쓸 수 없다** — 이 세션이 줄곧 그렇게 써 왔다.
  반환형 `void` 가 핵심이다. 이 예외는 "응답을 더 쓸 수 없다"는 뜻이라 `ResponseEntity` 를 돌려주면 죽은 응답에 쓰려다 2차 실패를 낸다. Tomcat 의 `ClientAbortException` 은 **넣지 않았다** — 원인 체인 안에서만 보였고 단독으로 온 적이 없어, 넣으면 관측하지 않은 경로를 위한 추측 코드가 된다.
  **결함이 로그 레벨이므로 테스트도 로그를 본다**(`ListAppender`). 되돌림을 두 방향으로 했다 — 핸들러를 빼면 content 단정이(500 본문), 레벨만 `ERROR` 로 바꾸면 로그 단정이 각각 잡는다. 조용화가 번지지 않았음은 반대 방향으로 따로 묶었다(끊김 아닌 예외는 여전히 ERROR + 500).

  **#425 는 `#413` 이 만든 드리프트다.** `application.yaml` 의 `com.github.dockerjava.core.command: WARN` 핀 주석이 "코딩 에이전트는 env 를 비웠고 남은 것은 프리뷰 DB 비밀번호"라고 말하는데, 이제 **GitHub 토큰도 그 env 를 탄다.** 누출은 없다 — 우리 로거는 `command` 만 찍고, 핀이 docker-java 의 reflection 덤프를 막는다. 즉 **설정 한 줄이 비밀을 막고 있고** 그것을 지키는 것은 `AGENTS.md` 의 "풀지 말 것" 한 문장뿐이었다.
  `DockerJavaLoggerPinTest` 를 넣었다. **`isDebugEnabled()` 가 false 인지만 보는 검사는 아무것도 증명하지 않는다** — 기본 INFO 에서는 핀이 없어도 false 다. 그래서 상위 로거를 DEBUG 로 내려 위협 상황을 만들고 자식이 조용한지 본다. `CodingAgentContainerRunner` 는 같은 위험을 **반대로**(파일 스테이징) 막는다는 교차 참조도 남겼다 — 둘 다 근거가 있다.

  **곁가지**: `ResultApprovalGate` 의 TTL hold 가 `#376` 에서 들어간 것을 dev 로그로 재확인했다(태스크 `590afc5140b7`, 10:35:02 → `until=16:35:02`). 내 메모가 "결과 승인에는 hold 가 없다"로 낡아 있어 고쳤다.
  `OrphanCloudFrontSweeper` 가 `connectionId=2` 로 **매시간** 403(`security token ... is expired`)을 WARN 으로 남긴다. 구조는 정상이다(연결별 try/catch, 다음 주기 재시도). 그 연결의 자격이 만료된 임시 자격이고, `findAllByProvider` 가 `CloudConnectionStatus` 를 **거르지 않는다** — 못 쓰는 연결이 영구 소음을 만든다. 연결 2의 실제 상태 확인은 DB 자격이 필요해 멈췄다.

  **남은 것** — Cloudflare 세 단계는 여전히 대시보드·콘솔 작업이다. `#401` 의 `REPOSITORY_BINDING` 화면 문구는 미검증(저장소 미연결 프로젝트 + 6시간 대기가 필요). `#413` 의 installation 토큰 범위 축소(= `#414` 축소의 선행 조건, `getRepositoryAccessToken:304` 이 사용자 토큰을 우선하고 installation 으로 폴백한다)와 `#414` 의 대시보드 칸은 남았다.

- 2026-09-30: **`previewUrl` 이름 충돌을 3단계로 끝내고, 성공한 작업이 취소로 뒤집히던 것을 고쳤다 — main 배포 완료(#392 PR #403, #401 PR #402, 릴리스 PR #404 `bdb0967`). `#405`(이력 백필, V66)는 develop**.

  **#392** 같은 `previewUrl` 이름이 세 응답에 있고 계약이 셋이었다 — access 는 최신이고 열리고, 세션 응답은 최신이지만 쿠키 없이는 **401**, 태스크 응답은 낡은 스냅샷이라 회전 뒤 **404**. 착수 전 내 가정("하나만 유효하고 나머지는 낡는다")이 틀렸다. 세션 응답은 `grantAccess` 가 `rotateAccess` 로 저장된 `publicUrl` 을 갱신하므로 낡지 않는다. **"같은 이름, 서로 다른 계약 셋"** 이 정확한 정리다.
  3단계를 FE 와 순서 맞춰 밟았다 — ① BE 가 `previewCreated` 추가(옛 이름 병행, 운영) → ② FE 가 이전(`Dvely_FE#121`) → ③ BE 가 옛 이름 제거. **①이 운영에 없는 상태에서 ③을 올리면 FE 는 양쪽 다 없는 상태가 된다**(FE 는 main 머지가 곧 프로덕션이다).
  **여기서 내가 잘못 안내했다.** ①을 develop 에 올린 직후 FE 에 "언제든 ②를 넣으셔도 됩니다"라고 전했는데 운영에는 없었다. FE 가 잡아 줬다. 그 값을 쓰는 자리가 폴링 조기 중단이라 **오류가 나지 않는다** — 프리뷰가 생겨도 안 멈추고 태스크 종료까지 폴링하며 화면은 조금 늦게 갱신되는 것처럼 보인다. **이 이슈가 고치려던 종류의 잘못을 고치는 과정에서 만들 뻔했다.**
  이름은 `previewReady` 가 아니라 **`previewCreated`** 다. 근거 컬럼 `agent_run.preview_url` 을 비우는 코드가 없어 회수 뒤에도 값이 남으므로 `true` 가 "지금 볼 수 있다"를 뜻하지 않는다. 결론은 "다 없애자"가 아니라 **"한 곳에만 둔다"** 이고, 계약 테스트가 양쪽(앞 둘에는 없음 / access 에는 있음)을 지킨다 — 지우는 수정은 되돌려도 테스트가 안 깨지므로 record 컴포넌트의 **부재를 직접 단정**했다.

  **#401** `REPOSITORY_BINDING` 승인 대기 중 프리뷰가 회수되면 **이미 성공한 CODE 작업이 `CANCELLED` 로** 기록됐다. `ApprovalCommandService:215` 가 이미 "`cancelTaskCascade` 를 태우면 멀쩡히 끝난 작업이 `CANCELLED` 로 뒤집힌다"고 적어 놓았는데 두 스윕이 정확히 그것을 태우고 있었다. `RepositoryBindingGate` 가 `RESULT` 와 같은 `WAITING_RESULT_APPROVAL` 을 쓰므로 상태로는 가를 수 없어 **승인 타입으로** 갈랐다. `#380` 을 넣을 때 놓친 구분이고, 그때 "기존 7일 스윕도 구분하지 않으니 일관성은 맞다"고 적었다 — **둘 다 틀린 것이 일관성은 아니다.** 운영 영향: 이 버그가 만든 잘못된 문구는 **운영에 0건**(dev 3건)으로, 실사용자에게 닿기 전에 잡혔다.

  **#405** `#391` 이전 이력에 죽은 preview 링크가 남아 있었다(FE 가 발견). 운영 8건·대화 6개·사용자 2명. **순진한 `LIKE '%- preview:%'` 가 멀쩡한 줄을 파괴할 뻔했다** — 콜레이션이 `utf8mb4_unicode_ci` 라 상태 표시의 `- Preview: 실행 중인 preview 없음` 이 함께 걸렸다(처음 센 값이 9건이었던 이유). 정규식이 `https?://` 를 요구하도록 고쳤고, **짝 테스트로 "매치 근거는 대소문자가 아니라 URL"임을 고정**했다(앞쪽만 있으면 "대문자라서 안 걸렸다"로 읽힌다). 드라이런에서 8건 모두 **정확히 117자**씩 제거되고 연속 개행이 새로 생기지 않는 것(전 9건 → 후 9건)까지 운영 데이터로 확인했다.

  **검증 총계** 1778건 통과. 역검증 — `#401` 3건(타입 분기/타입 검사/상태 가드), `#392` 1건, `#405` 2건.

  **곁가지**: 로컬 브랜치 94개를 정리했다. `git branch --merged` 만 믿으면 안 된다 — **squash 머지는 새 커밋을 만들어 머지로 보이지 않으므로** 최근 브랜치 6개가 목록에 없었다. `git cherry` 로 내용 포함을 하나씩 확인하고 브랜치→SHA 매핑을 남긴 뒤 지웠다. 원격 113개는 공유 자원이라 손대지 않았다.

  **Cloudflare 는 나흘째**다(09-23 HKG → 09-25 ATL 실패율 67% → 09-26 SJC 9/15). 코드로 못 고친다. ①Tiered Cache ②AWS 보안그룹 ③**오리진 서울 이전** 순서이며 전부 대시보드·콘솔 작업이다.

- 2026-09-26: **템플릿 카탈로그가 FE 전체의 단일 장애점이 됐고, 그 두 구멍을 막았다 — develop (#395 PR #396·#397, V65). 릴리스 남음**.
  발단은 `Dvely_FE#117`(`41a20f3`)이 프로덕션에 들어가면서 FE 의 더미 템플릿 목록이 사라진 것이다. 이제 **랜딩·갤러리·홈 탐색·생성 미리보기·프롬프트 얹기 다섯 화면이 전부 `GET /api/v1/templates` 하나만 본다.** 예전에는 실패해도 갤러리만 깨졌다.

  **① 재시작마다 cold start 였다.** 캐시가 `private volatile Snapshot` 이라 메모리에만 있었고 **배포가 곧 그 순간**이다. `request-timeout: 5s` 안에 GH Pages 가 답하지 못하면 503 이다. 성공 갱신을 `template_catalog_snapshot`(단일 행, V65)에 남기고 cold start 에서 네트워크가 실패했을 때만 복원한다. 복원 조건 셋 — 출처 URL 일치 · 나이 ≤ `snapshot-max-age`(기본 24h) · 스킴 재검사. 하나라도 어긋나면 예전처럼 503 이다.
  **jar 에 폴백 카탈로그를 심는 안은 일부러 뺐다.** 낡은 목록을 보여주면 없어진 템플릿을 고르게 되고, `TemplateCatalogGuard` 는 같은 스냅샷을 읽으니 통과시켜 씨딩에서 깨진다 — "고를 때는 200, 만들 때는 실패"는 그 guard 가 존재하는 이유 그 자체다.

  **② 카탈로그의 URL 을 아무도 검사하지 않았다.** 외부 JSON 을 바로 역직렬화해 통과시키고 검사는 "비어 있나" 하나였다. FE 가 `demoUrl` 을 iframe `src` 에, `thumbnailUrl` 을 `img src` 에 넣는다. 수신 지점에서 `http(s)` 를 확인하고, **나쁜 템플릿 하나를 빼지 않고 문서를 거부**해 stale-while-error 에 맡긴다 — 조용히 빼면 카탈로그를 고친 사람은 자기가 무엇을 잘못했는지 모른 채 그 템플릿이 사라진 것만 본다.
  `sourceUrl` 은 **이미 안전했다** — 셸 `curl` 에 들어가는 자리라 `^https://[A-Za-z0-9._~:/-]+\.tar\.gz$` 가 **소비 지점**에 걸려 있다. 가장 위험한 자리가 가장 잘 막혀 있고 브라우저로 나가는 둘이 비어 있었다. 싱크의 좁은 검사를 수신 지점으로 옮기거나 느슨하게 복제하지 않았다.

  **`@Transactional` 을 붙여 한 번 틀렸다.** `save` 에 붙였더니 커밋을 프록시가 메서드 **밖에서** 하므로 플러시 실패가 `try/catch` 를 지나쳐 올라가고, cold start 면 **네트워크가 성공했는데도 503** 이 된다 — 보조 장치가 본 기능을 죽인다. 게다가 **단위 테스트에는 프록시가 없어 붙인 채로도 통과한다**("저장 실패가 서빙을 막지 않는다" 테스트가 그렇게 거짓 통과했다). 트랜잭션을 빼고 `repository.save` 하나(merge)로 바꾸고, **애노테이션 부재를 직접 단정하는 테스트**로 고정했다.

  **검증**: 전체 1762건 통과. **역검증 6건** — 스킴 검사 제거 3건 / 복원 호출 제거 2건 / 저장 호출 제거 5건 / 나이 상한 제거 1건 / 출처 검사 제거 1건 / `@Transactional` 재부착 1건. 나이·출처는 store 안에 있어 클라이언트 쪽 되돌리기로는 **엉뚱한 이유(NPE)로** 실패했으므로 그 둘만 따로 떼어 단정 실패로 잡히는 것까지 봤다.
  복원 왕복은 목이 아니라 **진짜 Jackson + 실제 MySQL** 을 태운다(PR #397). 복원은 평소에 돌지 않고 **정작 필요한 순간에만** 도는 코드라 조용히 깨져 있으면 아무도 모른다. 민감도도 확인했다 — `fetched_at` 을 `datetime(6)` → `datetime` 으로 깎으면 실패한다(`ddl-auto: validate` 는 이 차이를 못 잡는다).
  그 민감도 확인에서 **거짓 통과를 한 번 봤다** — "0건 실패"가 나왔는데 실은 gradle 이 실패하고 내가 직전 실행의 XML 을 읽고 있었다. **실패 수만 세면 "안 돌았다"와 "전부 통과"가 같은 값으로 보인다.**
  **dev 실측**: `flyway V65 success` · 스냅샷 행 `payload=17272B · 17종` · 출처 URL 일치 · 카탈로그 갱신 로그 정상 · ERROR 0.

  **`#391` 은 운영 배포 완료**(PR #394, `01a5109`). 승인 메시지에서 죽는 preview 링크를 뺐다 — 배포된 jar 에서 두 게이트 클래스의 URL 리터럴 0개를 직접 확인했다. 뿌리인 이름 충돌은 **`#392`** 로 떼고 FE 와 3단계 순서를 합의했다(BE 새 이름 추가 → FE 이전 → BE 옛 이름 제거). **`previewUrl` 은 계약이 셋**이고 셋의 실패 코드가 다르다 — access 만 열리고, 세션 응답은 쿠키가 있을 때만(**401**), 태스크 응답은 낡은 스냅샷(**404**)이다. ⚠️ `require-access-cookie` 가 **dev `false` / 운영 `true`** 라 **dev 검증은 반드시 통과한다.**

  **`#318` 은 이제 닫을 수 있다** — BE 는 끝났고 FE 갤러리도 프로덕션에 나갔다(`#115` `#117`).

  **Cloudflare 는 사흘 연속이다.** 릴리스 직후 헬스가 522(46초)로 떨어져 같은 시점에 두 경로를 나란히 쟀다 — **오리진 15/15 ~10ms · 엣지 9/15(colo=SJC)**. 배포 탓이 아니고 코드로 못 고친다. 순서는 ①Tiered Cache ②AWS 보안그룹 ③**오리진 서울 이전**이며 전부 사용자 손이 필요하다.

- 2026-09-23: **승인 대기 중 작업물이 사라지던 데이터 유실을 막고, 남은 승인을 닫는다 — main 배포 완료(#376 PR #379, #380 PR #382)**.
  발단은 전날 SSE 검증용으로 돌린 태스크가 **결과 승인 대기 진입 정확히 30분 뒤 프리뷰째 사라진 것**이다. 프리뷰 TTL 은 게이트웨이 접근마다만 `touch` 되는데, 승인 카드만 보는 사용자는 프리뷰를 열지 않는다. 저장소 연결 승인에는 2026-08-18 사고 뒤 hold 가 들어갔지만 **결과 반영 승인에는 없었다** — 같은 사고가 경로만 바꿔 남아 있었다.

  **#376** `holdForBindingApproval` → `holdForApproval` 로 일반화해 `ResultApprovalGate` 에서도 부른다. 설정 키도 `preview.approval-hold` 로 맞췄다(운영·dev 어느 쪽도 이 환경변수를 설정하지 않는 것을 서버에서 확인하고 바꿨다).

  **#380** `LostPreviewApprovalSweeper` 가 `WAITING_RESULT_APPROVAL` 중 살아 있는 프리뷰가 없는 것을 닫는다. `PreviewProperties` javadoc 이 "회수되면 `ApprovalCommandService` 가 사유를 말하며 닫는다"고 적고 있었지만 **그런 코드가 없었다** — 같은 문단의 다른 문장도 같은 이유로 틀려 있었다. 이제 참이 된다.
  후보를 `WAITING_RESULT_APPROVAL` 로만 좁히는 것이 핵심이다. **`WAITING_APPROVAL`(계획 승인)은 CODE 실행 전이라 프리뷰가 아예 없어서, 같이 묶으면 모든 계획 승인이 즉시 취소된다.**

  **검증은 전부 실태스크가 남긴 상태로 했다.** hold → 만료 → 정리가 한 태스크(`8aba2099528a`)에 이어져 담겼다 — 승인 진입 15:32:39 에 `expires_at` 이 21:32:39(정확히 +6시간)로 밀리고, 16:11 게이트웨이 접근에도 `keepFurther` 가 만료를 앞당기지 않았고, 21:32:57 에 `EXPIRED`, 21:34:51 에 스윕이 닫으며 "6시간 동안…" 문구를 남겼다. **인위적으로 조건을 만들려던 계획(dev hold 를 5분으로)은 no-op 함정을 품고 있었다** — hold 는 만료를 뒤로만 미루므로 `hold < TTL` 이면 아무 일도 안 일어난다. 실제 사용을 기다린 편이 더 나은 증거였다.

  **#372**(인증된 호출에서 없는 경로가 404 대신 500) 도 운영에서 확인했다. 시큐리티에 `"/api/v1/previews/**"` 가 `permitAll` 이라 **인증 없이도** 미매핑 경로가 `NoResourceFoundException` 까지 간다 — `GET /api/v1/previews` → 404 `NOT_FOUND`, 로그는 `WARN` 한 줄, `Unexpected error` 0건.

  **남은 운영 이슈 하나는 우리 코드가 아니다.** Cloudflare 가 이 존에 대해 한국 사용자를 점점 먼 엣지로 보낸다 — 아침 HKG 0.120s → SEA 0.32s → **LAX 평균 1.037s(최대 2.951s)**. 같은 회선에서 `cloudflare.com` 은 ICN 을 주고, 오리진 직접은 5/5 가 0.29~0.33s 로 평평하다. **Tiered Cache(대시보드)가 미적용이다.** `HTML 캐시는 건드리면 안 된다` — 배포가 트리 통째 교체라 엣지의 옛 `index.html` 이 이미 지워진 해시 자산을 가리킨다. 순서는 ①Tiered Cache ②배포가 구버전 자산을 잠시 남기도록 ③그 뒤 HTML 캐시 검토다.

- 2026-09-22: **운영 느림·끊김의 원인을 구간별 실측으로 규명하고 셋 다 고쳤다 — main 배포 완료(#370 #372, PR #374)**.
  시작은 "서버가 느려졌다 빨라졌다" 였다. 구간을 갈라 재니 **오리진은 20/20 편차 ±10ms 로 평평**한데(load 0.08) Cloudflare 경유만 0.085~1.43s 로 튀었다 — 앱도 JVM 도 아니었다.

  **① nginx 설정 드리프트.** 운영 `/api/` 에 `proxy_read_timeout` 이 없어 기본 60초였다. **dev 에는 3600초로 주석까지 달려 있었다** — 서버 설정이 레포 밖에 있어 한쪽만 고쳐진 채 아무도 못 봤다. 정적 자산에는 `Cache-Control` 이 아예 없어 Cloudflare 기본 4시간만 잡혔고, 297KB 번들을 4시간마다 싱가포르에서 다시 끌어왔다. `/assets/` 에 `immutable`, `/index.html` 에 `no-cache`, `/api/` 에 dev 와 같은 SSE 설정을 넣었다(백업 `dvely.bak-20260922-113300`).

  **② 그것만으로는 절반이었다(#370).** `AgentEventStreamService` 가 이벤트가 있을 때만 `send()` 해서, `afterEventId` 가 최신 커서인 재연결은 **응답 헤더조차 안 나갔다**. 운영 로그가 `afterEventId` 로 정확히 갈린다 — `=0` 은 replay 덕에 200, `=190` 은 `while reading response header from upstream` 으로 504. **첫 연결은 되고 재연결이 죽는 구조**였고, FE 는 연속 3회 실패로 폴링에 내려앉은 뒤 그 태스크 동안 복구하지 않아 사용자가 25분간 빈 폴링을 봤다(로그 비율 폴링 122 : 스트림 12). 열자마자 주석 프레임 1회 + 유휴 15초 반복으로 고쳤다.

  **③ 곁가지로 나온 진짜 버그(#372).** `NoResourceFoundException` 핸들러가 없어 인증된 호출의 오타 경로가 404 가 아니라 **500** 이었다. FE 세션이 그 500 을 "서버가 터졌다"로 읽고 시간을 버린 것이 발견 계기다.

  **검증**: 전체 1719건 통과. 두 변경 모두 **수정을 되돌려 테스트가 실제로 실패하는지 확인**했다(하트비트 3건, 404 는 `expected:<404> but was:<500>`). dev 에서 사고 조건을 직접 만들어(`afterEventId` 를 마지막 이벤트 이후로) `+00s~+61s :hb`, 75초 유지, nginx 200, timeout 0건 — **수정 전 그 자리는 0바이트였다.**

  **FE 협업**: `Dvely_FE` 세션과 교차 검증했다. FE 는 `EventSource` 가 아니라 `fetch`+`getReader()` 를 쓰므로 `Last-Event-ID` 지원은 불필요로 정리했고, 주석 프레임은 `spring-webmvc` jar 를 직접 열어 `:hb\n\n` 임을 확인해 FE 변경 0건을 확정했다. FE 쪽에서는 별건으로 `enabled` 토글마다 커서가 0 으로 되돌아가던 버그를 고쳤다(FE #106) — dev 로그에서 재연결 커서가 `941` 로 이어지는 것을 확인했다.

  **남은 것**: Cloudflare Tiered Cache 는 대시보드 작업이라 미적용. 그리고 **엣지 선택이 지연의 지배 변수**다 — 오전엔 HKG(0.120s)/NRT(0.223s) 였는데 21시경 같은 애니캐스트 IP 가 **SEA(시애틀)** 로 바뀌어 0.32s 가 기본이 됐다(cloudflare.com 은 같은 회선에서 ICN). 오리진이 싱가포르인 한 이 변동은 남는다.

- 2026-09-21: **문서 정합 정리 — 빠져 있던 절 3개와 번호 충돌 해소**.

  `state.md` 에 **§4.22 가 둘**이었다(PAT #304 와 템플릿 #318). "§4.22 를 보라" 가 두 곳을 가리키는 상태라 템플릿을 **§4.29** 로 옮겼다 — `api.md` 에서 같은 일이 한 번 있었고(Template 과 ApiToken 이 §17 충돌) 그때 밀어서 해결한 것과 같은 처리다.

  빠져 있던 절을 채웠다: **§4.30 프리뷰 컨테이너 node 실행**(#332 1~3단계 — 그때 `connection.md`·ROADMAP 만 갱신하고 `state.md` 절을 안 만들었다), **§4.31 AI 모델 설정 검사기**(#362), **§4.32 AI 실행을 사용자 키로만**(#364/#365).

  **#365 는 문서를 하나도 갱신하지 않았다.** 코드 실측으로 정리해 넣었다 — `aiProvider` 가 `@NotNull` 이 됐고(깨뜨리는 변경), `application-{dev,prod}.yml` 에서 벤더 `api-key` 가 사라졌으며, `src/main` 의 `getApiKey()` 호출은 전부 `aiaccount` 안이라 배포 설정으로 떨어지는 갈래가 없다. `api.md` 의 메시지 생성 계약과 `connection.md` 의 모듈 표·키 경로에 반영했다.

  **⚠️ 운영에 죽을 예정인 키가 남아 있다.** 9/18 릴리스 때 넣은 `QEPLOY_AI_GLM_API_KEY`(와 기존 ANTHROPIC·OPENAI 키)는 **지금 운영(main)에서는 여전히 쓰인다** — #365 가 `develop` 에만 있기 때문이다. 다음 릴리스가 나가면 읽히지 않으므로, **그때 제거**해야 한다. 그 전에 지우면 운영이 깨진다. 모델·thinking 설정은 모델 카탈로그라 계속 쓰인다.

  **다음 릴리스 전 확인할 것**: `aiProvider` 필수화는 깨뜨리는 변경이다 — FE 가 이미 보내고 있는지(`Dvely_FE`), 키 미등록 사용자를 등록 화면으로 보내는 경로가 있는지 확인해야 운영에서 "메시지가 안 보내진다" 로 나타나지 않는다.
- 2026-09-21: **AI 실행을 사용자 본인 키로만 돌린다 — 서버 키 경로 제거**(Issue #364 / **PR #365 머지**, develop `4a31e78`). 마이그레이션 없음.

  **문제**: `qeploy.com` 공개 운영 중에 **로그인한 사용자의 AI 요청이 운영자 키로 실행되고 운영자 계정에 과금**됐다. 상한도 사용자별 할당도 없었다. FE(`Dvely_FE` #99)가 화면에서 서버 키 제공자를 걷어냈지만 서버는 여전히 받았다 — 브라우저 JWT 만 있으면 `curl` 로 부를 수 있었다.

  **고친 것**: 키를 구하는 경로를 `UserAiKeyResolver` 하나로 모았다. `src/main` 에서 `getApiKey()` 를 부르는 곳은 이제 거기뿐이고 배포 설정으로 떨어지는 갈래가 없다 — 이것이 "서버 키 경로가 없다"의 구조적 근거다. 라우터가 **호출자 본인 키를 바인딩한 포트**를 돌려주므로, 키는 포트를 만들 때 풀리고 미등록 사용자의 요청은 LLM 왕복을 시작조차 못 한다.

  **함께 고친 회귀 — 착수 시점에 운영은 이미 깨져 있었다**: FE #99 가 고를 수 있는 제공자를 코딩 에이전트로 좁혔는데 `LlmRouter` 가 `CLAUDE_CODE`·`CODEX` 를 예외로 떨어뜨리고 있었다. **사용자가 무엇을 입력하든 계획(DECISION) 단계에서 즉시 실패**하는 상태였다. 코딩 에이전트에 chat-completions 엔드포인트가 없다는 것이 이유였는데, 정작 그 CLI 가 읽는 키가 사용자가 이미 등록해 둔 벤더 키였다 — 이제 계획·채팅은 그 키로 chat-completions 를 타고 코드 생성만 CLI 가 맡는다.

  **깨뜨리는 변경**: `POST /conversations/{id}/messages` 의 `aiProvider` 필수화(생략 시 400) · 키 미등록 시 **모든** AI 경로가 `AI_CREDENTIAL_NOT_REGISTERED`(예전엔 코딩 에이전트만) · `GET /agent/ai-providers` 가 사용자 등록 키 기준(미등록이면 빈 배열) · 배포 실패 요약은 룰 기반 전용(`analysisSource` 항상 `RULE_BASED`).

  **검증**: 전체 **1,713 통과(실패 0)**. 가드 신설 — `LlmRouterByokTest`(코딩 에이전트가 계획·채팅을 탄다 · 사용자별 키가 섞이지 않는다) · `UserAiKeyResolverTest` · `LlmApiKeyIsolationTest` 확장(8명 × 25회 동시 호출로 본문의 사용자 표식과 헤더 키를 대조하고, `LlmRouter` 에 "첫 키를 캐시" 버그를 심어 실제로 실패하는 것까지 확인).

  **⚠️ 남은 운영 조치 — 순서를 지켜야 한다**: 이 변경은 `develop` 에만 있고 **운영(main)은 아직 서버 키로 돈다.** 그래서 ① **다음 릴리스(develop → main)가 나간 뒤에** 운영 pm2 에서 `QEPLOY_AI_*_API_KEY` 를 제거하고 ② 그다음 벤더 콘솔에서 그 키들을 폐기·재발급한다(공개 운영 중 노출 이력). **순서를 바꿔 릴리스 전에 지우거나 폐기하면 운영이 깨진다** — 위 항목의 경고와 같은 내용이다. ③ 기존 사용자에게 본인 키 등록 안내.

  **FE 후속**: FE 는 제공자 목록을 `models: []` 로 걸러 코딩 에이전트만 보여준다. **GLM 키만 등록한 사용자는 화면에서 고를 것이 없다**(GLM 은 코딩 에이전트 모드가 없다). API·MCP 로는 정상 동작하므로, 목록 필터를 "본인 키가 등록된 제공자"로 넓히는 것이 `Dvely_FE` 후속이다.

- 2026-09-18: **운영 서버 재개 — develop → main 릴리스 완료(PR #363)**. 운영은 9/3 빌드·DB V39 로 멈춰 있었고, 174 커밋과 **마이그레이션 25개(V40→V64)** 를 한 번에 반영했다.

  **결과**: 25건 전부 적용(실패 0, 3.5초), 데이터 보존(users 3 / projects 13), 기동 33초, ERROR 0, 프리뷰 기준 오리진 `https://qeploy.com` 정상. 외부에서 로그인 URL 발급·API 401·템플릿 카탈로그(17종) 확인.

  **파괴적 마이그레이션은 V62 하나였고 사전에 가드를 확인했다** — `pipelines`·`deployments` 에 행이 있으면 의도적으로 중단하는데 운영은 둘 다 0행이었다. 적용 후 두 테이블과 `users` 의 옛 컬럼 3개가 정상 제거됐다.

  **백업**: `dvely-prod-backup-20260918-101756.sql.gz`(286K) — 서버와 로컬 두 곳, md5 일치. 검증은 CREATE TABLE 31/31 · 완료 마커 · gzip 무결성으로 했다.

  **환경변수 정리도 함께**: `QEPLOY_AGENT_EXECUTOR_CORE_SIZE=2`/`MAX_SIZE=4`(RAM 3.8GB 에 프리뷰 컨테이너 1GB 상한이라 기본 4/8 은 과하다), `QEPLOY_AI_GLM_*`. 나머지 dev 전용 키들은 **운영에 옮길 필요가 없었다** — `gateway-base-url`·`frame-ancestors`·`require-access-cookie`·`bind-address` 모두 prod 프로파일 기본값이 이미 맞다(FE 가 게이트웨이와 같은 오리진이라 `'self'` 가 맞고, nginx 가 127.0.0.1:8080 으로 프록시한다).

  **설정 실수 두 건을 잡았다**: ① `ecosystem.config.js` 에 쉼표가 빠져 파싱이 깨져 있었다 — 앱은 예전 env 로 돌고 있어 증상이 없었고, 다음 배포에서야 "앱이 안 뜬다" 로 나타났을 것이다. ② `QEPLOY_AI_GLM_MODEL` 에 모델 두 개를 콤마로 넣었다(단일 값 자리다). 그 김에 **model 과 thinking-models 어긋남을 기동 때 경고**하도록 넣었다(PR #362) — 어긋나도 기동은 되고 요청 시 400 으로만 나타나, 설정한 사람과 증상 보는 사람이 다른 시점에 있는 형태였다.

  **남은 것**: 운영 프리뷰 e2e(로그인 필요), `qeploy-templates` 가 17종으로 늘어 있다(누가 추가했는지 확인 필요).

- 2026-09-15: **#332 4단계(egress 허용목록) 구현 — dev 에서 켜고 e2e 통과** (PR #360·#361). 이슈 전체(1~4단계)가 동작한다.

  **본문 제안대로 가면 격리가 깨진다는 것을 실측으로 가려냈다.** 공유 네트워크 하나로는 두 성질이 동시에 서지 않는다 — `enable_icc=false` 를 켜면 프리뷰가 **프록시에도 닿지 못하고**(허용 호스트 000), 끄면 프리뷰끼리 서로 닿는다. 코딩 에이전트는 포트도 안 열고 컨테이너 간 격리도 필요 없어 이 제약에 걸리지 않았다.

  **그래서 프리뷰마다 전용 `--internal` 네트워크를 주고 프록시 하나가 그 전부와 bridge 에 붙는다.** 격리는 `icc=false` 보다 강하다(다른 네트워크라 라우팅 경로 자체가 없다 — TCP·ICMP 모두 차단 확인). 게이트웨이는 무영향인데, **#358 에서 프록시 타깃을 컨테이너 IP 로 옮겨둔 것이 여기서 값을 했다**(`--internal` 에서는 포트 발행이 아예 동작하지 않는다).

  **씨딩이 `wget` → `curl` 로 바뀌었다(플래그와 무관하게 적용).** busybox wget 은 프록시 CONNECT 터널링을 하지 않아, 켜면 요청을 보내지도 않고 소켓을 닫는다 — tinyproxy 로그에 "Client closed socket before read" 로만 남는 형태다. 모드에 따라 도구를 가르지 않았다.

  **dev e2e(egress 켠 채)**: 세션 네트워크 `internal=true` 생성 · 프록시 기동(허용 11개) · 프리뷰가 전용 네트워크에만 · **허용 200 / 비허용 000** · 에러 없음 · 게이트웨이가 수정 결과 서빙.

  **켜 보고 버그 하나를 잡았다**(PR #361): apk 설치와 mkdir 을 detach 로 보내 놓고 바로 설정을 복사해 `Could not find the file /etc/tinyproxy` 로 죽었다. 준비 단계는 기다리고, 기동 뒤 실제 수신까지 확인한 뒤 진행한다 — 기다리지 않으면 첫 프리뷰의 apk·npm 이 "설치가 안 된다" 로만 실패해 프록시가 원인이라는 것이 드러나지 않는다.

  **dev 는 지금 egress 가 켜져 있다**(`QEPLOY_PREVIEW_EGRESS_ENABLED=true`). 기본값은 꺼짐이다.

  **남은 것**: ① **Node·JAVA_FULLSTACK 프로젝트를 켠 채로 태워 허용목록 확인** — 정적(vanilla 템플릿)만 검증했다. 빠진 호스트는 "설치가 안 된다" 로만 드러난다. ② 앱 경로의 네트워크 회수(`removeContainer` 의 훅)는 아직 실측 못 했다 — 검증 때 `docker rm -f` 로 앱을 우회했다. ③ 컨테이너가 밖에서 사라진 뒤 남는 고아 네트워크를 거두는 주기 작업이 없다.

- 2026-09-15: **#332 1~3단계 완료 + #358(게이트웨이 타깃 전환) 완료 — dev 라이브** (PR #356·#357·#359).

  **#332**: 프리뷰 컨테이너에서 사용자 저장소의 코드(npm postinstall·빌드 스크립트)가 root 로 돌던 것을 `node`(uid 1000)로 내렸다. 인계 문서의 확정 제약(`cap-drop ALL` 이 `DAC_OVERRIDE` 를 떼므로 **워크스페이스 주인은 하나여야 한다**)이 실측과 정확히 맞았다. 방향이 요점이었다 — 워크스페이스를 만지는 40곳을 하나씩 바꾸면 빠뜨린 곳만 조용히 깨지므로, **기본을 뒤집고 root 가 필요한 짧은 목록만 표시**했다(`installPackages` 로 apk 를 한곳에 모음 · nginx 기동/종료 · 생성 직후 mkdir+chown). 착수 전에 `docker exec -u root` 가 `no-new-privileges` 와 무관하게 동작하는지 먼저 쟀고, 그게 성립해서 이 방향이 가능했다. 인계 문서에 없던 root 필요 지점 2곳(**템플릿 씨딩·diff 기준 커밋**이 apk 를 명령 체인 안에 품고 있었다)을 찾아 채웠다. JAVA_FULLSTACK("가장 덜 검증된 곳")은 gradle 빌드(exit=0, 캐시가 `/home/node/.gradle`)→8080 기동→nginx 라우팅까지 실제 컨테이너로 전 구간 태웠다.

  **#358**: egress(4단계)가 구조에 막혀 있었다 — **`--internal` 네트워크에서는 포트 발행이 아예 동작하지 않는다**(실측: 매핑 미생성). 반면 호스트는 컨테이너 IP 로 닿는다(200). 그래서 게이트웨이 타깃을 `127.0.0.1:{host_port}` → `{container_ip}:3000` 으로 옮기고 **발행 자체를 없앴다.** 루프백 발행(BI-081/G1)보다 강한 상태다 — 묶을 포트 자체가 없다. 부수 효과로 **#278(host_port 재할당)이 다루던 원인이 사라졌다**(포트 고정 3000). 배포 순간의 세션은 지연 해석으로 끊기지 않는다. dev e2e: `container_ip=172.18.0.2 / host_port=NULL / 포트매핑=map[] / User=node`, 게이트웨이 경유 **200** 에 템플릿 수정 결과가 그대로 서빙됐다.

  **egress 와 한 PR 로 묶지 않은 이유**: 게이트웨이는 #274(회수/self-heal)·#278·#281(레디니스 게이트)이 쌓인 자리라, 함께 바꾸면 무엇이 깨졌는지 가려낼 수 없다.

  **남은 것**: #332 4단계 — `--internal` 전환 + 프록시 허용목록. 허용목록은 코딩 에이전트(`CodingAgentProperties.Egress`)보다 넓어야 한다(npm·yarn·pnpm·bun 레지스트리, GitHub clone·codeload·raw, Maven Central, Gradle 배포처, 템플릿 씨앗의 `dvely.github.io`). 이슈 본문이 경고한 대로 **빌드를 깨뜨릴 위험이 실질적이라 실제 프로젝트로 태워 보며** 해야 한다.

- 2026-09-11: **성능·비용 전면 개선 — 10개 단위 완료**(Issue #335~#345, PR #346~#355). 백엔드를 다섯 영역(스키마·인덱스 / 쿼리패턴·JPA / 스케줄러·스레드풀 / 외부비용 / 요청경로)으로 나눠 코드 실측 감사한 뒤 3차에 걸쳐 처리했다. 상세는 `state.md` §4.26.

  **대표 수치(전부 실측)**: 유휴 DB 쿼리 **1,904 → 65/분(−97%)** · 프로젝트 개요의 변경 목록 **97MB → 20KB(4,684배)** · 웹훅당 `projects` 조회 **풀스캔 19,109행 → 인덱스 1행** · 동시 SSE 스트림 **2 → 상한까지** · 프리뷰 자산 20건 로드 시 세션 UPDATE **20 → 0회** · CODE 라운드 전송의 **82%가 캐시 접두** · 외부 무응답 시 스레드 점유 **무한 → 5~60초**.

  **버그 2건이 함께 잡혔다**: ① 배포·클라우드 워커가 실행기 포화(`TaskRejectedException`) 시 루프가 끊겨 같은 배치의 다음 작업이 IN_PROGRESS 인 채 리스 만료(2분)까지 방치됐다 — #55 에서 `AgentRunWorker` 만 고쳐진 형태가 남아 있었다. ② 전송 계층이 AWS SDK 의 전이 의존(Apache HttpClient5, 라우트당 5커넥션)으로 암묵 선택되고 있었다.

  **계획의 가정 3개가 실측으로 틀렸다**: 유휴 쿼리 추정 505/분(실제 1,904) · 비용의 정체가 SELECT 가 아니라 **트랜잭션 의례**(99%) · 감사 로그를 `afterCommit` 으로 미루라는 지시가 ADR-A2("롤백돼도 감사는 남는다")를 깨는 정책 변경이었다.

  **남은 것**: `#344`(프로비저닝 — STS·SDK 클라이언트 캐시, **ECR lifecycle 미설정으로 이미지가 영구 누적 중**)는 소유 구역 규칙에 따라 unhak 에게 인계·배정 완료. `Dvely_FE #86`(메시지 목록 커서 채택 — 500행 넘는 대화에서 최신 메시지를 못 본다). 백엔드 후속 2건: `llm_usage` 보존 정책, 배포 이력 목록 상한(유일하게 남은 무한 성장 지점).

- 2026-09-11: **#332(프리뷰 컨테이너 사용자 코드 격리)를 unhak 에게 인계** — 착수했다가 되돌리고 넘겼다. 이슈에 적어 뒀던 방법("root 로 워크스페이스를 만들어 넘기고 이후 exec 를 `--user node` 로")이 **실측으로 반증됐다**: `cap-drop ALL` 이 `DAC_OVERRIDE` 를 떼서 이 컨테이너의 root 는 파일 권한을 우회하지 못한다(`CapEff: c1`). 워크스페이스를 node 에게 넘기는 순간 이후 root 명령(git push·diff·씨딩)이 전부 막힌다 — **절반만 옮기는 설계는 없고 주인이 하나여야 한다.** 목표 상태 자체는 동작하는 것을 확인했다(적대적 postinstall 이 uid 1000 으로 돌고 `/etc`·`apk` 는 거부, git·npm 전 과정 정상).

  **넘긴 이유**: 위험한 부분이 전부 프리뷰 런타임(`PreviewRuntimeLauncher`·`PreviewWorkspaceService`)이고, JAVA_FULLSTACK 경로는 이쪽에서 재보지 못한 유일한 곳이다. 1단계(빌드 컨테이너 분리)만 먼저 하는 것도 검토했으나, 그 추상은 2단계를 하는 사람이 골라야 하고 `createAndStartContainer` 를 선점하면 충돌만 만든다. **비싼 부분(설계와 제약 발견)은 끝나 있고** 이슈 본문을 인계 문서로 다시 썼다 — 확정 제약 → 목표 상태 실측 → 4단계 순서 → 함정. **급하지 않다**: 실제로 위험했던 컨테이너→호스트 API 경로는 #333 에서 닫혔고 이건 심층 방어다.

- 2026-09-11: **보안 감사 — 프리뷰 컨테이너가 Qeploy API 에 닿던 경로를 닫았다** — 컨테이너 간은 막혀 있었지만 호스트로 나가는 길은 열려 있었고(코드 주석도 그렇게 적고 있었다), Spring 이 `server.address` 없이 `0.0.0.0` 에 붙어 있어 그 길 끝에 API 가 있었다. MySQL 은 이미 루프백이었고 앞단엔 nginx 가 있어 **앱만 열려 있던 것**이다. 실측으로 도달을 확인하고 루프백 바인딩으로 닫았다(바인딩 자체를 재서 검증 — 수정 후 `127.0.0.1:8099`, 되돌리면 `*:8099`). 함께: WRITE PAT 수명을 30일/최대 90일로 줄였다(READ 는 90/365 유지) — 유출 시 할 수 있는 일이 다른데 수명이 같았다. 소유권 검증·토큰 로깅은 전수 확인 결과 구멍이 없었고, 대신 **회귀 가드**(`ResourceOwnershipGuardTest`)를 뒀다 — 다음에 추가될 엔드포인트를 지킨다. 남은 몫(컨테이너 root 실행·egress 미제한)은 **#332**.
- 2026-09-11: **#330 — 빈 사이트를 초록색으로 배포하던 경로를 막았다** — 빌드가 아무것도 안 만들어도 custom domain 스텝의 `mkdir -p` 가 빈 디렉터리를 만들어 그대로 발행했다. 실패한 스텝이 하나도 없어 사용자는 어디를 볼지 알 수 없었다. 발행 경로를 러너에서 확정(`Resolve publish dir`)하고 산출물 검증을 `mkdir` **앞**에 뒀다. Nuxt 는 **실측으로 확정** — `nuxi generate`(4.5.2)는 `.output/public` 에 내고 `dist` 는 호환용 절대경로 심볼릭 링크다. 링크에 기대지 않고 실물을 가리키게 해, 링크 존재 여부와 발행 액션의 심볼릭 링크 처리라는 두 불확실성을 함께 없앴다. 재현: `scripts/verify-deploy-publish-dir.sh`.
- 2026-09-11: **#116·#117·#325 처리, #327 not planned — Danto 이슈 전부 정리** — **#116**: `vue-cli`·`sveltekit`·`gatsby`·`astro` 를 Next.js 의 감싸기 방식으로 바꾸고 분기가 없던 `nuxt` 를 추가했다. 이 다섯은 Qeploy 가 스캐폴딩하지 않아 **연결된 저장소로만** 들어오는데, 그 저장소에는 스캐폴더가 써 둔 config 가 반드시 있어 경고 분기가 사실상 유일한 경로였다. 확장자만으로 모듈 종류를 정하면 SvelteKit 에서 깨진다(`.js` 인데 ESM)는 것을 잡아 `package.json` 의 `type` 까지 본다. 생성된 셸을 가짜 저장소에서 실제로 돌려 검증했다(`scripts/verify-deploy-base-override.sh`). **#117**: CODE 프롬프트에 basename 고정 금지를 넣어 발현 자체를 막았다 — 완전 해법인 프리뷰 오리진 분리는 백로그에 남는다. **#325**: `CodingAgentWorkspaceBridge` 로 두 워크스페이스 모델을 잇고, 제공자 목록을 사용자 키 기준으로 갈랐다. `DockerClient` 가 스프링 빈이 아니라는 것을 컨텍스트 로드 82개 실패로 배웠다. **#327**: 붙여넣기로 충분해 not planned — 다만 `GITHUB_OAUTH_REDIRECT_URI` 가 아무도 안 읽는 죽은 설정임이 드러났다.
- 2026-09-10: **`qeploy login` — 발급 창구를 CLI 안에 만들어 FE 의존을 끊었다** — MCP·CLI 를 다 만들어 놓고 열쇠만 없는 상태였다(PAT 발급 창구가 웹 UI 뿐). 브라우저 JWT 를 한 번 받아 PAT 로 바꾸고 `~/.config/qeploy/config.json`(0600)에 저장한다. **CLI 와 MCP 가 같은 파일을 읽어** 로그인 한 번으로 둘 다 풀린다 — 에이전트는 `npx @qeploy/mcp` 로 실행되어 환경변수를 받을 자리가 없다. 실측으로 `redirect_uri` 를 GitHub 에 한 번도 보내지 않는 것을 확인했고(그래서 루프백 불가), FE 가 `state` 를 검증해 기존 콜백에 얹는 방법도 취약함을 확인해 브라우저 왕복은 **#327** 로 분리했다. `GITHUB_OAUTH_REDIRECT_URI` 가 선언만 되고 아무도 안 읽는 죽은 설정이라는 것도 이때 드러났다. 실 서버 검증(실제 JWT → 발급 → 환경변수 없이 CLI·MCP 동작 → logout), JS 테스트 77개.
- 2026-09-10: **PR #306 머지 (develop `d8237b7`) + Danto 이슈 8건 분류 완료** — PAT·MCP·CLI 가 develop 에 들어갔다(V60). `base` 가 `develop` 이라 `Closes` 키워드가 자동 발동하지 않아 #304 는 수동으로 닫았다 — 이 저장소에서는 앞으로도 그렇다.

  이슈 분류 결과: **#304 종료**(완료), **#207 종료**(운영에서 GLM 정상 동작 확인 — 코드는 처음부터 다 있었고 서버 설정만 남아 있던 건이다), **#116·#117 유지**(둘 다 실재하지만 병렬 작업자 구역이라 현황만 좁혀 기록), **#325 유지**(신규). FE 는 **#76 착수 가능**(백엔드 머지로 막힌 것이 없어졌고, 토큰 발급 창구가 웹 UI 뿐이라 이게 없으면 MCP·CLI 를 아무도 못 쓴다), **#54 보류**(#325 배선 전에 만들면 아무 일도 안 하는 키를 등록하게 된다), **#45 범위 축소**(파싱이 깨지던 진짜 위험은 `aiProviderSchema` 가 열린 문자열로 바뀌며 해소됐고, 남은 `model`·`thinking` 은 모델 선택 UI 의 선행 작업이다).

- 2026-09-10: **PR #306 CI 성공 · 머지 가능 + 이슈 정리** — 충돌·번호 밀림을 해소하고 로컬 전체 통과, CI 도 성공(`CLEAN`). `Closes #304` 를 붙여 머지가 이슈를 닫게 했다. 미해결 이슈 둘은 코드로 재확인해 범위를 좁혀 기록했다 — **#116** 은 Next.js 가 감싸기 방식으로 해소됐고 `vue-cli`·`sveltekit`·`gatsby`·`astro` 4개와 분기 자체가 없는 `nuxt` 가 남았다. **#117** 은 미해소인데, `absorbBuildBasePath`(#111)가 자산 경로를 흡수해서 덮인 것처럼 보일 수 있어 선을 그어 뒀다(라우터는 서버 응답이 아니라 `location.pathname` 을 본다). 둘 다 `DeployWorkflowTemplate`·`CodeAgentService` 등 병렬 작업자가 최근 3일 내 만진 파일이라 구현은 넘기고 현황만 남겼다. **#325** 를 새로 만들었다 — BYOK 코딩 에이전트가 머지됐으나 CODE 스텝이 부르지 않는 휴면 상태다. **#207** 은 운영 서버 pm2 에 GLM 키를 넣는 작업이라 사용자 조치가 필요하다(코드는 이미 다 있다).
- 2026-09-10: **PR #306 을 develop 에 맞춰 정리 — 마이그레이션이 또 밀렸다(V56 → V60)** — develop 이 V56~V59 를 가져가는 사이 PAT 마이그레이션이 V56 에 앉아 있었다. git 은 파일명이 다르니 조용히 통과하고 CI 만 중복 버전으로 죽는, AGENTS.md 가 경고하는 바로 그 형태다. `api.md` 도 양쪽이 `## 17.` 을 새로 붙여 충돌했다 — develop 의 Template 을 §17 로 두고 ApiToken 을 §18 로 밀었다. 번호가 겹치면 "§17 을 보라"가 두 곳을 가리켜 문서를 못 쓰게 된다.
- 2026-09-08: **`@qeploy/cli` 완료 — 설계 5단계까지 끝, 남은 건 FE 화면** — MCP 를 못 쓰는 에이전트·CI·사람용 CLI. 읽기 8 + 쓰기 3. 종료 코드를 실질적 인터페이스로 두고 인증 실패(3)를 일반 실패(1)와 분리했다 — 토큰 만료와 빌드 실패는 파이프라인의 대응이 다르다. 비대화형에서는 확인을 묻는 대신 즉시 거절하고, stdin 이 닫혀도 매달리지 않는다(종료된 스트림에서 `readline.question()` 이 resolve 도 reject 도 하지 않는 것을 실측). 실 서버 검증이 mock 이 통과시킨 결함을 잡았다 — 배포 확인 프롬프트가 개요 응답의 `name` 을 읽었는데 그 필드가 존재하지 않았다. JS 테스트 60개, `agent-tools/e2e-cli.sh`. FE 발급 화면은 `Dvely_FE` #76 으로 넘겼다.
- 2026-09-08: **PR #306 생성 — PAT + MCP 서버(읽기 11 · 쓰기 6)** — 쓰기 도구를 붙이고 PAT 와 한 PR 로 묶었다. MCP 는 PAT 없이 인증이 성립하지 않아 나눠 머지할 실익이 없다. 쓰기 방어는 세 층이다: 기본 비활성(`QEPLOY_ENABLE_WRITES`), 서버 스코프 403(클라이언트 우회·플래그 무관), 기존 승인 게이트. 되돌리기 어려운 조작은 플래그와 무관하게 미노출이고 테스트가 부재를 못박는다. 실 stdio 로 기본 11개/활성 17개·READ 토큰 거부·WRITE 토큰 인가 통과(404)까지 확인했고 실제 배포는 트리거하지 않았다. 다음은 `@qeploy/cli`(5단계)와 FE 발급 화면.
- 2026-09-08: **PR #245 머지 + PAT + 읽기 전용 MCP 서버 구현 완료(미머지)** — MCP 서버가 실제 stdio 프로토콜로 동작하는 것까지 확인했다(도구 11개 등록, 실 API 왕복, 없는 리소스는 프로토콜 예외가 아니라 에러 결과로 반환, 토큰 없으면 종료코드 1 + stdout 미오염). `agent-tools/` 워크스페이스에 `@qeploy/client`·`@qeploy/mcp` 를 두었고 JS 테스트 27개가 통과한다. 쓰기 도구 6개도 붙였으나 기본 비활성이고(`QEPLOY_ENABLE_WRITES`), READ 스코프 토큰은 서버가 403 으로 막는 것을 실측 확인했다. 지금은 이 저장소 안에 있고, 공개 저장소 분리·npm 배포는 오픈소스 공개를 결정할 때 한다. 다음은 쓰기 도구(4단계)다.
- 2026-09-08: **PR #245 머지 완료 + PAT 단위 구현 완료(미머지)** — #245 가 develop `cb7c5a5` 로 머지되어 BYOK 코딩 에이전트가 반영됐다(Issue #242 close). 이어서 MC 단위의 선행 요건인 PAT 를 구현했다: `apitoken` 도메인(V60), `qp_` 접두사 필터 분기, HTTP 메서드 기반 스코프, 엔드포인트 3개. 로컬 서버를 실제로 띄워 HTTP 10건 전수 검증(발급·폐기·스코프 403·만료 401·평문 부재·상한 400). 테스트 1347개 통과. 브랜치 `danto/agent-pat`, Issue #304. 다음은 `/client` → MCP 서버(읽기 전용)다.
- 2026-09-07: **MC 단위 설계 완료(미착수)** — 에이전트 연동(MCP 서버 + npm CLI). 구독 연결을 여러 형태로 검토한 끝에 방향을 뒤집었다: Qeploy 가 AI 를 부르는 게 아니라 **사용자의 AI 가 Qeploy 를 부른다**. 그러면 Qeploy 는 에이전트가 쓰는 도구가 되어 컴플라이언스 이슈가 소멸하고 이 경로의 AI 비용도 0 이다. 검토·기각한 안: ① 구독 자격증명 서버 라우팅(Anthropic 공식 금지 + 2026-01 부터 서버 차단, OpenAI 도 제3자 구동·재판매 금지) ② 확장으로 로컬 호출 후 결과를 서버로(실행 위치가 아니라 "무엇을 구동하나"가 기준이라 동일하게 금지) ③ 로컬 컴패니언(회색지대는 피하나 제품이 로컬 앱이 되어야 함 — draft 만 두고 폐기). 선행 과제는 PAT 하나뿐이다(현행 JWT 1시간). 설계 `docs/qeploy-mcp-cli-design.md`, PRD 부록 A-2, `srs.md` §B, ROADMAP MC 행.
- 2026-09-05: **CA 단위 머지 준비 완료** — Issue #242 / **PR #245**(CI 성공, MERGEABLE), 브랜치 `danto/coding-agent-byok`, 커밋 10개, `origin/develop` `9149d93` 위로 rebase 완료. **테스트 1168개 통과, 실패 0.** Codex 경로 end-to-end(인증→실행→파일 편집)를 **Java 코드 경로를 통과하는 게이트형 통합 테스트**(`-Ddocker.it=true`)로 고정 — 그 과정에서 OkHttp 전송의 exec stdin 하이재킹 결함을 잡아 archive 업로드 방식으로 수정(`state.md` §4.21). 머지는 사용자 판단 대기.
  - 외부 AI 코딩 에이전트 개인계정 연동을 **BYOK**(사용자 본인 공식 API 키)로 확정. 구독 임베딩은 Anthropic 공식 금지(2026-02-20 명문화, 04-04 시행)·OpenAI 미지원 확인으로 폐기.
  - 정본: PRD 부록 A-1, `srs.md` 신설, `docs/byok-coding-agent-design.md`, `api.md` §16, `state.md` §4.21.
  - 구성: `aiaccount` 도메인(V45) + `CodingAgentPort` + CLI 어댑터 2종 + 전용 이미지 + 엔드포인트 3개.
  - **마이그레이션 번호 교훈(두 번 밀림)**: V43 예약 → develop 이 V43(#241)·V44(#244)를 연속 선점 → V45. CI 는 develop 과 합친 머지 커밋을 빌드하므로 로컬은 초록인데 CI 만 Flyway 중복 버전으로 죽었다. 규칙을 "착수 시 예약"에서 "머지 직전 확정"으로 바꿈. 파일명이 달라 git은 조용하고 Flyway만 죽는 충돌이라, 다음 단위는 착수 직전에 `ls db/migration | sort -V | tail -1`로 실제 최신을 다시 확인할 것.
  - 후속(범위 밖, `state.md` §4.21): CODE 스텝 배선(워크스페이스 모델 상이), 키 실검증(FR-4), CLI 비대화 인자 실측.
- 2026-08-15: **프리뷰 정상 동작 확인 + 콘솔 정리** — 사용자 브라우저에서 프리뷰 화면 정상 확인. 남아 있던 `/cdn-cgi/rum` CORS 에러는 Cloudflare가 zone HTML에 자동 주입하는 RUM beacon이 sandbox 불투명 오리진에서 차단되는 것이었고(우리 서버 미도달), Issue #113 / **PR #114 머지·배포**(main `47bb5fb`)로 프리뷰 HTML에만 `no-transform`을 붙여 주입 자체를 차단. 737/737. `state.md` §2.33.
- 2026-08-15: **프리뷰 빌드 base 흡수** — Issue #111 / **PR #112 머지·배포** (main `0635569`), 브랜치 `danto/preview-base-absorb`. §2.31로 CORS·인가 층을 뚫자 드러난 다음 층 — 앱이 Pages 배포용 base(`/{repo}/`)로 빌드되면 자산 참조가 `{prefix}{base}/assets/...`가 되는데 컨테이너는 산출물 루트를 서빙해 `serve -s` fallback(200+HTML)이 오고 MIME 거부로 백지. 프록시가 흡수: 확장자 있는 자산에 HTML이 오면 선행 세그먼트를 벗겨 재요청(최대 2단계, 실패 시 원안 유지). 배포는 `vite build --base=` CLI가 config를 덮어쓰므로 base 변경 없이 프리뷰만 고침. 736/736 + 뮤테이션 실험 + 실제 `serve@14 -s` 실측. **재빌드 안은 폐기** — 다중 에이전트 심사에서 `--emptyOutDir`가 사용자 소스를 지운 채 push되는 경로 확인. `state.md` §2.32.
  - **확인 완료(2026-08-15)**: 사용자 브라우저에서 프리뷰 화면 정상 렌더 확인. 남은 콘솔 에러는 CDN beacon 건뿐이었고 Issue #113으로 해소.
  - 후속 이슈 후보: `pkill -f 'npx serve'` 미작동(옛 산출물 서빙 위험) · Next/SvelteKit/Gatsby/Astro/Nuxt의 커밋된 base가 커스텀 도메인 배포에서 자산 404 유발 · React Router `basename={BASE_URL}` 사용 시 프리뷰에서 빈 화면.
- 2026-08-15: **프리뷰 백지 수정 — 서브리소스 인가·CORS** — Issue #108 / **PR #109 + PR #110 머지·배포** (main `98e104a`), 브랜치 `danto/preview-subresource-authz`·`danto/preview-cors-null-origin`. §2.29 sandbox(불투명 오리진)×§2.30 소유권 쿠키의 상호작용 3중: ① 서브리소스에 쿠키 미탑재 → 401 ② module script CORS 로드에 ACAO 부재 ③ 전역 CORS(`/**`)가 `Origin: null`을 컨트롤러 도달 전 403 거절(운영 curl로 확정). 수정: 쿠키는 문서 탐색(`Sec-Fetch-Dest` 탐색 계열·헤더 부재)에만 요구, 서브리소스는 회전 토큰이 자격, `/api/v1/previews/**` 전용 무자격 CORS를 `/**`보다 먼저 등록(프록시 수동 ACAO는 중복 방지를 위해 제거). 731/731. **배포 후 운영 curl 재검증**: 서브리소스 200+ACAO 단일 / 문서 탐색·무헤더 curl 401 유지. 잔여 위험(현재 토큰 URL 보유자의 서브리소스 열람, 회전으로 창 제한)은 수용 — 완전 해소는 프리뷰 전용 오리진 분리(백로그). `state.md` §2.31.
- 2026-08-15: **운영 서버 프리뷰 Docker 권한 해소** — SSH 접근 불가 상황이라 GitHub Actions로 조치. `ops-restart-pm2-daemon.yml`(수동 실행 전용, PR #105→#106→#107 머지, main `53f4982`) 신설 — 배포 워크플로와 같은 시크릿 SSH로 `deploy/README.md` §4 전체를 멱등 적용(docker 설치/기동 확인 → `usermod -aG docker` → `pm2-ubuntu` systemd 데몬 재기동) 후 health + `/proc/<앱 pid>/status`의 docker gid 보유로 검증.
  - 실측: 서버에 docker는 설치·기동돼 있었으나 ubuntu 계정이 docker **그룹에 아예 미등록**이었다(README §4의 "usermod는 적용됨" 전제가 틀려 있었음). usermod 적용 + 데몬 재기동으로 해소.
  - 최종 확인(run 31848363267): 앱 프로세스가 gid 114 보유, 앱 자체 핑 `[PreviewEnv] Docker 연결 정상 · 프리뷰 기준 오리진 = https://qeploy.com`. **운영 프리뷰 컨테이너 실행 가능 상태.**
  - `Dvely_FE` PR #30(access 발급 연동)도 같은 날 머지·배포 완료(main `1717c69`, Deploy to EC2 성공) — 백엔드 인가·Docker 권한·FE 연동까지 **운영 프리뷰 전 구간 복구 완료**. 실사용 스모크 확인만 남음.
- 2026-08-15: **프리뷰 게이트웨이 인가 완료 (AG)** — Issue #77 / **PR #104 머지** (main `113abf0`), 브랜치 `danto/preview-gateway-authz`.
  - G2: `POST /preview-sessions/{sessionId}/access`(신규, 공개 API 93→94)가 소유자 확인 후 `HttpOnly` 소유권 쿠키(`Path=/api/v1/previews/{sessionId}/`, HMAC 서명 — DDL 없음) 발급. 게이트웨이는 쿠키 없음/불일치 시 **401**. 호환 스위치 `qeploy.preview.require-access-cookie`(기본 true)
  - G4: 같은 발급 호출이 accessToken을 회전 — 이전 주소(작업 응답 previewUrl 포함)는 즉시 404, 유출 주소 수명이 "소유자가 다음에 여는 시점"으로 제한
  - 726/726 통과. `state.md` §2.30, `docs/FRONTEND_API_GUIDE.md` §4.10 갱신
  - **FE 연동: `Dvely_FE` PR #30 머지·배포 완료** (`feature/preview-access-grant`, main `1717c69` — iframe 표시 직전 access 발급, 회전 previewUrl 사용, 자동 refetch 차단, `getPreviewProxyPath` 제거)
  - 잔여: 프리뷰 전용 오리진 분리(§2.29 운영 한계 — 그때 쿠키 `SameSite=None` 전환 필요)
- 2026-08-15: **프리뷰 오리진 격리 완료** — Issue #102 / **PR #103 머지** (main `21ed39e`), 브랜치 `danto/preview-csp-sandbox`.
  - 게이트웨이 프록시 응답에 CSP `sandbox`(+ `frame-ancestors 'self'`) 적용. `allow-same-origin` 미포함이 핵심 — 프리뷰 코드가 부모 창 `localStorage`의 서비스 JWT를 읽던 경로를 닫았다
  - FE 변경 없이 서버 헤더만으로 적용. 710/710 통과
  - 잔여: 게이트웨이 인가(#77 G2)·accessToken 회전(#77 G4), 프리뷰 전용 오리진 분리
- 2026-08-15: **배포 문서 보강** — Issue #100 / **PR #101 머지** (main `b4169d0`). `usermod -aG docker` 후 pm2 데몬까지 재시작해야 적용된다는 점을 `deploy/README.md` §4에 명시(운영 서버 Permission denied 실사례).

- 2026-08-15: **프리뷰 배포 환경 보정 완료** — Issue #95 / **PR #96 머지** (main `8ba8c11`), 브랜치 `danto/preview-gateway-origin`.
  - `PreviewGatewayUrlResolver`: 기준 오리진을 설정값 → CORS 허용 오리진 → 로컬 기본값 순으로 해석(루프백 제외), 운영 기본값 `https://qeploy.com`. 그동안 `previewUrl`이 `http://localhost:8080/...`으로 발급되던 문제 해소 — 작업 프리뷰도 함께 고쳐짐
  - Docker 실행 환경 실패를 catch-all 500 → **503 `PREVIEW_ENVIRONMENT_UNAVAILABLE`** + 원인 메시지로 분리, 기동 직후 데몬 핑 경고(`PreviewEnvironmentHealthLogger`)
  - 707/707 통과. **운영 잔여**: 운영 서버 Docker 설치·소켓 권한은 코드로 해결 불가 — `deploy/README.md` §4 절차 필요
- 2026-08-14: **프로젝트 단위 프리뷰 완료** — Issue #94 / **PR #92 머지** (main `40fe80a`), 브랜치 `danto/project-scoped-preview`, V31.
  - `GET`/`POST /projects/{id}/preview-session`: 진입 시 조회(200/204), 버튼으로 생성(200 연결 / 202 준비 / 409 저장소 미연결). `task_id` NULL이 프로젝트 단위 세션의 식별자
  - 세션 상태에 `PROVISIONING`·`FAILED` 추가, 준비는 `previewExecutor` 비동기, 실패 사유는 빌드 로그 꼬리와 함께 `failure_reason`에 보존
  - clone/build/serve 절차를 `PreviewWorkspaceService`로 분리해 CODE 스텝과 공유. 700/700 통과
  - 후속 후보: 서빙 중 세션 갱신(`?refresh=true`), 빌드 로그 실시간 스트리밍, 감사 로그 액션 추가 여부(설계 결정)

- 2026-07-17: **U0 완료** — gitignore 정리(Issue #34/PR #36 머지) + `.notion` 전 문서 개정 + 이 문서 신설.
- 2026-07-17: **U1 완료** — FE 회귀 검증 및 결함 수정.
  - QA: `./gradlew test` 143/143 기준선, 41/58 엔드포인트 실측(~71%), 결함 6건 발견. 리포트: `Dvely_springboot/.agent-team/11-qa/fe-regression-report.md`
  - 백엔드 수정: Issue #37 / **PR #38 머지** (main `8bfe8d8`) — 경로변수 타입 오류 500→400(`GlobalExceptionHandler`), Chat sendMessage Swagger 정정, 로그 새니타이즈. 최종 146/146 통과, 코드리뷰 APPROVE(`.agent-team/10-review/u1-review.md`)
  - FE 수정: Dvely_FE_test **PR #4 머지** (main `d5e761d`) — 타입 정합화(DomainBinding 계약·TaskStatus·VALIDATED·필드 보강), `API_TEST_FLOW.md` 휴지통 7일 정정
  - 미검증 잔여(다음 관련 단위에서): OAuth 브라우저 플로우(수동 확인 필요), 실배포/도메인 연결/웹훅/프리뷰 실행 계열(외부 부작용으로 스킵), GCP·AWS Role ARN 경로
- 2026-07-17: **U2 완료** — Agent CHAT 스텝 구현 (Issue #39 / **PR #40 머지**, main `f6f9de0`).
  - `ChatAgentService` 신설: LlmRouter 경유 대화 응답, 대화 맥락 주입(중복 user 턴 제거 + Anthropic user-first 계약 방어), `handleChat` 스텁 해소
  - `MessageResponse.taskId`(nullable) 노출 — U1 D-DOC-1 이관분 해소. FE 반영: Dvely_FE_test **PR #5 머지** (main `7bc5c4f`)
  - 테스트 155/155, 리뷰 APPROVE(`.agent-team/10-review/u2-review.md`, F1·F2 동일 PR 해소)
- 2026-07-18: **U3 완료** — Environment/Secrets 도메인 (Issue #41 / **PR #44 머지**).
  - `environment` 도메인 신설: CRUD 4 + 이력 조회 1 = 엔드포인트 5개(목록/생성/수정/삭제/이력), 값은 secret 여부와 무관하게 AES-256-GCM 전체 암호화 저장(V22), secret=true는 모든 응답에서 value=null로 완전 은닉, PREVIEW/PRODUCTION 스코프만 존재(COMMON 없음, 설계상 의도적 보류)
  - `EnvironmentValueResolver`는 애플리케이션 내부 port로만 존재하며 HTTP로 노출되지 않음(Preview/Deployment 실주입은 후속)
  - 리뷰에서 확정된 5건 수정 완료(값 미저장 이력 설계 포함 secret 오라클 차단)
- 2026-07-18: **U5 완료** — Repository Settings (Issue #43 / **PR #46 머지**).
  - `GET /projects/{id}/settings/repository`(연결 정보+실시간 defaultBranch 조회, 미연결도 200), `DELETE /projects/{id}/repository`(비파괴 연결 해제, GitHub API 호출 0회 — GitHub 저장소/workflow/Pages는 그대로 유지)
  - V23(`repository_connected_at`)
  - 동시성 lost-update(웹훅 head-sync와의 동시 쓰기 경합)는 **Issue #45**로 별도 분리, 이번 단위 범위에서 제외
- 2026-07-18: **U4 완료** — Preview 운영 API + 격리 정책 (Issue #42 / **PR #47 머지**).
  - `GET /preview-sessions/{id}/status`(컨테이너 실행 여부·리소스 사용량, 종료 세션도 200/containerRunning=false), `GET /preview-sessions/{id}/logs`(tail 기본200·[1,2000] 클램프, 비영속)
  - BI-194 격리 정책(`DockerContainerService`): 메모리 1GiB(+swap 동일 상한) · CPU 1.0 vCPU · pids 256 · `capDrop(ALL)` + `capAdd(CHOWN,SETUID,SETGID)` · `no-new-privileges` · 전용 브리지 네트워크 `qeploy-preview`(`enable_icc=false`로 컨테이너 간 통신 차단)
  - `docker-java` 3.3.6 → 3.7.1 업그레이드(최신 Docker Engine의 capability 응답 역직렬화 결함 대응, 버전 하한을 회귀 테스트로 고정) — DB 스키마 변경 없음
- 2026-07-18: **U6 완료** — 배포 실패 복구 (Issue #48 / **PR #50 머지**, V24).
  - `POST/GET /deployments/{id}/failure-analysis`: 온디맨드·멱등(이미 분석이 있으면 LLM 재호출 없이 그대로 반환), GitHub Actions 로그에서 최대 12,000자 발췌 후 시크릿 패턴 레닥션, LLM 60초 타임아웃 + 실패 시 룰 기반 fallback으로 항상 응답
  - `POST /deployments/{id}/retry`: `201`, 실패(FAILED) 이력만 대상(아니면 409), 새 `DeploymentHistory`를 생성하고 `retriedFromHistoryId`로 원본과 연결(원본은 감사 목적으로 보존), 승인 없이 즉시 재큐잉(직접 Deployment API와 동일하게 Approval 미적용)
  - 리뷰 확정 7건 수정(분석 중복 호출 차단, 시크릿 레닥션, LLM timeout degrade 등)
- 2026-07-18: **U7 완료** — 인프라 설정 저장 + INFRA_OPERATION 승인 (Issue #49 / **PR #51 머지**, V25).
  - `GET/PUT /projects/{id}/settings/infrastructure/configuration` + `GET .../configuration/history`: `deploymentArchitecture`(SERVER/CONTAINER/SERVERLESS) · `computeTier`(MICRO/SMALL/MEDIUM/LARGE) · `storageType`(NONE/OBJECT_STORAGE) · `networkAccess`(PUBLIC/PRIVATE) 4개 provider-중립 enum
  - CONNECTED 클라우드 연결이 없으면 설정 불가(`configurable=false`), 저장 시 프로젝트당 `PENDING_APPROVAL` 변경 1건만 허용(동시 대기 요청은 409), 현재 값과 완전히 같은 요청은 이력·승인 없이 no-op
  - `approvals.task_id`를 NULL 허용으로 변경해 **standalone 승인**(Agent task 없이 API에서 직접 생성되는 승인) 도입, `StandaloneApprovalHandler` SPI + `InfrastructureChangeApprovalHandler` 구현으로 INFRA_OPERATION 승인의 승인/거절 후속 처리를 프로젝트 도메인이 소유
  - 승인 결정(approve/reject)에 `@Lock(PESSIMISTIC_WRITE)` 비관적 잠금 적용해 동시 승인/거절 경합 방지
  - 오토스케일링/로드밸런서/DB 설정(BI-125~127)은 BACKLOG_STATUS.md Removed 지침대로 이번 단위 범위에서 명시적으로 제외
  - 리뷰 확정 7건 수정(승인 결정 비관적 잠금, 저장 전 전제조건 재검증 등)
- 통합 main 테스트 **345/345**, Flyway V1~V25 연속 (PR #51 머지 시점 보고 기준, 이번 문서 개정에서 재실행하지 않음 — 미확인)
- 2026-07-18: **Issue #45 완료** — Project 동시 쓰기 lost-update 해소 (PR #52 머지, V26).
  - `projects.version` 컬럼(V26) + JPA `@Version`으로 2겹 잠금 적용: ① `@Transactional` 경로(`ProjectCommandService`, `WebhookEventHandler.handle`, `deploy()`)는 Hibernate `@Version` flush 검사만으로 충분(영속성 컨텍스트가 같은 인스턴스를 재사용하므로), ② 무tx 경로(`DeploymentCommandService.execute()`, 비동기 worker)는 매 호출이 fresh read이므로 `@Version`만으로는 놓치는 경합을 `ProjectRepositoryAdapter.save()`의 명시적 버전 비교(`entity.getVersion() != project.getVersion()`)로 추가 방어
  - 두 방어 모두 동일한 `ObjectOptimisticLockingFailureException`(OOLFE)을 던지도록 통일
  - `GlobalExceptionHandler`에서 OOLFE 응답을 기존 404 → **409**로 전환(과거엔 `@Version` 도입 전이라 OOLFE의 사실상 유일한 원인이 "동시 삭제"였으나, 이제는 "행이 존재하며 버전이 경합했다"가 지배적 의미가 되어 404가 부정확해짐. 삭제 경합도 재조회 시 자연스럽게 404로 수렴하므로 전 도메인 공용으로 409 통일)
  - 경로별 정책: 사용자 직접 요청 경로는 409를 그대로 반환(클라이언트 재조회/재시도), 백그라운드 워커 경로(`DeploymentCommandService.handleExecutionFailure` 등)는 기존 배포 retry/backoff 머신에 그대로 편입, Agent 경로(`DeployAgentService`)는 버전 경합 시 인라인 1회 재시도 후 그래도 실패하면 기존 Agent task 실패 처리로 전파
  - `DeploymentCommandService.execute()`의 자기 유발(self-inflicted) 경합 제거: 기존에는 `execute()` 시작 시점에 읽은 오래된 `Project` 스냅샷으로 저장을 시도해, 같은 메서드의 GitHub I/O(`ensureWorkflow`/`prepareRelease`가 유발하는 push)가 트리거한 webhook이 먼저 버전을 갱신해버리는 통상적인 경합이 있었음 — 저장 직전에 프로젝트를 다시 조회하도록 바꿔 경합 창을 "execute() 전체 GitHub I/O 구간"에서 "수 밀리초"로 축소
  - `ProjectRepositoryAdapter.save()`의 삭제 경합 재삽입 버그 봉합: 기존엔 저장 대상 행이 동시에 삭제되면 `orElseGet`이 이를 새 행으로 재삽입했으나(중복 생성), 이제는 다른 버전 경합과 동일하게 OOLFE를 던져 저장을 거부
  - 리뷰에서 확정된 결함 수정 완료(자기 유발 경합 제거, OOLFE 정책 완결)
  - 테스트 366/366 (PR #52 머지 시점 보고 기준, 이번 문서 개정에서 재실행하지 않음 — 미확인). 신규 공개 엔드포인트는 없음(내부 동시성 제어만 변경)
- 2026-07-18: **Cost & Budget 완료** (Issue #53 / **PR #58 머지**, V27).
  - `GET/PUT/DELETE /projects/{id}/settings/cost-budget`: U7 인프라 설정(architecture/tier/storage/network)을 정적 가격표(코드 상수, `InfrastructureCostEstimator`)와 BigDecimal로 매 요청마다 온더플라이 계산(계산 결과 저장 안 함, 외부 호출 없음 → p95 <50ms 목표)
  - `project_budget_settings`(V27)에는 월 예산 금액만 영속화한다. 통화는 USD 고정
  - `budgetStatus` 4상태: `NO_BUDGET`(예산 미설정) / `NOT_EVALUABLE`(예산은 있으나 비용 추정 불가) / `OVER_BUDGET` / `WITHIN_BUDGET`(추정==예산이면 WITHIN, 엄격한 `>` 비교)
  - 인프라 미구성이거나 CONNECTED 클라우드 연결이 없어도 `200` + `costAvailable=false`로 응답(D5: 예산은 인프라 구성 전에도 먼저 설정 가능)
  - PUT은 upsert(멱등)이며 저장 직후 재계산된 비용/예산 상태를 GET과 동일한 shape로 함께 반환
- 2026-07-18: **Cloud Ops Agent 완료** (Issue #54 / **PR #59 머지**, DDL 변경 없음).
  - `AgentType.INFRA_OPERATE` 신설: 자연어 Chat(기존 `/agent/decision`, `/conversations/{id}/messages` 흐름)을 통해서만 접근하며 **신규 HTTP 엔드포인트는 없음**
  - `InfraOperation` 화이트리스트 enum(`STATUS_CHECK`/`LOG_VIEW`/`FAILURE_ANALYSIS`/`RESTART`/`RESOURCE_SCALING`(미지원)/`AUTOSCALING_CHANGE`(미지원)/`RESOURCE_CLEANUP`(미지원)) — LLM은 오직 operation "이름"만 제공하고 리소스 식별자는 절대 제공하지 않는다. 대상(preview container/deployment history)은 항상 서버가 `(projectId, ownerUserId)`로 DB에서 재조회한다(design D3, 프롬프트 인젝션 방어)
  - `STATUS_CHECK`/`LOG_VIEW`는 LLM이 아닌 고정 템플릿으로 응답(환각 방지), 각 행이 독립적으로 degrade. `FAILURE_ANALYSIS`는 U6의 `DeploymentFailureAnalysisService`를 그대로 재사용(중복 구현 없음)
  - `RESTART`는 유일한 변경 작업이며 대상은 항상 DB에서 재조회한 **ACTIVE** preview 세션으로 한정
  - `serviceImpact`/`costImpact`가 있는 지원 작업(`RESTART`)만 `INFRA_OPERATION` Approval을 요구한다 — U7과 같은 `ApprovalType.INFRA_OPERATION`을 재사용하지만, 이 승인은 Agent task 흐름에서 생성되므로 `taskId`가 채워진 **Agent 기반** 승인이다(U7의 standalone과는 출처가 다름, `connection.md` 참고). 미지원 작업(`RESOURCE_SCALING`/`AUTOSCALING_CHANGE`/`RESOURCE_CLEANUP`)은 승인 생성 없이 감지·설명 후 명시적으로 거부(실행 경로가 없는 승인은 만들지 않음, "정직한 거부")
  - 정직한 전제: 실제로 프로비저닝된 서버가 없으므로, `STATUS_CHECK` 응답에는 "저장된 인프라 설정의 실 클라우드 리소스는 아직 프로비저닝되지 않았습니다"라는 고정 문구가 항상 포함된다 — 있지도 않은 서버 상태를 지어내지 않는다
  - 리뷰 후속 수정: 보조 조회(배포/클라우드 연결/인프라 설정) 실패 시 응답 전체가 아니라 해당 행만 degrade하도록 보존
- 통합 main 테스트 **454/454**, 공개 API **90개**(컨트롤러 14개, CloudOps는 신규 엔드포인트 없음) (PR #59 머지 시점 보고 기준, 이번 문서 개정에서 재실행하지 않음 — 미확인)
- 2026-07-18: **결과 승인 2단계 완료** (Issue #56 / **PR #61 머지**, V28).
  - 제품 모델: 컨테이너/preview 서버 → ①git preview 브랜치 → ②**git main(결과 승인)** → ③GitHub Pages 공개(배포 승인). git 반영과 Pages 배포를 별개 단계로 분리
  - `ApprovalType.RESULT` 신설(다른 4개 타입은 실행 전 계획 승인, RESULT는 유일하게 실행 후 결과 승인). `ResultApprovalGate`가 plan의 마지막 CODE step 완료 직후 1회 평가: 프로젝트가 GitHub BOUND && `resultApprovalRequired` 정책(V28, 기본 `true`)이 켜져 있으면 preview 브랜치 push → task `WAITING_RESULT_APPROVAL`(워커가 절대 claim 못하는 상태) → RESULT Approval 생성
  - 승인 시 `ResultApprovalService.reflect`가 preview→main PR 생성+merge(또는 신규 커밋 없으면 멱등 no-op) 후 `Change`를 `MERGED`로 전환, task 재개(`resumeAfterResult`). 거절 시 `Change`는 `REJECTED`, merge 없이 task `CANCELLED` — 거절 커밋은 preview에 그대로 남아 다음 결과 승인이 "그 시점 preview 전체 상태"를 반영(누적 시맨틱)
  - 직접 Deployment API의 자동 merge 규칙 변경: 정책 ON이면 "한 번도 배포/게이트를 거치지 않은 신규 프로젝트"에만 예외적으로 자동 merge 허용, 그 외에는 merge 권한이 RESULT 승인으로 완전히 이관(직접 배포는 main 현재 상태만 공개). 정책 OFF는 기존 동작 유지(회귀 없음)
  - Chat 설정(`GET/PATCH .../settings/chat`)에 `resultApprovalRequired` 필드 추가(4→5필드, PATCH에서 이 필드만 예외적으로 nullable)
  - 리뷰 확정 결함 수정: 거절분 자동 merge 우회 차단(BLOCKING-1), 취소된 task의 게이트 상태 부활 방지, merge의 비가역성을 고려한 상태 전이 순서 재조정(BLOCKING-2/3)
  - **신규 HTTP 엔드포인트 없음** — 기존 Agent task/Approval/Change API 위에서 상태값만 확장
  - **PRD 예외 개정**: 사용자 확정에 따라 `prd.md` §15.2를 "배포 요청 시점에 merge" → "결과 승인 시점에 merge"로 개정(§15.2 외 PRD는 정본 유지)
- 통합 main 테스트 **514/514**, Flyway V1~V28 연속 (PR #61 머지 시점 보고 기준, 이번 문서 개정에서 재실행하지 않음 — 미확인)
- 2026-07-18: **오케스트레이션 동시성/복구 하드닝 완료** (Issue #55 / **PR #63 머지**, DDL 변경 없음, 신규 HTTP 엔드포인트 없음).
  - **D1 write-skew 고착 구조적 해소(ADR-Y1, 락 계층 통일)**: `ApprovalCommandService.approve/reject`가 이제 항상 `taskStore.lockTask`로 task 행을 먼저 잠근 뒤 그 task의 승인들을 잠금 상태로 재조회한다 — task 단위 mutex가 같은 task의 모든 승인 결정을 직렬화해, 동시 승인 결정이 서로를 "아직 PENDING"으로 오판해 task가 `WAITING_APPROVAL`에 영구 고착되는 write-skew를 새로 발생할 수 없게 만들었다. 결과 승인(#56)·인프라 설정 standalone 승인(#62 B3)도 같은 락 순서로 통일
  - **D1 복구**: `StuckApprovalSweeper`(기본 60초 주기, `qeploy.agent.approval.sweep-interval-ms`)가 "전 승인 APPROVED인데 여전히 WAITING_APPROVAL"인 task를 찾아 재검증·복구. ADR-Y1 이후 정상 운영에서는 후보 0건이 정상이며, 배포 이전 잔존 고착분 배출 + 향후 회귀 대비 안전망 역할
  - **D2 RUNNING 좀비 해소**: 실행자 풀 포화로 dispatch가 거부되면 task를 `RETRY_WAIT`로 되돌림. `AgentExecutionRegistry`(JVM 로컬, 실행자 제출 직전 등록)로 heartbeat 갱신 대상을 "실제로 실행 중인 task"로 한정 — 이전에는 claim된 모든 task의 lease가 갱신되어, 실행자 큐에 대기 중이라 아직 실행되지 않은 task도 살아있는 것처럼 보여 `recoverExpiredLeases`가 만료 lease를 회수하지 못하는(중복 실행 위험) 버그가 있었음
  - 부수 수정: 거절 시 형제 `PENDING` 승인도 `CANCELLED`로 대칭 전환(감사 G6 비대칭 해소), build 실패 복구 dedupe 요약 조회 로직 병합
  - 신규 통합 테스트(`OrchestrationConcurrencyIntegrationTest`, `ResultApprovalCancelRaceIntegrationTest`)로 동시 결정/취소 경합 재현·검증
- 통합 main 테스트 **564/564**, DDL 변경 없음 (PR #63 머지 시점 보고 기준, 이번 문서 개정에서 재실행하지 않음 — 미확인)
- 2026-07-19: **E2E 결함 수정 완료** (Issue #57 / **PR #65 머지**, DDL 변경 없음, 신규 HTTP 엔드포인트 없음).
  - QA `full-api-conformance-report.md`의 H1(재시도 가능 여부 불일치)·M3(승인 대기 task 미노출)는 같은 근본 원인이라 함께 해소: `GET /agent/tasks/{taskId}` 응답에 `pendingApprovalId`(nullable) 필드 추가
  - `retryable`을 `POST /tasks/{taskId}/retry`가 실제로 검사하는 것과 동일한 기준("PENDING 승인 없음 AND `attempt < maxAttempts`")으로 재정의 — 이전에는 `attempt < maxAttempts`만 보고 계산해, `BuildFailureRecoveryService`의 "자동 수정 및 재build" 승인이 아직 PENDING인데도 `retryable:true`를 반환해 FE가 `/retry`를 호출하면 항상 409가 나는 결함이 있었음
  - `AgentOrchestrator.findPendingApprovalId`(신규 공용 조회)를 응답 조립(AgentController)과 `/retry` 게이트가 동일하게 사용하도록 통일해 두 판정이 다시 어긋날 수 없게 함
  - `pendingApprovalId`가 있으면 `POST /approvals/{id}/approve`로 그 승인을 먼저 처리해야 하며(승인 자체가 재실행 트리거), 승인 대기가 없을 때만 `/retry` 사용
- 2026-07-19: **retry() TOCTOU 완결 완료** (Issue #64 / **PR #67 머지**, DDL 변경 없음, 신규 HTTP 엔드포인트 없음).
  - `AgentOrchestrator.retry()`를 `@Transactional` + `taskStore.lockTask`(태스크 행 선락, approve/reject/cancel/RESULT/sweep와 동일 순서) + locking read PENDING 검사로 원자화 — 확인~조치가 단일 태스크 뮤텍스 하 원자 단위
  - `BuildFailureRecoveryService`의 직접 `taskStore.retry()` 호출도 `agentOrchestrator.retry()` 경유로 교체 → 자동복구↔수동 재시도 경합의 이중 재시도(RETRY_QUEUED 2건) 제거. 이로써 `taskStore.retry()`로 가는 모든 경로가 락 하 직렬화되어 **#55 ADR-Y1 규율(모든 태스크 결정을 태스크 행 뮤텍스에서 직렬화)이 retry까지 완성**
  - 리뷰: 0ee59b5 APPROVE(락 순서·전파 실측, 부모 커밋 데드락 재현→수정본 제거 실증) + HIGH-1(두 번째 호출자) → a60bc8e 완결
- 통합 main 테스트 **577/577**, DDL 변경 없음
- 2026-07-19: **결과 승인 B1 잔여 완료** (Issue #62 / **PR #68 머지**, DDL 변경 없음, 신규 HTTP 엔드포인트 없음).
  - `ResultApprovalService.hasResultGateHistory`를 REJECTED/MERGED change 존재 **OR** PENDING RESULT Approval 존재로 확장 — PENDING(미결정) RESULT 승인이 있는 프로젝트도 "게이트 관할 중"으로 인정해, 동시 직접 배포가 미결정 내용을 우회 merge하던 협소 창을 닫음. 신규 프로젝트 최초 배포(게이트 이력 전무)는 여전히 정상 merge(회귀 없음)
  - 이로써 #56 결과 승인 리뷰 잔여(B1·B3·retry) 전부 정리. 통합 main **579/579**
- 2026-07-19: **PRD 정합성 종합 E2E v2 완료** — 실 LLM(Claude)+실 Docker로 8개 신규 단위 + Agent 오케스트레이션 전 구간 E2E 검증. 리포트 `.agent-team/11-qa/full-conformance-v2-report.md`(증거 `evidence-v2/`). 결함 2건 발견 → 이번 세션에서 전부 해소:
  - 🔴 **Critical — webhook 파이프라인 영구 정지** (Issue #70 / **PR #73 머지**, V29): `WebhookDeliveryWorker.claim()`이 `next_attempt_at=null`을 UPDATE하는데 V21이 `NOT NULL`로 선언 → 제약 위반으로 webhook 처리(Pages LIVE/FAILED 반영·push 동기화·installation 이벤트) 전면 중단. V29로 컬럼 nullable화 + 엔티티 매핑 정합(ddl-auto:validate가 nullability 미검증이라 부팅 시 못 잡았던 근본원인) + 실 MySQL 통합/스키마 테스트(claim/retry/lease/complete/ignore/FAILED null-write 경로 전부 실 DB 검증). 리뷰 APPROVE — 리뷰어가 V29 이전 상태 재현해 테스트가 프로덕션과 동일 예외로 실패함까지 확인(유효 가드 증명)
  - 🟠 **High — CloudOps RESTART 후 포트 미갱신** (Issue #71 / **PR #72 머지**): `InfraOpsAgentService.restart`가 컨테이너 재시작 후 새 매핑 포트를 `PreviewSessionService.updateHostPort`로 반영하지 않아 프리뷰 URL이 죽은 포트를 가리키던 문제 해소(`PreviewSessionEntity.rebindPort`)
  - 통합 main **594/594**, Flyway V1~V29 연속. 열린 이슈 0건
- 2026-07-25: **Audit Log 완료** (Issue #74 / **PR #75 머지**, V30, BACKLOG EPIC 17 BI-188~192).
  - `audit` 도메인 신설: `audit_logs`(V30, FK 0개·인덱스 3개, append-only) + 16종 액션 고정 카탈로그(GITHUB 6·DEPLOYMENT 4·DOMAIN 2·INFRA 4, `AuditAction`) + 서비스 10곳에 기록 훅 삽입(`ProjectCommandService`·`DeployAgentService`·`ResultApprovalGate`·`ResultApprovalService`·`DeploymentCommandService`·`WebhookEventHandler`·`DomainBindingCommandService`·`InfraOpsAgentService`·`ProjectInfrastructureConfigurationService`·`InfrastructureChangeApprovalHandler`)
  - 기록 메커니즘: `AuditRecorder.record()` → `AuditLogWriter.write()`(`@Transactional(REQUIRES_NEW)`, 이 메서드는 SELECT 0회·INSERT 1회만 수행)로 비차단 계약을 구조로 강제한다 — 감사 기록이 실패해도 본 작업(레포 연결/배포/도메인 연결 등)은 절대 실패하지 않고, FK 0개라 락 계층(#55 ADR-Y1)의 완전한 리프를 유지한다(리뷰가 `REQUIRES_NEW→REQUIRED` 뮤테이션 실험으로 이 의존성을 직접 실증)
  - 조회 API 1개 신설: `GET /projects/{projectId}/audit-logs`(소유자 404, `category`/`limit` 필터, `audit_log_id desc`) — 공개 API 90 → **91**
  - `common/security/SecretRedactor` 신설(U6 `DeploymentFailureAnalysisService`가 갖고 있던 시크릿 레닥션 정규식을 공용화, 기존 레닥션 테스트 무회귀). `error_summary`는 저장 계층(`AuditLog.from`)에서 무조건 레닥션+500자 절단
  - retention: 기본 180일(`qeploy.audit.retention-days`), 1시간 주기 배치 삭제(`AuditLogRetentionScheduler`, 500행 단위 반복)
  - BI-195(권한 최소화)는 이번 단위에서 감사 접근 최소화(소유자 404)·데이터 최소화(레닥션·화이트리스트)·권한 사용 가시화(카탈로그)까지만 **부분 완료**. GitHub App 설치 권한 재검토·축소, G5(컨테이너 `/tmp/.git-credentials` 평문 개선) 후속은 보안 성격이라 별도 분리했고 아직 이슈 미신설(`U-sec` 인접, 착수 전 사용자 확인 필요)
  - 리뷰 `.agent-team/10-review/ad-audit-review.md`(Thomas) **APPROVE** — Blocking/High 0건, Medium 1건(`AUDIT_FALLBACK` 폴백 로그에 `errorSummary` 누락)·Low 3건은 같은 PR 후속 커밋(`7840821`)에서 정리 완료
  - 통합 main **641/641**, Flyway V1~V30 연속
- 2026-07-25: **AE 완료 — preview 컨테이너 외부 노출 차단** (Issue #76, BI-081/G1, **PR #78 머지**, main `af221a7`).
  - 착수 전 John 감사(`.agent-team/01-reverse/preview-exposure-audit.md`)로 노출 표면을 실측해 **독립된 두 표면**을 분리했다: **G1**(컨테이너 호스트 포트가 `Ports.Binding.bindPort(0)` — HostIp 미지정이라 Docker가 `0.0.0.0` + IPv6 `::` 전체 인터페이스에 퍼블리시 → 게이트웨이·accessToken·Spring Security를 전부 우회해 인증 없는 `npx serve`에 직접 도달) / **G2**(게이트웨이가 `permitAll` + URL 내 accessToken 일치 검사만으로 인가, 세션 소유권 미검증). **하나를 막아도 나머지가 실질 노출로 남는다.**
  - 사용자 확정: **이번 단위 범위 = G1만.** G2·G4(토큰 회전·폐기 부재)는 무헤더 accessToken이 **iframe 임베딩을 위한 의도된 설계**여서 수정 시 FE(`Dvely_FE_test`) 조율이 동반되므로 **Issue #77로 분리**(착수 전 FE 조율 범위·UX 영향을 사용자와 확정).
  - 구현(브랜치 `danto/preview-exposure`, 커밋 `35dfe62`+`19aab1c`, **644/644**): `bindIpAndPort("127.0.0.1", 0)`로 전환해 루프백에만 퍼블리시. 게이트웨이는 이미 `127.0.0.1:hostPort`로만 프록시하므로 정상 경로는 무영향. 실 Docker로 바인딩 IP와 RESTART 후 재바인딩(#71 경로)을 검증하는 회귀 테스트 2건 + mock 1건 추가. 멀티호스트 Docker로 확장할 경우 이 루프백 바인딩과 게이트웨이 프록시 대상을 함께 재검토해야 한다는 함정을 코드 주석으로 남겼다.
  - 실증: 수정 전 `0.0.0.0:52469` + `[::]:52469` 확인 → 수정 후 동등 조건에서 루프백 접속 **성공**, 호스트 LAN IP 접속 **거부**. `inspect` 출력이 아니라 실제 도달 가능성으로 PRD §14.2("서비스 내부 워크스페이스에서만 접근") 위반 차단을 확인했다.
  - 리뷰 `.agent-team/10-review/ae-preview-exposure-review.md`(Thomas) **APPROVE** — Blocking 0 · High 0 · Low 2(비블로킹). **뮤테이션 실험**(`bindIpAndPort`→`bindPort` 되돌림)에서 신규 테스트 3개가 **전부 red** → 셋 다 진짜 회귀 가드임을 확증. 추가 실측: 재시작마다 실제로 다른 포트가 재할당됨(54176→54178→54185) · `docker exec` 경유 npm install 아웃바운드와 bridge egress NAT가 인바운드 퍼블리시와 **독립**임을 확인(U4 §2의 "포트 퍼블리시 유지" 요건과 충돌 없음 — 퍼블리시는 유지하고 HostIp만 좁힌 것) · 644/644 독립 재현 · 컨테이너 누수 0.
    - Low 2건(후속 권고, 비차단, 리뷰 확정 시점 기준 머지 차단 사유 아님): **L1** restart 테스트가 재시작 전/후 포트를 비교하지 않아 "재할당 검증"이라는 이름값을 스스로 단언하지 못함 — `19aab1c`에서 restart 전 `getMappedPort` 캡처 후 `isNotEqualTo` 단언을 추가해 반영 · **L2** `HOST_BIND_IP`와 `PreviewGatewayService`의 `"127.0.0.1"`이 상수 미공유(이번 PR이 만든 문제 아님, 정보성 기록으로 남기고 미반영).
  - Flyway 변경 없음(V1~V30 연속), 신규 엔드포인트·프로퍼티 없음(공개 API 91개 유지). 운영 전제: 게이트웨이(Spring)와 Docker 데몬이 동일 호스트여야 한다는 기존 전제(`PreviewGatewayService`가 이미 `127.0.0.1` 프록시)를 코드로 강제하게 됨(신규 제약 아님) — 멀티호스트/원격 Docker 전환 시 재검토 필요.
  - `.notion` 갱신 완료: `state.md` §2.26 신설 + §3.5/§4.3/§4.13/§5/§6 BI-081 참조 정리, `BACKLOG_STATUS.md` BI-081 Todo→Done(5차 갱신), 이 문서 §1·§3 AE 행 완료 전환.
- **다음 단위: `BI-163~165` Project Settings 나머지(Version Policy/Deployment Defaults/Domain).** 그 외 남은 백로그: WireMock 계약 테스트 인프라(E2E H2/M2) + EnvironmentValueResolver 실주입 seam + EPIC 18 운영 지표(BI-196~201) + `U-sec`(🔴 실 OpenAI API 키 무효 포함 env 이관, 보류). 착수 전 사용자와 우선순위를 확인한다.
- `U-sec`(실 API 키 env 이관 등 민감 작업)는 사용자 승인 전까지 착수하지 않는다.

---

## 2. 단위(Unit) 파이프라인 규칙

- 단위 1개 = **이슈 1개 + 브랜치(`<이름>/<도메인>`, base `develop`)**. PR 은 스쿼시 커밋 1개 단위이고, 한 이슈가 여러 PR 로 나뉠 수 있다(#414 는 PR 9개). Issue/Commit/PR 형식은 `agent.md`를 따른다.
- 완료 기준(Definition of Done):
  1. `./gradlew test` 통과
  2. 해당 영역의 FE 플로우 확인 — 운영 FE 저장소 `Dvely/Dvely_FE`(로컬 `/Users/otter/Dvely/Dvely_FE`) 기준으로 관련 화면/API 호출이 깨지지 않는지 확인한다. `Dvely_FE_test`(API 시험용, 2026-07-19 이후 갱신 없음)와 이 저장소 안의 `Dvely_FE_test/` 사본(gitignore)은 판단 근거로 쓰지 않는다.
- 단위 착수 전 관련 `BACKLOG_STATUS.md` BI 항목과 `state.md` 해당 절을 확인해 중복 작업을 피한다.
- 단위 완료 후 `api.md`/`connection.md`/`state.md`/`BACKLOG_STATUS.md` 중 실제로 바뀐 부분을 함께 갱신한다(Timothy 담당 또는 담당자 합의).
- 민감한 작업(예: 실 API 키/시크릿 이관)은 사용자 승인 후 착수한다.
- 단위 진행 중 발견된 범위 밖 결함/리스크(예: 동시성 이슈)는 해당 단위를 막지 않고 별도 Issue로 분리한다(U5 → Issue #45 사례 참고).

---

## 3. 단위 백로그

| 단위 | 브랜치 | 상태 | 관련 BI/EPIC | 내용 |
|---|---|---|---|---|
| U1 | `danto/fe-verification` | **완료 (2026-07-17)** | - | FE 회귀 검증 + 결함 수정. 백엔드 PR #38, FE PR #4 머지 |
| U2 | `danto/agent-chat` | **완료 (2026-07-17)** | EPIC 05 (Chat Agent) | Agent CHAT 스텝 구현 + `MessageResponse.taskId` 노출. 백엔드 PR #40, FE PR #5 머지 |
| U3 | `danto/environment` | **완료 (2026-07-18)** | BI-152~160 (EPIC 13) | Environment/Secrets 도메인 CRUD+이력, AES 전체 암호화, secret 완전 마스킹. Issue #41 / PR #44 머지 |
| U4 | `danto/preview-ops` | **완료 (2026-07-18)** | BI-082·083·194 (EPIC 07/17) | Preview 컨테이너 상태/로그 조회 API + 격리 정책(자원 상한/capability/no-new-priv/네트워크 격리) + docker-java 3.7.1. Issue #42 / PR #47 머지 |
| U5 | `danto/repo-settings` | **완료 (2026-07-18)** | BI-162·025 (EPIC 02/14) | Repository Settings 조회 API, 레포 연결 해제(비파괴). Issue #43 / PR #46 머지. 동시성 후속: Issue #45 |
| U6 | `danto/deploy-recovery` | **완료 (2026-07-18)** | BI-112·113·186 (EPIC 09/16) | 배포 실패 원인 분석(온디맨드·멱등·LLM+룰 fallback) + 재시도 API. Issue #48 / PR #50 머지, V24 |
| U7 | `danto/infra-settings` | **완료 (2026-07-18)** | BI-121~124·129·097 (EPIC 10/08) | 인프라 설정 저장(4개 provider-중립 enum) + standalone INFRA_OPERATION 승인. Issue #49 / PR #51 머지, V25 |
| Issue #45 | `danto/project-locking` | **완료 (2026-07-18)** | - | Project 동시 쓰기 lost-update 해소. V26 `version` 컬럼 + @Version + 어댑터 버전 가드 2겹, OOLFE 404→409, 경로별 정책(사용자 409/워커 재시도 머신/Agent 1회 재시도). PR #52 머지 |
| Cost & Budget | `danto/cost-budget` | **완료 (2026-07-18)** | BI-144~147·167 (EPIC 12) | 인프라 설정 기반 온더플라이 비용 추정(정적 가격표) + 월 예산 저장/평가. Issue #53 / PR #58 머지, V27 |
| Cloud Ops Agent | `danto/cloud-ops-agent` | **완료 (2026-07-18)** | BI-055·170~173·176·177 (EPIC 05/15) | `AgentType.INFRA_OPERATE` — 자연어 chat 경유 서버 상태/로그/장애분석/재시작. Issue #54 / PR #59 머지, HTTP 엔드포인트 추가 없음 |
| Issue #56 | `danto/result-approval` | **완료 (2026-07-18)** | - | 결과 승인 2단계 게이트 — `ApprovalType.RESULT`, preview→main 반영을 배포와 분리. PR #61 머지, V28. PRD §15.2 예외 개정 포함 |
| Issue #55 | `danto/orchestration-hardening` | **완료 (2026-07-18)** | - | 오케스트레이션 동시성/복구 하드닝 — write-skew 락 계층 통일(ADR-Y1), StuckApprovalSweeper, RUNNING 좀비 해소(AgentExecutionRegistry). PR #63 머지, DDL 없음 |
| Issue #57 | `danto/e2e-fixes` | **완료 (2026-07-19)** | - | task 응답 `retryable`·`pendingApprovalId` 정합(H1/M3 동일 근본원인 해소). PR #65 머지, DDL 없음, 신규 엔드포인트 없음 |
| AD | `danto/audit-log` | **완료 (2026-07-25)** | BI-188~192·195(부분) (EPIC 17) | 감사 로그 도메인 신설 — `audit_logs`(V30, FK 0개) + 16종 액션 카탈로그 + 서비스 10곳 훅 + 조회 API 1개(90→91) + retention 180일. BI-195는 부분 완료(후속 분리, 아래 참고). Issue #74 / PR #75 머지 |
| AE | `danto/preview-exposure` | **완료 (2026-07-25)** | BI-081/G1 (EPIC 07/17) | preview 컨테이너 호스트 포트를 루프백에만 바인딩해 외부 직접 접근 차단(G1). 644/644, 리뷰 APPROVE(Low 2, L1 반영). Issue #76 / PR #78 머지, main `af221a7` |
| AG | `danto/preview-gateway-authz` | **완료 (2026-08-15)** | - | preview 게이트웨이 인가 — G2(소유권 쿠키 발급 `POST /preview-sessions/{id}/access` + 게이트웨이 401) · G4(발급 시 accessToken 회전). 726/726, DDL 없음. Issue #77 / PR #104 머지, main `113abf0`. FE 연동 `Dvely_FE` PR #30 머지·배포 완료 |
| U-sec | `danto/security` | **완료 (2026-09-20) · PR #365 머지** | - | 실 API 키 등 민감정보 정리 — 서버 키 경로 자체를 없애고 AI 실행을 BYOK 전용으로 바꿨다(Issue #364). 추적/로그 민감정보는 `SecretRedactor`·docker-java 로거 핀(#425)으로 정리. `state.md` §3.15·§4.32 |
| CA | `danto/coding-agent-byok` | **완료 (2026-09-07) · PR #245 머지** | EPIC 05 (Agent) | 외부 AI 코딩 에이전트 개인계정 연동(BYOK). 사용자 본인 공식 API 키로 Claude Code / Codex CLI를 격리 컨테이너에서 헤드리스 실행. 변형 A(서버측) 1차 범위. 구독 임베딩·세션 가로채기·우회는 비목표. 설계 `docs/byok-coding-agent-design.md`, 요구사항 `srs.md`, PRD 부록 A-1. V45(develop 이 V43·V44 연속 선점). PR 5분할 + 실측 수정 3건, 커밋 10개, 테스트 1166개 통과, CI 성공. Issue #242. CODE 스텝 배선은 Issue #325 로 분리했고 2026-09-10 완료(이슈 종료)됐다(`state.md` §4.21) |
| SEC-preview | (unhak) | **완료 (2026-10-18 이슈 종료)** — 1~3단계 적용, egress 허용목록은 기본 비활성 | EPIC 07 (Preview) | 프리뷰 컨테이너의 사용자 코드 실행 격리 — 워크스페이스 소유자를 node 로 통일. `cap-drop ALL` 이 `DAC_OVERRIDE` 를 떼는 것이 설계를 결정한다(root 가 node 소유 트리에 못 씀 → 주인이 하나여야 함). 순서: 빌드 컨테이너 분리 → 워크스페이스를 처음부터 node → exec 기본 뒤집기 → (별건) egress 허용목록. Issue #332, `state.md` §4.25·§4.28·§4.30. egress 프록시 접속 상한은 #466 에서 세션별로 바꿨다 |
| PAT | `danto/agent-pat` | **완료 (2026-09-10) · PR #306 머지** | EPIC 05 (Agent) | 에이전트용 개인 액세스 토큰. MC 단위의 유일한 선행 요건. 해시 저장, `qp_` 접두사 필터 분기, 스코프는 HTTP 메서드로 강제. 엔드포인트 3개, V60. 실 서버 HTTP 검증 10건 통과. Issue #304, `state.md` §4.22, `api.md` §18 |
| MC | `danto/agent-pat` | **완료 (2026-09-10) · PR #306 머지** | EPIC 05 (Agent) | 에이전트 연동 — MCP 서버 + npm CLI 오픈소스 제공. 사용자의 Claude Code·Codex 가 Qeploy 를 도구로 호출한다(CA 와 방향이 반대라 컴플라이언스 이슈 없음, AI 비용 0). 선행: 개인 액세스 토큰(PAT) — 현행 JWT 는 1시간이라 헤드리스 불가. 설계 `docs/qeploy-mcp-cli-design.md`, 요구사항 `srs.md` §B, PRD 부록 A-2 |

이후 백로그(단위 편성 전, `BACKLOG_STATUS.md` Backlog 참고):

- `BI-163~165` Project Settings 나머지(Version Policy/Deployment Defaults/Domain) — **다음 단위 1순위**
- ~~**Issue #115** 프리뷰 serve 프로세스 종료 실패~~ — **완료(2026-08-25 close)**. 인접 결함이던 `DockerContainerService.exec` 종료코드 미확인도 `execWithExitCode` 분리로 해소됐다
- ~~**Issue #116** Next/Vue CLI/SvelteKit/Gatsby/Astro/Nuxt base 주입~~ — **완료(2026-09-10 close)**
- ~~**Issue #117** 라우터 basename 고정 앱이 프리뷰에서 빈 화면~~ — **완료(2026-09-10 close)**

> ⚠️ 위 셋은 **2026-09-24 에 확인해 보니 이미 닫혀 있었는데 이 절만 "1순위 후보" 로 남아 있었다.** 같은 형태가 같은 날 한 번 더 있었다 — #367·#370·#372·#376 이 main 에 반영된 뒤에도 열려 있었다(`Closes #N` 이 `develop` 대상 PR 에 있으면 GitHub 이 자동으로 닫지 않는다). **develop-first 흐름에서는 릴리스 뒤 이슈를 수동으로 닫고 이 절도 같이 손대야 한다.** 원장이 끝난 일을 1순위로 가리키면 다음 세션이 그걸 다시 판다.
- EPIC 18 운영 지표(BI-196~201), Preview 런타임 확장(BI-079·085~087 — BI-090~092 는 2026-10-20 대조에서 Done 확인), 도메인 확장(BI-141·142), GCP 배포(BI-130 은 AWS 만 있어 Doing, BI-131 — IaC 설계 선행)
- ~~BI-195 후속 분리분~~ — **완료.** GitHub App 설치 권한 확인·축소(#414, 2026-10-15 종료), G5 컨테이너 git 자격 평문 제거(#413, 2026-10-18 종료). 남은 관찰(사용자 OAuth 토큰 → installation 토큰 전환, `administration` 권한)은 `state.md` §3.15

Audit Log(Issue #74, BI-188~192)는 완료했다(2026-07-25, §1 참고). Issue #62(결과 승인 리뷰 Low 등급 잔여)·#64(배포 재시도 TOCTOU 경합)도 각각 PR #68·PR #67로 이미 완료되었다(§1의 2026-07-19 항목 참고) — 이 목록에 남아 있던 것은 §1을 갱신한 뒤 이 절을 함께 갱신하지 않아 발생한 지연이었다(이번 개정에서 정정). `U-sec`·`CA`·`SEC-preview`·BI-195 후속도 같은 이유로 2026-10-20 에 상태를 바로잡았다. 우선순위가 바뀌면 이 표를 먼저 갱신한다.

---

## 4. 세션 인계 규칙

1. 새 세션 시작 시 `/resume` 직후 이 문서(`ROADMAP.md`)의 "1. 현재 상태"를 먼저 확인한다.
2. 작업 중 단위가 바뀌거나(Unit 완료/착수) 우선순위가 바뀌면 "1. 현재 상태"와 "3. 단위 백로그"의 상태 컬럼을 즉시 갱신한다.
3. 세션 종료 시:
   - "1. 현재 상태"에 마지막 진행 지점을 남긴다(어떤 단위, 어디까지, 다음에 무엇을 할지).
   - `/save-session`을 실행한다.
4. 단위 완료 시 이 문서뿐 아니라 `state.md`의 "한 것"/"해야 할 것", `BACKLOG_STATUS.md`의 해당 BI 상태(Todo/Doing → Done)도 함께 갱신한다.

---

## 5. 참고 문서

- 요구사항 정본: `prd.md` (기존 §0~§29 요구사항 텍스트 수정 금지, 개정은 말미 "부록 A. 개정 이력"에 append-only)
- 단위 요구사항(SRS): `srs.md`
- 구현 상태: `state.md`
- API 계약: `api.md`
- 모듈 연결: `connection.md`
- 컨벤션 SSOT: `agent.md`
- PRD 백로그 원장: `BACKLOG_STATUS.md`
