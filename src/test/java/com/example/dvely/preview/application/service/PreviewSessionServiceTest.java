package com.example.dvely.preview.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.TaskStatus;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.preview.application.result.PreviewSessionInfo;
import com.example.dvely.preview.domain.value.PreviewSessionStatus;
import com.example.dvely.auth.infrastructure.config.JwtProperties;
import com.example.dvely.config.CorsProperties;
import com.example.dvely.preview.infrastructure.config.PreviewGatewayUrlResolver;
import com.example.dvely.preview.infrastructure.config.PreviewProperties;
import com.example.dvely.preview.infrastructure.persistence.entity.PreviewSessionEntity;
import com.example.dvely.preview.infrastructure.persistence.repository.SpringDataPreviewSessionRepository;
import com.example.dvely.preview.infrastructure.security.PreviewAccessCookies;
import com.example.dvely.common.exception.NotFoundException;
import com.example.dvely.agent.infrastructure.docker.ContainerRole;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class PreviewSessionServiceTest {

    // ── Agent 세션도 PROVISIONING 을 거친다 ────────────────────────────────────────────

    @Test
    void agentSessionStartsAsProvisioningNotActive() {
        // acquire 는 CodeAgentService 가 LLM 작업을 시작하기 전에 불린다. 그 시점에 ACTIVE 로
        // 만들어두면 FE 가 "열면 보인다"로 읽고 iframe 을 붙였다가 빌드가 끝날 때까지 502 만 본다.
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        TaskStore taskStore = mock(TaskStore.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, taskStore, properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        when(taskStore.get("task-1")).thenReturn(task());
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.empty());
        when(dockerService.createAndStartContainer(eq(ContainerRole.PREVIEW), eq(1L), any(String.class), eq(11L), eq(21L), eq("task-1"), anyLong()))
                .thenReturn("container-1");
        when(dockerService.getContainerIp("container-1")).thenReturn("172.18.0.2");
        when(repository.save(any(PreviewSessionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.acquire("task-1");

        org.mockito.ArgumentCaptor<PreviewSessionEntity> captor =
                org.mockito.ArgumentCaptor.forClass(PreviewSessionEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(PreviewSessionStatus.PROVISIONING.name());
    }

    @Test
    void anAgentPreviewIsCheckedAgainstTheUserLimitBeforeItStartsAndAfterTheRowIsSaved() {
        // #509: CODE 스텝의 컨테이너도 사용자별 프리뷰 상한 안에서 뜬다. 넘치면 컨테이너를 띄우지 않고 던진다.
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        TaskStore taskStore = mock(TaskStore.class);
        PreviewCapacity capacity = mock(PreviewCapacity.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, taskStore, properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), capacity
        );
        when(taskStore.get("task-1")).thenReturn(task());
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.empty());
        when(dockerService.createAndStartContainer(eq(ContainerRole.PREVIEW), eq(1L), any(String.class), eq(11L), eq(21L), eq("task-1"), anyLong()))
                .thenReturn("container-1");
        when(dockerService.getContainerIp("container-1")).thenReturn("172.18.0.2");
        when(repository.save(any(PreviewSessionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.acquire("task-1");

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(capacity, dockerService, repository);
        order.verify(capacity).makeRoom(1L);
        order.verify(dockerService).createAndStartContainer(any(), any(), anyString(), any(), any(), any(), anyLong());
        order.verify(repository).save(any(PreviewSessionEntity.class));
        order.verify(capacity).confirm(eq(1L), any(PreviewSessionEntity.class));

        org.mockito.Mockito.doThrow(new com.example.dvely.common.limit.UserLimitExceededException(
                        com.example.dvely.common.response.ErrorCode.PREVIEW_LIMIT_EXCEEDED, "limit"))
                .when(capacity).makeRoom(1L);
        org.mockito.Mockito.clearInvocations(dockerService);

        assertThatThrownBy(() -> service.acquire("task-1"))
                .isInstanceOf(com.example.dvely.common.limit.UserLimitExceededException.class);
        verify(dockerService, never()).createAndStartContainer(any(), any(), anyString(), any(), any(), any(), anyLong());
    }

    @Test
    void markServingPromotesProvisioningSessionToActive() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, mock(DockerContainerService.class), mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity provisioning = provisioningSession();
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.PROVISIONING.name()))
                .thenReturn(Optional.of(provisioning));

        service.markServing("task-1");

        assertThat(provisioning.getStatus()).isEqualTo(PreviewSessionStatus.ACTIVE.name());
        verify(repository).save(provisioning);
    }

    @Test
    void markServeFailedClosesTheSessionWithAReasonInsteadOfLeavingItProvisioning() {
        // PROVISIONING 인 채로 두면 FE 가 준비 중 스켈레톤을 무한히 돌린다.
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, mock(DockerContainerService.class), mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity provisioning = provisioningSession();
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.PROVISIONING.name()))
                .thenReturn(Optional.of(provisioning));

        service.markServeFailed("task-1", "빌드는 끝났지만 프리뷰 서버를 시작하지 못했습니다.");

        assertThat(provisioning.getStatus()).isEqualTo(PreviewSessionStatus.FAILED.name());
        assertThat(provisioning.getFailureReason()).contains("프리뷰 서버를 시작하지 못했습니다");
        verify(repository).save(provisioning);
    }

    @Test
    void findByTaskIdStaysEmptyWhileProvisioning() {
        // ChangeService / ResultApprovalGate / RepositoryBindingGate 가 이 조회를 쓴다. 전부
        // startPreviewServer 이후에 도는 코드라 그때는 ACTIVE 지만, 순서가 뒤집히면 빈다는 것을
        // 고정해둔다.
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, mock(DockerContainerService.class), mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.empty());

        assertThat(service.findByTaskId("task-1")).isEmpty();
    }

    private PreviewSessionEntity provisioningSession() {
        return new PreviewSessionEntity(
                "session-1", "token-1", 1L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/api/v1/previews/session-1/token-1/",
                java.time.LocalDateTime.now().plusMinutes(30),
                PreviewSessionStatus.PROVISIONING
        );
    }

    @Test
    void createsTaskScopedGatewaySession() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        TaskStore taskStore = mock(TaskStore.class);
        PreviewProperties properties = properties();
        PreviewSessionService service = new PreviewSessionService(
                repository,
                dockerService,
                taskStore,
                properties,
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        when(taskStore.get("task-1")).thenReturn(task());
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.empty());
        when(dockerService.createAndStartContainer(
                eq(ContainerRole.PREVIEW),
                eq(1L),
                any(String.class),
                eq(11L),
                eq(21L),
                eq("task-1")
        )).thenReturn("container-1");
        when(dockerService.getContainerIp("container-1")).thenReturn("172.18.0.2");
        when(repository.save(any(PreviewSessionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        PreviewSessionInfo result = service.acquire("task-1");

        assertThat(result.taskId()).isEqualTo("task-1");
        assertThat(result.projectId()).isEqualTo(11L);
        assertThat(result.conversationId()).isEqualTo(21L);
        assertThat(result.publicUrl()).startsWith("https://preview.qeploy.test/api/v1/previews/");
        assertThat(result.publicUrl()).doesNotContain("32768", "localhost");
    }

    @Test
    void cleanupRemovesExpiredContainer() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                dockerService,
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity expired = new PreviewSessionEntity(
                "session-1",
                "token",
                1L,
                11L,
                21L,
                "task-1",
                "container-1",
                "172.18.0.2",
                "https://preview.qeploy.test/session-1/",
                LocalDateTime.now().minusMinutes(1)
        );
        when(repository.findByStatusInAndExpiresAtBefore(
                any(),
                any(LocalDateTime.class)
        )).thenReturn(List.of(expired));
        when(repository.save(expired)).thenReturn(expired);

        service.cleanupExpired();

        assertThat(expired.getStatus()).isEqualTo(PreviewSessionStatus.EXPIRED.name());
        verify(dockerService).removeContainer("container-1");
    }

    /**
     * 게이트웨이가 안쪽 앱 도달 실패를 확인하면(컨테이너는 살아있으나 서버 프로세스 死), ACTIVE 세션을
     * EXPIRED 로 닫고 컨테이너를 회수한다 — findCurrent 가 "없음"으로 답해 FE 가 CTA 로 self-heal 한다.
     */
    @Test
    void reclaimUnreachableExpiresActiveSessionAndRemovesContainer() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity active = new PreviewSessionEntity(
                "session-1", "token", 1L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/session-1/", LocalDateTime.now().plusMinutes(30)
        );   // 10-arg 생성자 → status 기본 ACTIVE
        when(repository.findById("session-1")).thenReturn(Optional.of(active));
        when(repository.save(active)).thenReturn(active);

        boolean reclaimed = service.reclaimUnreachable("session-1");

        assertThat(reclaimed).isTrue();
        assertThat(active.getStatus()).isEqualTo(PreviewSessionStatus.EXPIRED.name());
        verify(dockerService).removeContainer("container-1");
    }

    /** 이미 ACTIVE 가 아니면(다른 요청이 방금 회수했거나 만료) 아무것도 하지 않는다 — 이중 회수 방지. */
    @Test
    void reclaimUnreachableIsNoOpWhenSessionNotActive() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity alreadyClosed = new PreviewSessionEntity(
                "session-1", "token", 1L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/session-1/", LocalDateTime.now().plusMinutes(30),
                PreviewSessionStatus.EXPIRED
        );
        when(repository.findById("session-1")).thenReturn(Optional.of(alreadyClosed));

        boolean reclaimed = service.reclaimUnreachable("session-1");

        assertThat(reclaimed).isFalse();
        verify(dockerService, org.mockito.Mockito.never())
                .removeContainer(org.mockito.ArgumentMatchers.anyString());
    }

    /**
     * 프로젝트 단위 프리뷰의 준비(clone/install/build)는 비동기라, 그 도중 앱이 재시작되면 어느
     * 상태로도 가지 못한 PROVISIONING 행이 컨테이너를 붙든 채 남는다. 청소기가 이 행을 EXPIRED 로
     * 닫아버리면 사용자 화면에는 "프리뷰 없음"만 남아 왜 안 떴는지 알 수 없으므로, 사유가 남는
     * FAILED 로 닫는다.
     */
    @Test
    void cleanupFailsProvisioningSessionThatNeverFinished() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                dockerService,
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity stuck = new PreviewSessionEntity(
                "session-2",
                "token-2",
                1L,
                11L,
                null,
                null,
                "container-2",
                "172.18.0.3",
                "https://preview.qeploy.test/session-2/",
                LocalDateTime.now().minusMinutes(1),
                PreviewSessionStatus.PROVISIONING
        );
        when(repository.findByStatusInAndExpiresAtBefore(any(), any(LocalDateTime.class)))
                .thenReturn(List.of(stuck));
        when(repository.save(stuck)).thenReturn(stuck);

        service.cleanupExpired();

        assertThat(stuck.getStatus()).isEqualTo(PreviewSessionStatus.FAILED.name());
        assertThat(stuck.getFailureReason()).contains("제한 시간");
        verify(dockerService).removeContainer("container-2");
    }

    // Issue #71 (High): after a CloudOps RESTART, the caller (InfraOpsAgentService) re-queries
    // Docker's newly assigned ephemeral host port and must be able to persist it here so
    // PreviewGatewayService's next proxy lookup reads the fresh port instead of the stale
    // pre-restart one — that's the actual fix; this pins the persistence half of it in isolation
    // from InfraOpsAgentService's own (mocked) regression test.
    @Test
    void updateContainerIpPersistsNewAddressAndReturnsRefreshedInfo() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity session = new PreviewSessionEntity(
                "session-1", "token", 1L, 11L, 21L, "task-1",
                "container-1", "172.18.0.2", "https://preview.qeploy.test/session-1/",
                LocalDateTime.now().plusMinutes(30)
        );
        when(repository.findById("session-1")).thenReturn(Optional.of(session));
        when(repository.save(session)).thenReturn(session);

        PreviewSessionInfo result = service.updateContainerIp("session-1", "172.18.0.9");

        // The row mutates in place (rebindPort), and the returned info reflects the new port —
        // publicUrl is untouched (it never encoded the old port to begin with).
        assertThat(session.getContainerIp()).isEqualTo("172.18.0.9");
        assertThat(result.containerIp()).isEqualTo("172.18.0.9");
        assertThat(result.publicUrl()).isEqualTo("https://preview.qeploy.test/session-1/");
        verify(repository).save(session);
    }

    @Test
    void updateHostPortThrowsWhenSessionMissing() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        when(repository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateContainerIp("missing", "172.18.0.9"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("missing");
    }

    @Test
    void findActiveByProjectDelegatesToOwnerScopedFinder() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity active = new PreviewSessionEntity(
                "session-1", "token", 1L, 11L, 21L, "task-1",
                "container-1", "172.18.0.2", "https://preview.qeploy.test/session-1/",
                LocalDateTime.now().plusMinutes(30)
        );
        when(repository.findFirstByProjectIdAndOwnerUserIdAndStatusOrderByLastAccessedAtDesc(
                11L, 1L, PreviewSessionStatus.ACTIVE.name()
        )).thenReturn(Optional.of(active));

        Optional<PreviewSessionInfo> result = service.findActiveByProject(11L, 1L);

        assertThat(result).isPresent();
        assertThat(result.get().containerId()).isEqualTo("container-1");
        verify(repository).findFirstByProjectIdAndOwnerUserIdAndStatusOrderByLastAccessedAtDesc(
                11L, 1L, PreviewSessionStatus.ACTIVE.name());
    }

    @Test
    void findActiveByProjectReturnsEmptyWhenNoActiveSessionForOwner() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        when(repository.findFirstByProjectIdAndOwnerUserIdAndStatusOrderByLastAccessedAtDesc(
                11L, 1L, PreviewSessionStatus.ACTIVE.name()
        )).thenReturn(Optional.empty());

        assertThat(service.findActiveByProject(11L, 1L)).isEmpty();
    }

    /** 게이트웨이 오리진 해석은 PreviewGatewayUrlResolverTest 가 따로 검증한다. */
    private PreviewGatewayUrlResolver gatewayUrlResolver() {
        return new PreviewGatewayUrlResolver(properties(), new CorsProperties(List.of(), List.of()));
    }

    private PreviewAccessCookies accessCookies() {
        return new PreviewAccessCookies(
                new JwtProperties("test-secret-key-that-is-long-enough-32", 3600000L, 7200000L));
    }

    // ── 저장소 없는 프로젝트의 후속 작업은 살아 있는 프리뷰를 이어 받는다 ─────────────────────────

    private AgentTask taskOf(String taskId, TaskStatus status, Long conversationId) {
        return new AgentTask(taskId, 1L, 11L, conversationId, status, null, null, null, null, Instant.now());
    }

    private PreviewSessionEntity activeSessionOf(String taskId) {
        return new PreviewSessionEntity(
                "session-1", "token-1", 1L, 11L, 21L, taskId, "container-1", "172.18.0.2",
                "https://preview.qeploy.test/api/v1/previews/session-1/token-1/",
                java.time.LocalDateTime.now().plusMinutes(30),
                PreviewSessionStatus.ACTIVE
        );
    }

    @Test
    void aFollowUpTaskAdoptsTheProjectsLivePreviewOnceThePreviousTaskIsDone() {
        // 앞 작업이 만든 앱은 그 컨테이너 안에만 있다. 새 빈 컨테이너를 만들면 "이 버튼만 크게" 가 빈 작업 공간에서 시작한다
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        TaskStore taskStore = mock(TaskStore.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, taskStore, properties(), gatewayUrlResolver(), accessCookies(),
                mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class));
        PreviewSessionEntity session = activeSessionOf("task-1");
        when(taskStore.get("task-2")).thenReturn(taskOf("task-2", TaskStatus.RUNNING, 22L));
        when(taskStore.get("task-1")).thenReturn(taskOf("task-1", TaskStatus.WAITING_RESULT_APPROVAL, 21L));
        when(repository.findByTaskIdAndStatus("task-2", PreviewSessionStatus.ACTIVE.name())).thenReturn(Optional.empty());
        when(repository.findFirstByProjectIdAndOwnerUserIdAndStatusOrderByLastAccessedAtDesc(11L, 1L, PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(session));
        when(dockerService.isContainerRunning("container-1")).thenReturn(true);

        assertThat(service.adoptProjectPreview("task-2")).isTrue();

        assertThat(session.getTaskId()).isEqualTo("task-2");
        assertThat(session.getConversationId()).isEqualTo(22L);
        assertThat(session.getContainerId()).isEqualTo("container-1");
        verify(repository).save(session);
        verify(dockerService, never()).createAndStartContainer(any(), any(), any(), any(), any(), any(), anyLong());
    }

    @Test
    void aPreviewStillInUseByARunningTaskIsNotAdopted() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        TaskStore taskStore = mock(TaskStore.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, taskStore, properties(), gatewayUrlResolver(), accessCookies(),
                mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class));
        PreviewSessionEntity session = activeSessionOf("task-1");
        when(taskStore.get("task-2")).thenReturn(taskOf("task-2", TaskStatus.RUNNING, 21L));
        when(taskStore.get("task-1")).thenReturn(taskOf("task-1", TaskStatus.RUNNING, 21L));
        when(repository.findByTaskIdAndStatus("task-2", PreviewSessionStatus.ACTIVE.name())).thenReturn(Optional.empty());
        when(repository.findFirstByProjectIdAndOwnerUserIdAndStatusOrderByLastAccessedAtDesc(11L, 1L, PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(session));
        when(dockerService.isContainerRunning("container-1")).thenReturn(true);

        assertThat(service.adoptProjectPreview("task-2")).isFalse();
        assertThat(session.getTaskId()).isEqualTo("task-1");
        verify(repository, never()).save(any(PreviewSessionEntity.class));
    }

    @Test
    void aDeadContainerIsNotAdopted() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        TaskStore taskStore = mock(TaskStore.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, dockerService, taskStore, properties(), gatewayUrlResolver(), accessCookies(),
                mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class));
        when(taskStore.get("task-2")).thenReturn(taskOf("task-2", TaskStatus.RUNNING, 21L));
        when(repository.findByTaskIdAndStatus("task-2", PreviewSessionStatus.ACTIVE.name())).thenReturn(Optional.empty());
        when(repository.findFirstByProjectIdAndOwnerUserIdAndStatusOrderByLastAccessedAtDesc(11L, 1L, PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(activeSessionOf("task-1")));
        when(dockerService.isContainerRunning("container-1")).thenReturn(false);

        assertThat(service.adoptProjectPreview("task-2")).isFalse();
        verify(repository, never()).save(any(PreviewSessionEntity.class));
    }

    // ── 저장소 연결 승인 유예 ──────────────────────────────────────────────────────────

    @Test
    void approvalHoldPushesTheExpiryOut() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository, mock(DockerContainerService.class), mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity session = activeSessionExpiringIn(Duration.ofMinutes(30));
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(session));
        when(repository.save(any(PreviewSessionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.holdForApproval("task-1");

        assertThat(session.getExpiresAt()).isAfter(LocalDateTime.now().plusHours(5));
    }

    @Test
    void aPreviewAccessNeverPullsTheHoldBackIn() {
        // 유예를 걸어도 바로 뒤에 FE 가 프리뷰를 자동으로 띄우면 게이트웨이 접근이 일어난다.
        // touch 가 만료를 무조건 now+ttl 로 덮어쓰던 시절에는 그 한 번으로 유예가 통째로
        // 지워졌다 — 유예는 프리뷰를 한 번도 열지 않았을 때만 살아남았다(2026-08-18 운영 실측).
        // 갱신이 단일 UPDATE 로 바뀐 뒤에도(7-1) 그 UPDATE 가 싣는 만료가 유예여야 한다.
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = gatewayService(repository);
        PreviewSessionEntity held = activeSessionExpiringIn(Duration.ofHours(6));
        lastAccessedMinutesAgo(held, 5);   // 스로틀을 지나 실제로 갱신이 나가게 한다
        when(repository.findByIdAndAccessTokenAndStatus(
                "session-1", "token-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(held));

        service.resolveGateway("session-1", "token-1");

        ArgumentCaptor<LocalDateTime> expiresAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).touchAccess(eq("session-1"), any(), expiresAt.capture(), any());
        assertThat(expiresAt.getValue()).isAfter(LocalDateTime.now().plusHours(5));
    }

    // ── 게이트웨이 접근 갱신 스로틀 (Issue #342, 7-1) ──────────────────────────────────

    /**
     * 프리뷰 페이지 한 번의 로드는 문서 1 + 자산 N 개의 요청이고, 그 전부가 이 조회를 지난다.
     * 예전에는 요청마다 엔티티를 고쳐 {@code save} 했으므로 같은 행에 UPDATE 가 N+1 번 나가고
     * 그만큼 쓰기 락이 잡혔다. 스로틀 안에서는 <b>쓰기가 아예 없어야</b> 한다.
     */
    @Test
    void assetRequestsWithinTheThrottleWindowWriteNothing() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = gatewayService(repository);
        // 방금 만든 행 = lastAccessedAt 이 now — 스로틀 안이다.
        PreviewSessionEntity session = activeSessionExpiringIn(Duration.ofMinutes(30));
        when(repository.findByIdAndAccessTokenAndStatus(
                "session-1", "token-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(session));

        for (int i = 0; i < 20; i++) {
            assertThat(service.resolveGateway("session-1", "token-1")).isPresent();
        }

        verify(repository, never()).touchAccess(anyString(), any(), any(), any());
        verify(repository, never()).save(any(PreviewSessionEntity.class));
    }

    /** 스로틀을 넘긴 접근은 엔티티 저장이 아니라 단일 UPDATE 한 번으로 갱신한다. */
    @Test
    void anAccessOlderThanTheThrottleWindowIsRefreshedWithOneUpdate() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = gatewayService(repository);
        PreviewSessionEntity session = activeSessionExpiringIn(Duration.ofMinutes(30));
        lastAccessedMinutesAgo(session, 5);
        when(repository.findByIdAndAccessTokenAndStatus(
                "session-1", "token-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(session));

        service.resolveGateway("session-1", "token-1");

        ArgumentCaptor<LocalDateTime> expiresAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).touchAccess(eq("session-1"), any(), expiresAt.capture(), any());
        assertThat(expiresAt.getValue()).isAfter(LocalDateTime.now().plusMinutes(29));
        verify(repository, never()).save(any(PreviewSessionEntity.class));
    }

    /**
     * 스로틀은 <b>Sec-Fetch-Dest 를 보지 않는다.</b> "문서 탐색일 때만 갱신"으로 바꾸면 열어둔
     * 프리뷰가 XHR/SSE 로만 쓰이는 동안 연장이 끊겨 사용 중인 세션이 만료되고, 게이트웨이의 인가
     * 판정이 쓰는 헤더가 갱신 정책에도 얽힌다. 서브리소스 요청 하나만으로도 연장돼야 한다.
     */
    @Test
    void aSubresourceRequestStillExtendsTheExpiryOnceTheWindowHasPassed() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = gatewayService(repository);
        PreviewSessionEntity session = activeSessionExpiringIn(Duration.ofMinutes(2));
        lastAccessedMinutesAgo(session, 5);
        when(repository.findByIdAndAccessTokenAndStatus(
                "session-1", "token-1", PreviewSessionStatus.ACTIVE.name()))
                .thenReturn(Optional.of(session));

        // resolveGateway 는 자산 요청과 문서 요청을 구분하지 않는다 — 같은 한 가지 경로다.
        service.resolveGateway("session-1", "token-1");

        ArgumentCaptor<LocalDateTime> expiresAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).touchAccess(eq("session-1"), any(), expiresAt.capture(), any());
        assertThat(expiresAt.getValue()).isAfter(LocalDateTime.now().plusMinutes(29));
    }

    private PreviewSessionService gatewayService(SpringDataPreviewSessionRepository repository) {
        return new PreviewSessionService(
                repository, mock(DockerContainerService.class), mock(TaskStore.class),
                properties(), gatewayUrlResolver(), accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
    }

    /** 엔티티에 lastAccessedAt 세터가 없으므로(도메인 불변식) 테스트만 필드를 되돌린다. */
    private void lastAccessedMinutesAgo(PreviewSessionEntity session, int minutes) {
        ReflectionTestUtils.setField(session, "lastAccessedAt", LocalDateTime.now().minusMinutes(minutes));
    }

    private PreviewSessionEntity activeSessionExpiringIn(Duration remaining) {
        return new PreviewSessionEntity(
                "session-1", "token-1", 1L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/api/v1/previews/session-1/token-1/",
                LocalDateTime.now().plus(remaining),
                PreviewSessionStatus.ACTIVE
        );
    }

    private PreviewProperties properties() {
        PreviewProperties properties = new PreviewProperties();
        properties.setGatewayBaseUrl("https://preview.qeploy.test");
        properties.setTtl(Duration.ofMinutes(30));
        return properties;
    }

    private AgentTask task() {
        return new AgentTask(
                "task-1",
                1L,
                11L,
                21L,
                TaskStatus.RUNNING,
                null,
                null,
                null,
                null,
                Instant.now()
        );
    }

    /**
     * Issue #77 G4: 유출된 주소가 세션 수명 내내 유효하던 문제. 소유자가 프리뷰를 다시 열면
     * (= 접근을 발급받으면) 그 시점에 예전 주소가 죽어야 한다.
     */
    @Test
    void grantingAccessRotatesTheTokenSoThePreviousUrlStopsWorking() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity session = new PreviewSessionEntity(
                "session-1", "old-token", 7L, 11L, null, null, "container-1", "172.18.0.2",
                "https://preview.qeploy.test/api/v1/previews/session-1/old-token/",
                LocalDateTime.now().plusMinutes(30));
        when(repository.findByIdAndOwnerUserId("session-1", 7L)).thenReturn(Optional.of(session));
        when(repository.save(session)).thenReturn(session);

        var grant = service.grantAccess("session-1", 7L, Duration.ofMinutes(30));

        assertThat(session.getAccessToken()).isNotEqualTo("old-token");
        assertThat(grant.previewUrl()).doesNotContain("old-token").contains(session.getAccessToken());
        assertThat(grant.cookiePath()).isEqualTo("/api/v1/previews/session-1/");
        assertThat(grant.cookieMaxAge()).isLessThanOrEqualTo(Duration.ofMinutes(30));
    }

    /** 남의 세션은 존재 자체를 알려주지 않는다 — 기존 close/status API 와 같은 계약. */
    @Test
    void refusesToGrantAccessToAForeignSession() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        when(repository.findByIdAndOwnerUserId("session-1", 8L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.grantAccess("session-1", 8L, Duration.ofMinutes(30)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void reopeningAPreviewThatIsNotServingSaysWhichSituationInPlainWords() {
        // FE 가 409 문장을 화면 문구로 쓴다. 준비 중이면 기다리라고, 끝났으면 다시 띄우라고 말한다.
        // 상태 꼬리는 로그용이라 응답에서는 UserFacingMessage 가 뗀다.
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                mock(DockerContainerService.class),
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity provisioning = new PreviewSessionEntity(
                "session-1", "token", 7L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/session-1/", LocalDateTime.now().plusMinutes(30),
                PreviewSessionStatus.PROVISIONING);
        PreviewSessionEntity expired = new PreviewSessionEntity(
                "session-2", "token", 7L, 11L, 21L, "task-2", "container-2", "172.18.0.3",
                "https://preview.qeploy.test/session-2/", LocalDateTime.now().plusMinutes(30),
                PreviewSessionStatus.EXPIRED);
        when(repository.findByIdAndOwnerUserId("session-1", 7L)).thenReturn(Optional.of(provisioning));
        when(repository.findByIdAndOwnerUserId("session-2", 7L)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.grantAccess("session-1", 7L, Duration.ofMinutes(30)))
                .isInstanceOfSatisfying(IllegalStateException.class, e -> assertThat(
                        com.example.dvely.common.exception.UserFacingMessage.of(e.getMessage()))
                        .isEqualTo("아직 준비 중인 프리뷰입니다. 준비가 끝나면 다시 열어 주세요."));
        assertThatThrownBy(() -> service.grantAccess("session-2", 7L, Duration.ofMinutes(30)))
                .isInstanceOfSatisfying(IllegalStateException.class, e -> {
                    assertThat(e.getMessage()).endsWith("status=EXPIRED");
                    assertThat(com.example.dvely.common.exception.UserFacingMessage.of(e.getMessage()))
                            .isEqualTo("종료된 프리뷰입니다. 프리뷰를 다시 띄워 주세요.");
                });
    }

    // ── #337: 트랜잭션을 걷어낸 뒤에도 실패 시 동작이 같다 ──────────────────────────

    /**
     * 예전에는 컨테이너 제거가 실패하면 트랜잭션 롤백이 상태 변경을 되돌려 세션이 ACTIVE 로
     * 남았다. 이제 제거를 저장보다 먼저 해서 같은 결과를 만든다 — 이 테스트가 그 순서를 고정한다.
     */
    @Test
    void containerRemovalFailing_leavesTheSessionActiveAndSavesNothing() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                dockerService,
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity session = new PreviewSessionEntity(
                "session-1", "token", 7L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/session-1/", LocalDateTime.now().plusMinutes(30));
        when(repository.findByIdAndOwnerUserId("session-1", 7L)).thenReturn(Optional.of(session));
        org.mockito.Mockito.doThrow(new IllegalStateException("docker daemon 무응답"))
                .when(dockerService).removeContainer("container-1");

        assertThatThrownBy(() -> service.closeOwned("session-1", 7L))
                .isInstanceOf(IllegalStateException.class);

        assertThat(session.getStatus()).isEqualTo(PreviewSessionStatus.ACTIVE.name());
        verify(repository, never()).save(any(PreviewSessionEntity.class));
    }

    /**
     * 예전에는 배치 전체가 트랜잭션 하나라 한 건의 Docker 실패가 나머지 정리까지 통째로
     * 되돌렸다 — 컨테이너 하나가 고장나면 만료 정리가 영영 진행되지 않았다.
     */
    @Test
    void oneBrokenContainerDoesNotStopTheRestOfTheCleanup() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                dockerService,
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity broken = new PreviewSessionEntity(
                "session-broken", "token", 1L, 11L, 21L, "task-1", "container-broken", "172.18.0.2",
                "https://preview.qeploy.test/session-broken/", LocalDateTime.now().minusMinutes(1));
        PreviewSessionEntity healthy = new PreviewSessionEntity(
                "session-healthy", "token", 1L, 12L, 22L, "task-2", "container-healthy", "172.18.0.3",
                "https://preview.qeploy.test/session-healthy/", LocalDateTime.now().minusMinutes(1));
        when(repository.findByStatusInAndExpiresAtBefore(any(), any(LocalDateTime.class)))
                .thenReturn(List.of(broken, healthy));
        when(repository.save(healthy)).thenReturn(healthy);
        org.mockito.Mockito.doThrow(new IllegalStateException("docker daemon 무응답"))
                .when(dockerService).removeContainer("container-broken");

        service.cleanupExpired();

        // 고장난 쪽은 그대로 남아 다음 주기에 다시 걸린다.
        assertThat(broken.getStatus()).isEqualTo(PreviewSessionStatus.ACTIVE.name());
        // 뒤에 있던 정상 세션은 영향을 받지 않는다.
        assertThat(healthy.getStatus()).isEqualTo(PreviewSessionStatus.EXPIRED.name());
        verify(dockerService).removeContainer("container-healthy");
    }

    /** 포트 조회·도달 확인이 실패하면 ACTIVE 로 올리지 않는다(예전 롤백과 같은 결과). */
    @Test
    void mappedPortLookupFailing_leavesTheSessionProvisioning() {
        SpringDataPreviewSessionRepository repository = mock(SpringDataPreviewSessionRepository.class);
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService service = new PreviewSessionService(
                repository,
                dockerService,
                mock(TaskStore.class),
                properties(),
                gatewayUrlResolver(),
                accessCookies(), mock(PreviewRuntimeConfigService.class), mock(PreviewCapacity.class)
        );
        PreviewSessionEntity provisioning = new PreviewSessionEntity(
                "session-1", "token", 1L, 11L, 21L, "task-1", "container-1", "172.18.0.2",
                "https://preview.qeploy.test/session-1/", LocalDateTime.now().plusMinutes(30),
                PreviewSessionStatus.PROVISIONING);
        when(repository.findByTaskIdAndStatus("task-1", PreviewSessionStatus.PROVISIONING.name()))
                .thenReturn(Optional.of(provisioning));
        when(dockerService.getContainerIp("container-1"))
                .thenThrow(new IllegalStateException("포트 조회 실패"));

        assertThatThrownBy(() -> service.markServing("task-1"))
                .isInstanceOf(IllegalStateException.class);

        assertThat(provisioning.getStatus()).isEqualTo(PreviewSessionStatus.PROVISIONING.name());
        verify(repository, never()).save(any(PreviewSessionEntity.class));
    }
}
