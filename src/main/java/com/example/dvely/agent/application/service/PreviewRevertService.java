package com.example.dvely.agent.application.service;

import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.TaskStatus;
import com.example.dvely.agent.infrastructure.docker.ContainerPaths;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.common.exception.NotFoundException;
import com.example.dvely.preview.application.result.PreviewSessionInfo;
import com.example.dvely.preview.application.service.PreviewRuntimeLauncher;
import com.example.dvely.preview.application.service.PreviewSessionService;
import com.example.dvely.project.domain.model.Project;
import com.example.dvely.project.domain.repository.ProjectRepository;
import com.example.dvely.project.domain.value.RepositoryBindingStatus;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 프리뷰를 이 작업이 고치기 전으로 되돌린다 — 변경 전후를 비교한 사람이 "되돌리기" 를 골랐을 때.
 *
 * <p>저장소가 없는 프로젝트만이다. 저장소가 있으면 결과 승인의 거절이 프리뷰 브랜치를 되돌리고, 여기서 컨테이너만
 * 되돌리면 브랜치와 어긋난다. 끝났거나 사람의 결정을 기다리는 작업만이다 — 돌고 있는 작업의 컨테이너를 건드리면
 * 에이전트가 고치던 파일이 사라진다.</p>
 *
 * <p>되돌린 뒤 의존성을 다시 맞추고(에이전트가 package.json 을 바꿨을 수 있다) 프리뷰 서버를 다시 띄운다. 오래
 * 걸릴 수 있어 트랜잭션을 걸지 않는다({@code CodingAgentExecutionService} 와 같은 이유).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PreviewRevertService {

    /** 이 상태에서만 되돌린다. 돌고 있거나 아직 시작하지 않은 작업은 아니다 */
    private static final Set<TaskStatus> SETTLED = Set.of(
            TaskStatus.DONE, TaskStatus.WAITING_RESULT_APPROVAL, TaskStatus.CANCELLED);

    private final TaskStore taskStore;
    private final ProjectRepository projectRepository;
    private final PreviewSessionService previewSessionService;
    private final PreviewSnapshotService previewSnapshotService;
    private final PreviewRuntimeLauncher previewRuntimeLauncher;
    private final DockerContainerService dockerService;
    private final AgentMessageService agentMessageService;

    /**
     * @throws NotFoundException     남의 작업이거나 없는 작업
     * @throws IllegalStateException 되돌릴 수 없는 상태(돌고 있음·저장소 연결됨·떠 둔 것 없음·프리뷰가 바뀜)
     */
    public void revert(String taskId, Long userId) {
        AgentTask task = taskStore.getOwned(taskId, userId);
        if (task == null) {
            throw new NotFoundException("Agent task를 찾을 수 없습니다. taskId=" + taskId);
        }
        if (!SETTLED.contains(task.status())) {
            throw new IllegalStateException("작업이 끝난 뒤에 되돌릴 수 있습니다.");
        }
        if (task.projectId() == null) {
            throw new IllegalStateException("프로젝트가 없는 작업은 되돌릴 프리뷰가 없습니다.");
        }
        Project project = projectRepository.findByIdAndOwnerUserIdAndDeletedFalse(task.projectId(), userId)
                .orElseThrow(() -> new NotFoundException("프로젝트를 찾을 수 없습니다."));
        if (project.getRepositoryBindingStatus() == RepositoryBindingStatus.BOUND) {
            throw new IllegalStateException("저장소가 연결된 프로젝트는 결과 승인에서 거절하면 되돌아갑니다.");
        }
        PreviewSessionInfo session = previewSessionService.findActiveByProject(task.projectId(), userId)
                .orElseThrow(() -> new IllegalStateException("열린 프리뷰가 없어 되돌릴 수 없습니다."));

        previewSnapshotService.restore(taskId, session.containerId());
        reinstallDependencies(session.containerId());
        previewRuntimeLauncher.launch(task.projectId(), session.containerId());

        if (task.conversationId() != null) {
            try {
                agentMessageService.appendAssistant(task.conversationId(),
                        "변경 전으로 되돌렸습니다. 프리뷰가 고치기 전 화면으로 다시 떴습니다.");
            } catch (RuntimeException e) {
                log.debug("[PreviewRevert] 대화에 남기지 못했다(되돌리기는 끝남) taskId={} {}", taskId, e.toString());
            }
        }
        log.info("[PreviewRevert] 되돌림 | taskId={} projectId={}", taskId, task.projectId());
    }

    /** 에이전트가 의존성을 바꿨다면 되돌린 package.json 에 맞춰 다시 깐다(코딩 에이전트 브리지와 같다) */
    private void reinstallDependencies(String containerId) {
        String hasPackageJson = dockerService.exec(containerId,
                "[ -f " + ContainerPaths.APP_DIR + "/package.json ] && echo yes || echo no").trim();
        if ("yes".equals(hasPackageJson)) {
            dockerService.exec(containerId, "cd " + ContainerPaths.APP_DIR + " && npm install");
        }
    }
}
