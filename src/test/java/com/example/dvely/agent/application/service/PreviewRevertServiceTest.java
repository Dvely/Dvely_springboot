package com.example.dvely.agent.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.TaskStatus;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.common.exception.NotFoundException;
import com.example.dvely.preview.application.result.PreviewSessionInfo;
import com.example.dvely.preview.application.service.PreviewRuntimeLauncher;
import com.example.dvely.preview.application.service.PreviewSessionService;
import com.example.dvely.project.domain.model.Project;
import com.example.dvely.project.domain.repository.ProjectRepository;
import com.example.dvely.project.domain.value.RepositoryBindingStatus;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class PreviewRevertServiceTest {

    private static final String TASK = "task-1";
    private static final Long USER = 7L;
    private static final Long PROJECT = 11L;
    private static final Long CONVERSATION = 21L;
    private static final String CONTAINER = "container-1";

    private TaskStore taskStore;
    private ProjectRepository projectRepository;
    private PreviewSessionService previewSessionService;
    private PreviewSnapshotService snapshots;
    private PreviewRuntimeLauncher launcher;
    private DockerContainerService docker;
    private AgentMessageService messages;
    private PreviewRevertService service;
    private Project project;

    @BeforeEach
    void setUp() {
        taskStore = mock(TaskStore.class);
        projectRepository = mock(ProjectRepository.class);
        previewSessionService = mock(PreviewSessionService.class);
        snapshots = mock(PreviewSnapshotService.class);
        launcher = mock(PreviewRuntimeLauncher.class);
        docker = mock(DockerContainerService.class);
        messages = mock(AgentMessageService.class);
        service = new PreviewRevertService(taskStore, projectRepository, previewSessionService, snapshots, launcher,
                docker, messages);
        project = mock(Project.class);
        when(project.getRepositoryBindingStatus()).thenReturn(RepositoryBindingStatus.NOT_BOUND);
        when(projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(PROJECT, USER)).thenReturn(Optional.of(project));
        when(previewSessionService.findActiveByProject(PROJECT, USER)).thenReturn(Optional.of(new PreviewSessionInfo(
                "s-1", USER, PROJECT, CONVERSATION, TASK, CONTAINER, "172.18.0.2:3000", "/p", LocalDateTime.now())));
        when(docker.exec(eq(CONTAINER), contains("package.json"))).thenReturn("yes\n");
    }

    private void taskIs(TaskStatus status) {
        when(taskStore.getOwned(TASK, USER)).thenReturn(new AgentTask(
                TASK, USER, PROJECT, CONVERSATION, status, null, null, null, null, Instant.now()));
    }

    @Test
    void 떠_둔_파일로_되돌리고_의존성을_맞춘_뒤_프리뷰를_다시_띄운다() {
        taskIs(TaskStatus.WAITING_RESULT_APPROVAL);

        service.revert(TASK, USER);

        InOrder order = inOrder(snapshots, docker, launcher, messages);
        order.verify(snapshots).restore(TASK, CONTAINER);
        order.verify(docker).exec(CONTAINER, "cd /workspace/app && npm install");
        order.verify(launcher).launch(PROJECT, CONTAINER);
        order.verify(messages).appendAssistant(eq(CONVERSATION), contains("되돌렸습니다"));
    }

    @Test
    void 돌고_있는_작업은_되돌리지_않는다() {
        taskIs(TaskStatus.RUNNING);

        assertThatThrownBy(() -> service.revert(TASK, USER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("끝난 뒤");
        verify(snapshots, never()).restore(anyString(), anyString());
    }

    @Test
    void 저장소가_연결된_프로젝트는_결과_승인으로_안내한다() {
        taskIs(TaskStatus.DONE);
        when(project.getRepositoryBindingStatus()).thenReturn(RepositoryBindingStatus.BOUND);

        assertThatThrownBy(() -> service.revert(TASK, USER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("결과 승인");
        verify(snapshots, never()).restore(anyString(), anyString());
    }

    @Test
    void 남의_작업은_없는_것과_같다() {
        when(taskStore.getOwned(TASK, USER)).thenReturn(null);

        assertThatThrownBy(() -> service.revert(TASK, USER)).isInstanceOf(NotFoundException.class);
        verify(launcher, never()).launch(any(), any());
    }

    @Test
    void 떠_둔_것이_없으면_그_이유를_그대로_올린다() {
        taskIs(TaskStatus.DONE);
        org.mockito.Mockito.doThrow(new IllegalStateException("되돌릴 수 있는 변경 전 파일이 없습니다"))
                .when(snapshots).restore(TASK, CONTAINER);

        assertThatThrownBy(() -> service.revert(TASK, USER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("변경 전 파일이 없습니다");
        verify(launcher, never()).launch(any(), any());
    }
}
