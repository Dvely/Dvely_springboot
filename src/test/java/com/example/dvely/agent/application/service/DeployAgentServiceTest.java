package com.example.dvely.agent.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.domain.value.AgentType;
import com.example.dvely.agent.infrastructure.docker.ContainerGitCredentials;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.agent.infrastructure.store.InputWaitStore;
import com.example.dvely.audit.application.AuditEvent;
import com.example.dvely.audit.application.AuditRecorder;
import com.example.dvely.audit.domain.value.AuditAction;
import com.example.dvely.auth.application.command.AuthCommandService;
import com.example.dvely.auth.domain.model.User;
import com.example.dvely.auth.domain.repository.UserRepository;
import com.example.dvely.auth.domain.value.GithubId;
import com.example.dvely.deployment.application.command.dto.DeployCommand;
import com.example.dvely.deployment.application.facade.DeploymentFacade;
import com.example.dvely.deployment.application.result.DeployResult;
import com.example.dvely.deployment.domain.value.DeployTargetType;
import com.example.dvely.project.application.port.out.GithubRepositoryPort;
import com.example.dvely.project.domain.model.Project;
import com.example.dvely.project.domain.repository.ProjectRepository;
import com.example.dvely.project.domain.value.DeployStatus;
import com.example.dvely.project.domain.value.FrontendHostingType;
import com.example.dvely.project.domain.value.ProjectStatus;
import com.example.dvely.project.domain.value.RepositoryBindingStatus;
import com.example.dvely.project.domain.value.RepositoryHealthStatus;
import com.example.dvely.project.domain.value.RepositoryVisibility;
import com.example.dvely.preview.application.result.PreviewSessionInfo;
import com.example.dvely.preview.application.service.PreviewSessionService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class DeployAgentServiceTest {

    @Test
    void deploysApprovedRequestAfterPushingRequestCommitToPreview() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        AuditRecorder auditRecorder = mock(AuditRecorder.class);
        DeployAgentService service = new DeployAgentService(
                dockerService,
                previewSessionService,
                githubRepositoryPort,
                userRepository,
                authCommandService,
                projectRepository,
                deploymentFacade,
                mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                auditRecorder
        );
        Project project = boundProject();
        when(previewSessionService.findByTaskId("task123"))
                .thenReturn(Optional.of(new PreviewSessionInfo(
                        "session-1",
                        1L,
                        11L,
                        21L,
                        "task123",
                        "container-1",
                        "172.18.0.2",
                        "https://preview.qeploy.com/session-1/",
                        LocalDateTime.now().plusMinutes(30)
                )));
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(project));
        when(dockerService.exec("container-1", "[ -d /workspace/app/.git ] && echo yes || echo no"))
                .thenReturn("yes");
        when(deploymentFacade.deploy(
                eq(1L),
                eq(11L),
                eq(new DeployCommand(DeployTargetType.LATEST, null, "task123"))
        )).thenReturn(new DeployResult(
                51L,
                11L,
                "LATEST",
                null,
                "PENDING",
                null,
                LocalDateTime.now(),
                java.util.List.of()
        ));

        CodeAgentService.CodeResult result = service.execute(
                new AgentStep(AgentType.DEPLOY, Map.of()),
                1L,
                "task123",
                11L
        );

        assertThat(result.summary()).contains("승인된 변경 사항의 GitHub Pages 배포 요청", "배포 ID: 51");
        verify(dockerService).execWithExitCode("container-1", "cd /workspace/app && git checkout -B preview");
        // 계획이 없으면(이 테스트는 TaskStore 가 비어 있다) 예전 제목에 태스크 트레일러가 붙는다(#599)
        String message = "feat: apply Qeploy Agent task task123\n\nQeploy-Task: task123\n";
        verify(dockerService).execWithExitCode(
                "container-1",
                "cd /workspace/app && git diff --cached --quiet || (printf %s '"
                        + java.util.Base64.getEncoder().encodeToString(message.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        + "' | base64 -d | git commit -F -)"
        );
        // push 는 자격이 필요해 env 를 함께 넘기는 3-인자 exec 로 가고, authed() 가 설정 검사를 앞에 두고
        // `git -c ... -c credential.helper=... push` 로 쪼갠다 (#413). 명령 전문 대신 서브커맨드로 맞춘다.
        verify(dockerService).execWithExitCode(eq("container-1"),
                contains("git -c core.hooksPath=/dev/null -c credential.helper= -c credential.helper="),
                org.mockito.ArgumentMatchers.any());
        verify(dockerService).execWithExitCode(eq("container-1"),
                contains(" HEAD:refs/heads/preview"), org.mockito.ArgumentMatchers.any());
        verify(dockerService, never()).execWithExitCode(anyString(), contains("--force"));
        verify(dockerService, never()).execWithExitCode(anyString(), contains("origin main"));
        verify(deploymentFacade).deploy(
                1L,
                11L,
                new DeployCommand(DeployTargetType.LATEST, null, "task123")
        );
        // H4 (design §4): this branch pushes to an *already-BOUND* project — no repository was
        // created, so only PREVIEW_BRANCH_PUSHED is recorded, never REPOSITORY_CREATED.
        org.mockito.ArgumentCaptor<AuditEvent> auditCaptor = org.mockito.ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditRecorder).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().action()).isEqualTo(AuditAction.PREVIEW_BRANCH_PUSHED);
        assertThat(auditCaptor.getValue().resourceId()).isEqualTo("octo/repo");
        assertThat(auditCaptor.getValue().taskId()).isEqualTo("task123");
    }

    // ── H4 (design ad-audit-log-design.md §4): repository-creation branch also records REPOSITORY_CREATED ──

    @Test
    void recordsRepositoryCreatedAndPreviewBranchPushedWhenANewRepositoryIsCreated() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        AuditRecorder auditRecorder = mock(AuditRecorder.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))), auditRecorder
        );
        when(previewSessionService.findByTaskId("task123"))
                .thenReturn(Optional.of(new PreviewSessionInfo(
                        "session-1", 1L, null, 21L, "task123", "container-1", "172.18.0.2",
                        "https://preview.qeploy.com/session-1/", LocalDateTime.now().plusMinutes(30)
                )));
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(dockerService.exec("container-1", "[ -d /workspace/app/.git ] && echo yes || echo no"))
                .thenReturn("no");
        when(githubRepositoryPort.repositoryExists(1L, "octo/new-repo")).thenReturn(false);
        when(githubRepositoryPort.createRepository(1L, "new-repo", RepositoryVisibility.PUBLIC))
                .thenReturn("octo/new-repo");
        when(projectRepository.findFirstByOwnerUserIdAndSourceRepositoryIgnoreCaseAndDeletedFalseOrderByUpdatedAtDesc(1L, "octo/new-repo"))
                .thenReturn(Optional.empty());
        when(projectRepository.save(any(Project.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(deploymentFacade.deploy(eq(1L), isNull(), any(DeployCommand.class))).thenReturn(
                new DeployResult(51L, null, "LATEST", null, "PENDING", null, LocalDateTime.now(), java.util.List.of())
        );

        service.execute(
                new AgentStep(AgentType.DEPLOY, Map.of("repoName", "new-repo")),
                1L,
                "task123",
                null
        );

        org.mockito.ArgumentCaptor<AuditEvent> auditCaptor = org.mockito.ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditRecorder, times(2)).record(auditCaptor.capture());
        assertThat(auditCaptor.getAllValues())
                .extracting(AuditEvent::action)
                .containsExactly(AuditAction.REPOSITORY_CREATED, AuditAction.PREVIEW_BRANCH_PUSHED);
        assertThat(auditCaptor.getAllValues())
                .allSatisfy(event -> assertThat(event.resourceId()).isEqualTo("octo/new-repo"));
    }

    // ── I45 (#45): autoBindRepository's single inline retry on ObjectOptimisticLockingFailureException ──

    @Test
    void autoBindRepositoryRetriesOnceAfterOptimisticLockingFailureAndSucceeds() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        Project notBound = notBoundProject();
        Project reloaded = notBoundProject();
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(notBound), Optional.of(reloaded));
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(githubRepositoryPort.repositoryExists(1L, "octo/my-project")).thenReturn(true);
        when(githubRepositoryPort.getRepository(1L, "octo/my-project")).thenReturn(Optional.of(
                new GithubRepositoryPort.GithubRepository(
                        "octo/my-project", "my-project", "octo", null, false, "main", null)
        ));
        // First save attempt loses the race; reload still shows NOT_BOUND, so the retry reapplies
        // the binding and saves again.
        when(projectRepository.save(notBound)).thenThrow(
                new ObjectOptimisticLockingFailureException(Project.class, 11L));
        when(projectRepository.save(reloaded)).thenAnswer(invocation -> invocation.getArgument(0));
        when(deploymentFacade.deploy(eq(1L), eq(11L), any(DeployCommand.class))).thenReturn(
                new DeployResult(51L, 11L, "LATEST", null, "PENDING", null, LocalDateTime.now(), java.util.List.of())
        );

        service.execute(new AgentStep(AgentType.DEPLOY, Map.of()), 1L, "task123", 11L);

        verify(projectRepository, times(1)).save(notBound);
        verify(projectRepository, times(1)).save(reloaded);
        assertThat(reloaded.getRepositoryBindingStatus()).isEqualTo(RepositoryBindingStatus.BOUND);
    }

    @Test
    void autoBindRepositoryReturnsReloadedProjectWithoutResavingWhenAlreadyBoundAfterRace() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        Project notBound = notBoundProject();
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(githubRepositoryPort.repositoryExists(1L, "octo/my-project")).thenReturn(true);
        when(githubRepositoryPort.getRepository(1L, "octo/my-project")).thenReturn(Optional.of(
                new GithubRepositoryPort.GithubRepository(
                        "octo/my-project", "my-project", "octo", null, false, "main", null)
        ));
        when(projectRepository.save(notBound)).thenThrow(
                new ObjectOptimisticLockingFailureException(Project.class, 11L));
        // Someone else already bound a repository (any repository) to this project while we
        // were retrying — the precondition autoBindRepository exists to satisfy is already met.
        Project alreadyBound = boundProject();
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(notBound), Optional.of(alreadyBound));
        when(deploymentFacade.deploy(eq(1L), eq(11L), any(DeployCommand.class))).thenReturn(
                new DeployResult(51L, 11L, "LATEST", null, "PENDING", null, LocalDateTime.now(), java.util.List.of())
        );

        service.execute(new AgentStep(AgentType.DEPLOY, Map.of()), 1L, "task123", 11L);

        verify(projectRepository, times(1)).save(notBound);
        // No second save — the reloaded project was already BOUND, so re-applying the binding
        // would be pointless (and could itself race again for no reason).
        verify(projectRepository, never()).save(alreadyBound);
    }

    @Test
    void autoBindRepositoryPropagatesWhenTheRetryAlsoHitsAnOptimisticLockingFailure() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        Project notBound = notBoundProject();
        Project reloaded = notBoundProject();
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(githubRepositoryPort.repositoryExists(1L, "octo/my-project")).thenReturn(true);
        when(githubRepositoryPort.getRepository(1L, "octo/my-project")).thenReturn(Optional.of(
                new GithubRepositoryPort.GithubRepository(
                        "octo/my-project", "my-project", "octo", null, false, "main", null)
        ));
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(notBound), Optional.of(reloaded));
        when(projectRepository.save(notBound)).thenThrow(
                new ObjectOptimisticLockingFailureException(Project.class, 11L));
        when(projectRepository.save(reloaded)).thenThrow(
                new ObjectOptimisticLockingFailureException(Project.class, 11L));

        assertThatThrownBy(() -> service.execute(new AgentStep(AgentType.DEPLOY, Map.of()), 1L, "task123", 11L))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        verify(projectRepository, times(1)).save(notBound);
        verify(projectRepository, times(1)).save(reloaded);
        verify(deploymentFacade, never()).deploy(any(), any(), any());
    }

    @Test
    void autoBindRepositoryFailsFastWhenReloadAfterTheRaceFindsTheProjectGone() {
        // I45 (#45) review follow-up F7: the reload branch inside bindAndSaveWithSingleRetry has
        // its own failure mode distinct from "still NOT_BOUND" (F1 test) and "already BOUND"
        // (F2 test above) — the project was deleted entirely between the failed first save and
        // the retry's reload. That must fail fast with a clear message, not NPE or loop.
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        Project notBound = notBoundProject();
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(userRepository.findById(1L)).thenReturn(Optional.of(activeUser()));
        when(githubRepositoryPort.repositoryExists(1L, "octo/my-project")).thenReturn(true);
        when(githubRepositoryPort.getRepository(1L, "octo/my-project")).thenReturn(Optional.of(
                new GithubRepositoryPort.GithubRepository(
                        "octo/my-project", "my-project", "octo", null, false, "main", null)
        ));
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(notBound), Optional.empty());
        when(projectRepository.save(notBound)).thenThrow(
                new ObjectOptimisticLockingFailureException(Project.class, 11L));

        assertThatThrownBy(() -> service.execute(new AgentStep(AgentType.DEPLOY, Map.of()), 1L, "task123", 11L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("재조회");

        verify(projectRepository, times(1)).save(notBound);
        verify(deploymentFacade, never()).deploy(any(), any(), any());
    }

    // ── I45 (#45): deployWithSingleRetry's single inline retry on ObjectOptimisticLockingFailureException ──

    @Test
    void deployRetriesOnceAfterOptimisticLockingFailureAndSucceeds() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        Project project = boundProject();
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(project));
        DeployCommand command = new DeployCommand(DeployTargetType.LATEST, null, "task123");
        DeployResult success = new DeployResult(51L, 11L, "LATEST", null, "PENDING", null, LocalDateTime.now(), java.util.List.of());
        when(deploymentFacade.deploy(1L, 11L, command))
                .thenThrow(new ObjectOptimisticLockingFailureException(Project.class, 11L))
                .thenReturn(success);

        CodeAgentService.CodeResult result = service.execute(
                new AgentStep(AgentType.DEPLOY, Map.of()), 1L, "task123", 11L);

        assertThat(result.summary()).contains("배포 ID: 51");
        verify(deploymentFacade, times(2)).deploy(1L, 11L, command);
    }

    @Test
    void deployPropagatesWhenTheRetryAlsoHitsAnOptimisticLockingFailure() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        // push 의 각 단계는 이제 종료 코드를 본다(PreviewBranchPushService#execOrThrow).
        // 기본값을 주지 않으면 null 이 돌아와 NPE 가 난다.
        lenient().when(dockerService.execWithExitCode(anyString(), anyString()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
            lenient().when(dockerService.execWithExitCode(anyString(), anyString(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DockerContainerService.ExecResult(0, ""));
        // PreviewBranchPushService 는 작업물이 /workspace/app 에 있는지 먼저 확인한다.
        lenient().when(dockerService.exec(anyString(), contains("[ -d /workspace/app ]"))).thenReturn("yes");
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        GithubRepositoryPort githubRepositoryPort = mock(GithubRepositoryPort.class);
        UserRepository userRepository = mock(UserRepository.class);
        AuthCommandService authCommandService = mock(AuthCommandService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService, previewSessionService, githubRepositoryPort, userRepository,
                authCommandService, projectRepository, deploymentFacade, mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        Project project = boundProject();
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(project));
        DeployCommand command = new DeployCommand(DeployTargetType.LATEST, null, "task123");
        when(deploymentFacade.deploy(1L, 11L, command))
                .thenThrow(new ObjectOptimisticLockingFailureException(Project.class, 11L));

        assertThatThrownBy(() -> service.execute(new AgentStep(AgentType.DEPLOY, Map.of()), 1L, "task123", 11L))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        verify(deploymentFacade, times(2)).deploy(1L, 11L, command);
    }

    /**
     * 결정 에이전트가 고른 배포 위치가 실제 배포 명령까지 가야 한다. 이 연결이 없어서 채팅으로는
     * S3·EC2 프론트 호스팅에 도달할 수 없었다 — DEPLOY 는 언제나 프로젝트 기본값(GitHub Pages)으로
     * 나갔고, 사용자가 "S3 에 올려줘" 라고 해도 아무 데도 반영되지 않았다.
     */
    @Test
    void carriesTheChosenHostingTargetIntoTheDeployCommand() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService,
                previewSessionService,
                mock(GithubRepositoryPort.class),
                mock(UserRepository.class),
                mock(AuthCommandService.class),
                projectRepository,
                deploymentFacade,
                mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(boundProject()));
        DeployCommand expected =
                new DeployCommand(DeployTargetType.LATEST, null, "task123", FrontendHostingType.S3);
        when(deploymentFacade.deploy(eq(1L), eq(11L), eq(expected))).thenReturn(new DeployResult(
                51L, 11L, "LATEST", null, "PENDING", null, LocalDateTime.now(), java.util.List.of()));

        CodeAgentService.CodeResult result = service.execute(
                new AgentStep(AgentType.DEPLOY, Map.of("hostingType", "S3")),
                1L,
                "task123",
                11L
        );

        verify(deploymentFacade).deploy(1L, 11L, expected);
        assertThat(result.summary()).contains("S3(CloudFront) 배포 요청");
    }

    /**
     * 사용자가 지목한 배포 위치를 못 읽었을 때 조용히 기본값으로 떨어뜨리면, 배포는 성공했다고
     * 나오는데 사용자가 기대한 곳에는 아무것도 없다. 그 어긋남은 잘못된 배포보다 찾기 어렵다.
     */
    @Test
    void failsRatherThanSilentlyFallingBackWhenTheHostingTargetIsUnreadable() {
        DockerContainerService dockerService = mock(DockerContainerService.class);
        PreviewSessionService previewSessionService = mock(PreviewSessionService.class);
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        DeploymentFacade deploymentFacade = mock(DeploymentFacade.class);
        DeployAgentService service = new DeployAgentService(
                dockerService,
                previewSessionService,
                mock(GithubRepositoryPort.class),
                mock(UserRepository.class),
                mock(AuthCommandService.class),
                projectRepository,
                deploymentFacade,
                mock(InputWaitStore.class),
                new PreviewBranchPushService(dockerService, new ContainerGitCredentials(dockerService), mock(ServerPreviewBranch.class),
                        new AgentCommitMessage(mock(TaskStore.class))),
                mock(AuditRecorder.class)
        );
        when(previewSessionService.findByTaskId("task123")).thenReturn(Optional.empty());
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(11L, 1L))
                .thenReturn(Optional.of(boundProject()));

        assertThatThrownBy(() -> service.execute(
                new AgentStep(AgentType.DEPLOY, Map.of("hostingType", "S3_BUCKET")),
                1L,
                "task123",
                11L
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("알 수 없는 배포 위치입니다: S3_BUCKET");

        verify(deploymentFacade, never()).deploy(any(), any(), any());
    }

    private Project notBoundProject() {
        LocalDateTime now = LocalDateTime.now();
        return new Project(
                11L,
                1L,
                "my-project",
                ProjectStatus.ACTIVE,
                "vue",
                null,
                "fast",
                DeployStatus.DRAFT,
                null,
                null,
                null,
                null,
                RepositoryVisibility.PRIVATE,
                RepositoryBindingStatus.NOT_BOUND,
                RepositoryHealthStatus.UNKNOWN_ERROR,
                false,
                now,
                now
        );
    }

    private Project boundProject() {
        LocalDateTime now = LocalDateTime.now();
        return new Project(
                11L,
                1L,
                "my-project",
                ProjectStatus.ACTIVE,
                "vue",
                null,
                "fast",
                DeployStatus.PREVIEW_READY,
                null,
                null,
                "octo/repo",
                "octo/repo",
                RepositoryVisibility.PUBLIC,
                RepositoryBindingStatus.BOUND,
                RepositoryHealthStatus.HEALTHY,
                false,
                now,
                now
        );
    }

    private User activeUser() {
        return new User(
                1L,
                new GithubId("123"),
                "octo",
                null,
                100L,
                "user-token",
                "refresh-token",
                LocalDateTime.now().plusHours(1)
        );
    }
}
