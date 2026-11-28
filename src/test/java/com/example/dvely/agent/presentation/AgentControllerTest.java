package com.example.dvely.agent.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.application.dto.AgentPlan;
import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.application.dto.AgentSubmission;
import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.AgentTaskFailure;
import com.example.dvely.agent.application.dto.TaskStatus;
import com.example.dvely.agent.application.facade.AgentFacade;
import com.example.dvely.agent.application.orchestrator.AgentOrchestrator;
import com.example.dvely.agent.application.result.AgentSubmitResult;
import com.example.dvely.agent.application.service.AgentEventStreamService;
import com.example.dvely.agent.application.service.AiProviderQueryService;
import com.example.dvely.agent.application.service.TaskStatusQueryService;
import com.example.dvely.agent.domain.value.AgentType;
import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agent.infrastructure.store.InputWaitStore;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.agent.presentation.dto.DecisionRequest;
import com.example.dvely.agent.presentation.dto.TaskInputRequest;
import com.example.dvely.agent.presentation.dto.TaskStatusResponse;
import com.example.dvely.common.exception.NotFoundException;
import com.example.dvely.preview.application.service.PreviewSessionService;
import com.example.dvely.preview.application.result.BulkPreviewCloseResult;
import com.example.dvely.preview.application.result.InUsePreview;
import com.example.dvely.preview.presentation.dto.response.PreviewCloseAllResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class AgentControllerTest {

    private TaskStore taskStore;
    private InputWaitStore inputWaitStore;
    private AgentFacade agentFacade;
    private AgentOrchestrator agentOrchestrator;
    private AgentController controller;
    private AgentTask task;
    private PreviewSessionService previewSessionService;

    @BeforeEach
    void setUp() {
        taskStore = mock(TaskStore.class);
        inputWaitStore = mock(InputWaitStore.class);
        agentFacade = mock(AgentFacade.class);
        agentOrchestrator = mock(AgentOrchestrator.class);
        previewSessionService = mock(PreviewSessionService.class);
        controller = new AgentController(
                agentFacade,
                agentOrchestrator,
                taskStore,
                previewSessionService,
                mock(AgentEventStreamService.class),
                mock(AiProviderQueryService.class),
                // 실물을 쓴다 — #57 의 retryable 조립 규칙이 이 서비스로 옮겨졌다(#619).
                new TaskStatusQueryService(taskStore, agentOrchestrator),
                mock(com.example.dvely.agent.application.service.PreviewRevertService.class)
        );
        task = new AgentTask(
                "task-1",
                1L,
                11L,
                21L,
                TaskStatus.WAITING_INPUT,
                null,
                null,
                null,
                "question",
                Instant.now()
        );
        when(taskStore.getOwned("task-1", 1L)).thenReturn(task);
    }

    @Test
    void decideDelegatesPlanAndSubmissionFlowToFacade() {
        AgentPlan plan = new AgentPlan(
                List.of(new AgentStep(AgentType.CODE, Map.of("instruction", "수정"))),
                "reason",
                AiProvider.OPENAI,
                11L
        );
        AgentSubmission submission = new AgentSubmission(
                "task-2",
                TaskStatus.WAITING_APPROVAL,
                List.of(101L)
        );
        when(agentFacade.submit(1L, 11L, 21L, "수정해줘", AiProvider.OPENAI, null, null))
                .thenReturn(new AgentSubmitResult(plan, submission));

        var response = controller.decide(
                1L,
                new DecisionRequest("수정해줘", AiProvider.OPENAI, 11L, 21L, null, null)
        );

        assertThat(response.taskId()).isEqualTo("task-2");
        assertThat(response.status()).isEqualTo("WAITING_APPROVAL");
        assertThat(response.approvalIds()).containsExactly(101L);
        verify(agentFacade).submit(1L, 11L, 21L, "수정해줘", AiProvider.OPENAI, null, null);
        verifyNoInteractions(agentOrchestrator);
    }

    @Test
    void foreignUserCannotReadTaskStatus() {
        assertThatThrownBy(() -> controller.getTaskStatus(2L, "task-1"))
                .isInstanceOf(NotFoundException.class);
    }

    // ── #57 (QA report §5.6/H1/M3): retryable/pendingApprovalId response assembly ──────────────

    @Test
    void getTaskStatusIsNotRetryableWhenAnApprovalIsStillPendingEvenWithAttemptsRemaining() {
        // The QA-reported drift (H1): attempt(0) < maxAttempts(3) alone used to make this
        // retryable:true, but a still-PENDING approval (e.g. BuildFailureRecoveryService's
        // "자동 수정 및 재build" CHANGE approval) makes the real POST /retry 409 every time.
        // retryable must fold in the exact same pending-approval check AgentOrchestrator.retry()
        // enforces, and pendingApprovalId must surface that approval so the task screen can link
        // straight to it (M3) instead of requiring a separate GET /approvals scan.
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(snapshot(
                TaskStatus.FAILED, "빌드 실패", new AgentTaskFailure("로그 일부", "수정안", 0, 3)));
        when(agentOrchestrator.findPendingApprovalId("task-1")).thenReturn(77L);

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.retryable()).isFalse();
        assertThat(response.pendingApprovalId()).isEqualTo(77L);
    }

    @Test
    void getTaskStatusIsRetryableWhenNoApprovalIsPendingAndAttemptsRemain() {
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(snapshot(
                TaskStatus.FAILED, "빌드 실패", new AgentTaskFailure("로그 일부", "수정안", 0, 3)));
        when(agentOrchestrator.findPendingApprovalId("task-1")).thenReturn(null);

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.retryable()).isTrue();
        assertThat(response.pendingApprovalId()).isNull();
    }

    @Test
    void getTaskStatusIsNeverRetryableOnceAttemptsAreExhaustedRegardlessOfApprovals() {
        // No PENDING approval this time — must still stay false once attempt reaches maxAttempts,
        // i.e. the new pendingApprovalId check is additive (AND), never a replacement for the
        // existing attempt<maxAttempts guard.
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(snapshot(
                TaskStatus.FAILED, "빌드 실패", new AgentTaskFailure("로그 일부", "수정안", 3, 3)));
        when(agentOrchestrator.findPendingApprovalId("task-1")).thenReturn(null);

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.retryable()).isFalse();
    }

    @Test
    void getTaskStatusExposesPendingApprovalIdEvenWhileWaitingForTheInitialPlanApproval() {
        // pendingApprovalId is a general "what approval is this task blocked on" field (M3), not
        // limited to the FAILED/build-recovery case — a WAITING_APPROVAL task blocked on its
        // initial plan approval must link to it too, even though retryable correctly stays false
        // (only a FAILED task is ever retryable, regardless of pendingApprovalId).
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(snapshot(
                TaskStatus.WAITING_APPROVAL, null, null));
        when(agentOrchestrator.findPendingApprovalId("task-1")).thenReturn(9L);

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.retryable()).isFalse();
        assertThat(response.pendingApprovalId()).isEqualTo(9L);
    }

    @Test
    void foreignUserCannotSubmitTaskInput() {
        assertThatThrownBy(() -> controller.submitInput(2L, "task-1", new TaskInputRequest("secret")))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void foreignUserCannotCancelTask() {
        assertThatThrownBy(() -> controller.cancelTask(2L, "task-1"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void ownerCanCancelTask() {
        when(agentOrchestrator.cancel("task-1", 1L)).thenReturn(true);

        assertThat(controller.cancelTask(1L, "task-1").getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        verify(agentOrchestrator).cancel("task-1", 1L);
    }

    @Test
    void ownerInputQueuesPersistentTask() {
        // 대화 기록까지 함께 하도록 AgentOrchestrator#supplyInput 를 거친다 — 답이 대화에 남지
        // 않으면 되묻기 폼이 사라진 뒤 사용자가 무엇을 골랐는지 확인할 방법이 없다.
        when(agentOrchestrator.supplyInput("task-1", 1L, 21L, "my-domain")).thenReturn(true);

        assertThat(controller.submitInput(1L, "task-1", new TaskInputRequest("my-domain")).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        verify(agentOrchestrator).supplyInput("task-1", 1L, 21L, "my-domain");
    }

    @Test
    void ownerCannotSubmitInputWhenTaskIsNotWaiting() {
        when(taskStore.getOwned("task-1", 1L)).thenReturn(new AgentTask(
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
        ));

        assertThatThrownBy(() -> controller.submitInput(
                1L,
                "task-1",
                new TaskInputRequest("secret")
        ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("입력을 기다리는");
    }

    // ── #392: 태스크 응답은 주소가 아니라 유무만 낸다 (3단계에서 previewUrl 제거 완료) ──────────

    @Test
    void getTaskStatusReportsPreviewCreatedWhenTheTaskHasAPreviewUrl() {
        // FE 는 지금 previewUrl 이 비었는지로 폴링을 멈춘다. 그 판단에 주소가 필요하지 않다 —
        // 주소를 들고 가면 회전 뒤 404 를 잡는다(#391 에서 승인 메시지가 실제로 그랬다).
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(new TaskStore.StatusSnapshot(
                "task-1", TaskStatus.DONE, "https://qeploy.com/api/v1/previews/sess/token/", "요약", null, null, null, null, null));

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.previewCreated()).isTrue();
    }

    @Test
    void getTaskStatusReportsPreviewNotCreatedWhenThereIsNoPreviewUrl() {
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(new TaskStore.StatusSnapshot(
                "task-1", TaskStatus.RUNNING, null, null, null, null, null, null, null));

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.previewCreated()).isFalse();
    }

    @Test
    void getTaskStatusTreatsABlankPreviewUrlAsNoPreview() {
        // 빈 문자열이 true 로 새면 FE 는 프리뷰가 생겼다고 믿고 폴링을 멈춘 뒤 아무것도 못 연다.
        // 옛 FE 코드가 previewUrl?.trim() 으로 공백을 걸러냈던 것과 같은 판단을 서버가 한다.
        when(taskStore.getStatusSnapshot("task-1", 1L)).thenReturn(new TaskStore.StatusSnapshot(
                "task-1", TaskStatus.RUNNING, "   ", null, null, null, null, null, null));

        TaskStatusResponse response = controller.getTaskStatus(1L, "task-1").getBody();

        assertThat(response.previewCreated()).isFalse();
    }

    @Test
    void closingAllPreviewsReportsWhatClosedAndWhatWasKeptForATask() {
        // #650: 결과 승인을 기다리는 작업의 프리뷰는 남는다. 204 로는 그것을 말할 수 없어 200 과 본문으로 바꿨다.
        when(previewSessionService.closeAllOwned(1L)).thenReturn(new BulkPreviewCloseResult(1, List.of(
                new InUsePreview("session-9", 11L, "task-9", TaskStatus.WAITING_RESULT_APPROVAL))));

        PreviewCloseAllResponse response = controller.closeSession(1L);

        assertThat(response.closed()).isEqualTo(1);
        assertThat(response.kept()).singleElement().satisfies(kept -> {
            assertThat(kept.sessionId()).isEqualTo("session-9");
            assertThat(kept.taskStatus()).isEqualTo(TaskStatus.WAITING_RESULT_APPROVAL);
        });
    }

    @Test
    void closingAllPreviewsWithNothingOpenIsStillNotFound() {
        when(previewSessionService.closeAllOwned(1L)).thenReturn(new BulkPreviewCloseResult(0, List.of()));

        assertThatThrownBy(() -> controller.closeSession(1L)).isInstanceOf(NotFoundException.class);
    }

    /** {@link TaskStore#getStatusSnapshot} 의 결과. 실패 정보는 행이 있으면 언제나 있다. */
    private TaskStore.StatusSnapshot snapshot(TaskStatus status, String error, AgentTaskFailure failure) {
        return new TaskStore.StatusSnapshot("task-1", status, null, null, error, null, failure, null, null);
    }
}
