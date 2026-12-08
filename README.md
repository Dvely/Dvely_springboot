# Dvely_springboot         
 
> **⚠️ 서비스 일시 중단 (2026-10-30부터)** — 운영 서버 사정으로 Qeploy 서비스를 일시 중단했습니다. 웹 프론트([qeploy.com](https://qeploy.com))는 GitHub Pages 로 옮겨 소개·템플릿만 열려 있고, 이 백엔드는 지금 어디에서도 서비스되지 않습니다. 로그인, 프로젝트 생성·관리, 배포, 도메인 연결, MCP·CLI(`@qeploy/*`) 연동이 동작하지 않습니다. 현황은 [`.notion/ROADMAP.md`](.notion/ROADMAP.md) "1. 현재 상태"에 있습니다.

AI를 활용하여 웹 서비스를 생성, 수정, 배포까지 자동으로 처리하는 플랫폼입니다.    
사용자는 자연어로 요구사항을 입력하면 실시간으로 웹사이트를 생성하고,
변경 사항을 즉시 반영하며 최종적으로 배포할 수 있습니다.

## ☕ Java Version

- Java 25 사용
- Project SDK: 25 

### ⚠️ 주의
 
- Java 25 이상 환경에서 실행을 권장합니다.
- IntelliJ에서 Project SDK를 25로 설정해야 정상 실행됩니다.

## 🏗️ 구조

본 프로젝트는 **DDD + 레이어드 아키텍처**를 기반으로 설계되었으며, 각 레이어는 명확한 책임과 규칙을 가진다.  
이를 통해 **유지보수성, 확장성, 테스트 용이성**을 확보한다.

---

### 1️⃣ Presentation Layer

#### 역할

- HTTP 요청 수신
- Request DTO 파싱
- 인증 사용자 정보 추출
- Application Service 호출
- Response DTO 반환

#### 규칙

- ❌ 비즈니스 로직 작성 금지
- ❌ 외부 API 직접 호출 금지
- ❌ JPA Repository 직접 호출 금지

#### 구성 설명

- controller
  - REST API 진입점
  - ex) ProjectController
- dto
  - request / response 분리
  - ex) CreateProjectRequest, ProjectResponse
- mapper
  - DTO ↔ Application Command/Result 변환
- advice
  - 전역 예외 처리 (@ControllerAdvice)

---

### 2️⃣ Application Layer

#### 역할

- 유스케이스 실행
- 트랜잭션 경계 관리
- 도메인 객체 조합
- 외부 연동 호출 순서 제어
- Command / Query 처리

#### 규칙

- 핵심 비즈니스 로직은 Domain에 위임
- Controller와 Domain 사이의 흐름 조율 담당
- 상태 변경 orchestration 담당

#### 구성 설명

- service
  - command / query 분리
  - ex) ProjectCommandService
- dto
  - 내부 처리용 DTO
  - command / result 구분
- facade
  - 여러 서비스 orchestration (선택)
  - ex) DeploymentFacade
- mapper
  - DTO ↔ Domain 변환
- port
  - in: use case 인터페이스
  - out: 외부 의존성 인터페이스 (Repository, 외부 API)

---

### 3️⃣ Domain Layer

#### 역할

- 핵심 비즈니스 규칙 정의
- Entity
- Value Object
- Aggregate Root
- 도메인 서비스
- 상태 Enum
- Repository 인터페이스

#### 규칙

- ❌ 외부 API를 몰라야 함
- ❌ DTO 의존 금지
- 도메인은 "무엇이 가능한가"를 정의

#### 구성 설명

- entity
  - 핵심 도메인 객체
  - ex) Project, Deployment
- value
  - 값 객체 (불변)
  - ex) ProjectName, DomainName
- enum
  - 상태 관리
  - ex) DeploymentStatus
- aggregate
  - Aggregate Root 정의
- service
  - 도메인 서비스 (Entity로 해결 안 되는 로직)
- repository
  - 인터페이스만 존재
  - ex) ProjectRepository
- event
  - 도메인 이벤트
  - ex) DeploymentStartedEvent

---

### 4️⃣ Infrastructure Layer

#### 역할

- JPA 엔티티 매핑
- Repository 구현체
- 외부 API 클라이언트 (GitHub, Cloudflare 등)
- 외부 응답 데이터 매핑
- 스케줄러 / 비동기 처리
- DB 영속성 처리

#### 규칙

- Domain Layer의 인터페이스를 구현
- 외부 연동 세부사항을 외부에 노출하지 않음

#### 구성 설명

- persistence
  - JPA 관련 구현
  - entity: DB 매핑용 엔티티
  - repository: Domain Repository 구현체
  - mapper: Entity ↔ Domain 변환
- external
  - 외부 API 클라이언트
  - ex) GithubRepositoryClient, CloudflareDnsClient
- config
  - Spring 설정
- scheduler
  - 배치 / cron 작업
- async
  - 비동기 처리

---

### 🔥 핵심 원칙

- 도메인은 외부로부터 **완전히 독립적**이어야 한다.
- Application은 **흐름만 제어**하고, 로직은 Domain에 위임한다.
- Presentation은 **입출력에만 집중**한다.
- Infrastructure는 **구현 세부사항을 캡슐화**한다.

---

## 🛠 Tech Stack

- Spring Boot
- Spring Data JPA
- Validation
- Lombok
- Gradle
- swagger UI

## API 응답과 CORS

일반 JSON API는 성공과 오류 모두 `status`, `code`, `message`, `data` 필드를 갖는 공통 응답 형식을 사용한다. `204 No Content`, GitHub callback redirect, webhook 접수, preview byte proxy, SSE stream은 해당 HTTP 형식을 그대로 유지한다.

CORS origin은 `QEPLOY_CORS_ALLOWED_ORIGINS`, origin pattern은 `QEPLOY_CORS_ALLOWED_ORIGIN_PATTERNS`로 설정한다. `dev` profile은 origin이 없을 때 `http://localhost:5173`을 기본값으로 사용하며, `prod` profile은 명시적인 환경설정이 필요하다.

## 🚀 주요 기능

- GitHub OAuth 및 GitHub App 연동
- 프로젝트 생성과 GitHub 저장소 연결
- AI Agent 기반 웹 프로젝트 생성 및 수정
- Docker 기반 빌드와 미리보기
- GitHub 버전 관리 및 GitHub Pages 배포
- 관리형 서브도메인과 커스텀 도메인 연결
- 프로젝트별 대화 기록과 휴지통 관리
- AWS/GCP 클라우드 계정 연결
