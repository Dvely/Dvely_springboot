package com.example.dvely.agent.presentation;

import com.example.dvely.agent.application.dto.AgentSubmission;
import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.AgentTaskFailure;
import com.example.dvely.agent.application.facade.AgentFacade;
import com.example.dvely.agent.application.orchestrator.AgentOrchestrator;
import com.example.dvely.agent.application.result.AgentSubmitResult;
import com.example.dvely.agent.application.service.AgentEventStreamService;
import com.example.dvely.agent.application.service.AiProviderQueryService;
import com.example.dvely.agent.application.service.PreviewRevertService;
import com.example.dvely.agent.application.service.TaskStatusQueryService;
import com.example.dvely.agent.application.service.TaskStatusQueryService.TaskStatusResult;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.agent.presentation.dto.AiProvidersResponse;
import com.example.dvely.agent.presentation.dto.DecisionRequest;
import com.example.dvely.agent.presentation.dto.DecisionResponse;
import com.example.dvely.agent.presentation.dto.AgentTaskEventResponse;
import com.example.dvely.agent.presentation.dto.ActiveTaskResponse;
import com.example.dvely.agent.presentation.dto.TaskStatusResponse;
import com.example.dvely.agent.presentation.dto.TaskInputRequest;
import com.example.dvely.common.exception.NotFoundException;
import com.example.dvely.common.response.RawApiResponse;
import com.example.dvely.preview.application.result.BulkPreviewCloseResult;
import com.example.dvely.preview.application.service.PreviewSessionService;
import com.example.dvely.preview.presentation.dto.response.PreviewCloseAllResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name = "Agent", description = "AI 에이전트 요청 처리 API. 자연어 요청을 분석하여 코드 생성·수정, GitHub Pages 배포, 도메인 연결을 비동기로 실행합니다.")
@RestController
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentController {

    private final AgentFacade           agentFacade;
    private final AgentOrchestrator     agentOrchestrator;
    private final TaskStore             taskStore;
    private final PreviewSessionService previewSessionService;
    private final AgentEventStreamService agentEventStreamService;
    private final AiProviderQueryService  aiProviderQueryService;
    private final TaskStatusQueryService  taskStatusQueryService;
    private final PreviewRevertService    previewRevertService;

    @Operation(
            summary = "에이전트 요청 제출",
            description = "자연어 요청을 분석해 실행 계획(steps)을 수립하고 비동기로 실행합니다. " +
                          "응답의 taskId로 진행 상태를 폴링하세요. " +
                          "기존 프로젝트 수정 시 projectId를 함께 전달하면 해당 저장소를 클론하여 작업합니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "요청 접수 완료. taskId 반환"),
            @ApiResponse(responseCode = "400", description = "요청 본문 유효성 오류"),
            @ApiResponse(responseCode = "401", description = "인증 필요")
    })
    @PostMapping("/decision")
    public DecisionResponse decide(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody DecisionRequest request) {

        AgentSubmitResult result = agentFacade.submit(
                userId,
                request.projectId(),
                request.conversationId(),
                request.content(),
                request.aiProvider(),
                request.model(),
                request.thinking()
        );
        AgentSubmission submission = result.submission();
        return new DecisionResponse(
                result.plan().steps(),
                result.plan().reasoning(),
                result.plan().aiProvider(),
                submission.taskId(),
                submission.status().name(),
                submission.approvalIds()
        );
    }

    @Operation(
            summary = "사용 가능한 AI 제공자·모델 목록",
            description = "요청 body 의 aiProvider·model 에 지정할 수 있는 값들을 반환합니다. "
                          + "apiKey 가 설정된 제공자만 담기며, 각 제공자의 기본 모델·선택 가능 모델·"
                          + "thinking 지원 모델을 함께 줍니다. FE 의 제공자 선택 UI 가 이걸 소비합니다. "
                          + "코딩 에이전트(CLAUDE_CODE·CODEX)는 서버 키가 아니라 **본인이 등록한 키**로 "
                          + "갈리므로, 해당 벤더 키를 등록한 사용자에게만 나타납니다. 이들은 모델·thinking 을 "
                          + "CLI 가 정하므로 목록이 비어 있습니다."
    )
    @GetMapping("/ai-providers")
    public AiProvidersResponse aiProviders(@Parameter(hidden = true) @AuthenticationPrincipal Long userId) {
        List<AiProvidersResponse.Provider> providers = aiProviderQueryService.availableProviders(userId).stream()
                .map(v -> new AiProvidersResponse.Provider(
                        v.provider(), v.defaultModel(), v.models(), v.thinkingModels()))
                .toList();
        return new AiProvidersResponse(providers);
    }

    @Operation(
            summary = "태스크 상태 조회",
            description = "비동기 에이전트 작업의 현재 상태를 반환합니다. " +
                          "status가 WAITING_INPUT이면 question 필드를 읽고 /input 엔드포인트로 응답을 보내야 합니다. " +
                          "status가 DONE이면 previewUrl(Docker 프리뷰) 또는 summary(배포/도메인 결과)를 확인하세요."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "태스크 상태 반환"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 taskId")
    })
    @GetMapping("/tasks/{taskId}")
    public ResponseEntity<TaskStatusResponse> getTaskStatus(
            @AuthenticationPrincipal Long userId,
            @Parameter(description = "에이전트 태스크 ID", example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
            @PathVariable String taskId) {
        // #619: 읽기 전용 트랜잭션 하나에서 run 행 프로젝션 1회 + approvals 1회. FE 가 2초마다 부르는 경로다.
        // #57 (QA report §5.6/H1/M3): pendingApprovalId reuses AgentOrchestrator's retry() gate
        // verbatim (see TaskStatusQueryService) so this read-side field can never drift from what
        // /retry actually enforces — a still-PENDING approval (e.g. BuildFailureRecoveryService's
        // "자동 수정 및 재build" CHANGE approval) both blocks /retry and is surfaced here for the
        // task screen to link directly to, without a separate GET /approvals scan (M3).
        TaskStatusResult task = taskStatusQueryService.find(taskId, userId)
                .orElseThrow(() -> taskNotFound(taskId));
        AgentTaskFailure failure = task.failure();
        return ResponseEntity.ok(new TaskStatusResponse(
                task.taskId(),
                task.status(),
                // 주소가 아니라 유무만 낸다 (#392 3단계). previewUrl 은 회전으로 죽는 스냅샷이었고,
                // 그 값을 그대로 내보내는 동안 이 응답을 믿은 쪽이 404 를 잡았다(#391).
                // 컬럼은 남는다 — 이 불리언의 근거다.
                task.previewUrl() != null && !task.previewUrl().isBlank(),
                task.summary(),
                task.error(),
                task.question(),
                failure == null ? null : failure.logExcerpt(),
                failure == null ? null : failure.suggestedFix(),
                failure == null ? 0 : failure.attempt(),
                failure == null ? 0 : failure.maxAttempts(),
                task.retryable(),
                task.pendingApprovalId(),
                task.clarification(),
                task.answeredClarification()
        ));
    }

    @Operation(
            summary = "대화의 현재 진행/대기 태스크 조회",
            description = "새로고침 후 복구용. 대화의 살아있는(비-terminal) 태스크의 {taskId, status}를 반환하고, "
                    + "없으면 204입니다. FE는 이 taskId로 GET /tasks/{id}를 불러 상태에 맞는 UI(WAITING_INPUT이면 "
                    + "되묻기 폼 등)를 복구합니다 — 메시지가 taskId를 안 실어(과거 조회 시 null) 잃어버린 되묻기/진행 "
                    + "태스크에 다시 닿는 경로입니다. 소유자 본인 태스크만 반환합니다."
    )
    @GetMapping("/conversations/{conversationId}/active-task")
    public ResponseEntity<ActiveTaskResponse> getActiveTask(
            @AuthenticationPrincipal Long userId,
            @Parameter(description = "대화 ID") @PathVariable Long conversationId) {
        return taskStore.findActiveTask(conversationId, userId)
                .map(t -> ResponseEntity.ok(new ActiveTaskResponse(t.taskId(), t.status())))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "태스크 이벤트 조회", description = "afterEventId 이후의 영속 Agent 이벤트를 시간순으로 반환합니다.")
    @GetMapping("/tasks/{taskId}/events")
    public ResponseEntity<List<AgentTaskEventResponse>> getTaskEvents(
            @AuthenticationPrincipal Long userId,
            @PathVariable String taskId,
            @Parameter(description = "마지막으로 받은 event ID")
            @RequestParam(defaultValue = "0") Long afterEventId
    ) {
        if (taskStore.getOwned(taskId, userId) == null) {
            throw taskNotFound(taskId);
        }
        return ResponseEntity.ok(taskStore.getEvents(taskId, userId, afterEventId).stream()
                .map(event -> new AgentTaskEventResponse(
                        event.eventId(),
                        event.taskId(),
                        event.type(),
                        event.status(),
                        event.message(),
                        event.stepIndex(),
                        event.stepTotal(),
                        event.agentType(),
                        event.createdAt()
                ))
                .toList());
    }

    @Operation(summary = "태스크 이벤트 스트림", description = "DB에 저장된 Agent 이벤트를 SSE로 전달합니다.")
    @GetMapping(value = "/tasks/{taskId}/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RawApiResponse
    public ResponseEntity<SseEmitter> streamTaskEvents(
            @AuthenticationPrincipal Long userId,
            @PathVariable String taskId,
            @RequestParam(defaultValue = "0") Long afterEventId
    ) {
        SseEmitter emitter = agentEventStreamService.open(userId, taskId, afterEventId);
        return emitter == null
                ? ResponseEntity.notFound().build()
                : ResponseEntity.ok(emitter);
    }

    @Operation(
            summary = "사용자 입력 제출",
            description = "태스크가 WAITING_INPUT 상태일 때 에이전트가 요구하는 값을 제출합니다. " +
                          "예: 새 프로젝트의 GitHub 저장소 이름, 연결할 도메인 주소 등."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "입력 수신 완료, 에이전트 재개"),
            @ApiResponse(responseCode = "400", description = "태스크가 WAITING_INPUT 상태가 아님"),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 taskId 또는 입력 대기 만료"),
            @ApiResponse(responseCode = "429", description = "ACTIVE_RUN_LIMIT_EXCEEDED — 사용자별 동시 런 상한(#509). 답은 저장되지 않는다")
    })
    @PostMapping("/tasks/{taskId}/input")
    public ResponseEntity<Void> submitInput(
            @AuthenticationPrincipal Long userId,
            @Parameter(description = "에이전트 태스크 ID", example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
            @PathVariable String taskId,
            @Valid @RequestBody TaskInputRequest request) {

        AgentTask task = taskStore.getOwned(taskId, userId);
        if (task == null) {
            throw taskNotFound(taskId);
        }
        if (task.status() != com.example.dvely.agent.application.dto.TaskStatus.WAITING_INPUT) {
            throw new IllegalStateException("사용자 입력을 기다리는 Agent task가 아닙니다. taskId=" + taskId);
        }
        // 값 저장과 대화 기록을 함께 한다(AgentOrchestrator#supplyInput) — 답이 대화에 남지 않으면
        // 폼이 사라진 뒤 사용자가 무엇을 골랐는지 확인할 방법이 없다.
        boolean accepted = agentOrchestrator.supplyInput(taskId, userId, task.conversationId(), request.value());
        if (!accepted) {
            throw taskNotFound(taskId);
        }
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "에이전트 태스크 취소", description = "현재 사용자가 소유한 대기 또는 실행 중 태스크를 취소합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "태스크 취소 완료"),
            @ApiResponse(responseCode = "404", description = "존재하지 않거나 소유하지 않은 taskId")
    })
    @DeleteMapping("/tasks/{taskId}")
    public ResponseEntity<Void> cancelTask(
            @AuthenticationPrincipal Long userId,
            @Parameter(description = "에이전트 태스크 ID")
            @PathVariable String taskId) {
        if (!agentOrchestrator.cancel(taskId, userId)) {
            throw taskNotFound(taskId);
        }
        return ResponseEntity.noContent().build();
    }

    @Operation(
            summary = "실패한 태스크 재시도",
            description = "저장된 plan과 현재 step부터 task를 다시 queue에 넣습니다. " +
                          "GET /tasks/{taskId} 응답의 pendingApprovalId가 non-null이면(#57) 이 호출은 " +
                          "항상 409로 거부되니, 먼저 POST /approvals/{pendingApprovalId}/approve로 " +
                          "그 승인을 처리하세요(승인 자체가 재실행을 트리거함). retryable:true일 때만 호출하세요."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "재시도 큐에 등록 완료"),
            @ApiResponse(responseCode = "409", description = "재시도 불가 — PENDING 승인이 남아있거나 attempt가 maxAttempts에 도달함"),
            @ApiResponse(responseCode = "429", description = "ACTIVE_RUN_LIMIT_EXCEEDED — 사용자별 동시 런 상한(#509)")
    })
    @PostMapping("/tasks/{taskId}/retry")
    public ResponseEntity<Void> retryTask(
            @AuthenticationPrincipal Long userId,
            @PathVariable String taskId
    ) {
        if (!agentOrchestrator.retryByOwner(taskId, userId)) {
            throw new IllegalStateException("재시도할 수 없는 Agent task입니다. taskId=" + taskId);
        }
        return ResponseEntity.accepted().build();
    }

    @Operation(
            summary = "프리뷰를 이 작업이 고치기 전으로 되돌리기",
            description = "변경 전후를 비교한 뒤 되돌리기를 고를 때 부릅니다. CODE 가 고치기 직전에 떠 둔 앱 파일(node_modules·.git 제외, "
                    + "6시간 보관)로 프로젝트의 열린 프리뷰를 되돌리고, 의존성을 다시 맞춘 뒤 프리뷰 서버를 다시 띄웁니다. 끝날 때까지 "
                    + "기다립니다(수 초~수십 초). 저장소가 없는 프로젝트만 — 저장소가 있으면 결과 승인의 거절이 되돌립니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "되돌리고 프리뷰를 다시 띄웠다"),
            @ApiResponse(responseCode = "404", description = "없는 작업·남의 작업"),
            @ApiResponse(responseCode = "409", description = "되돌릴 수 없다 — 작업이 아직 돈다, 저장소가 연결됐다, 떠 둔 파일이 없거나 기한이 지났다, "
                    + "그 뒤로 프리뷰가 새로 떴다, 열린 프리뷰가 없다. 메시지가 이유를 말한다")
    })
    @PostMapping("/tasks/{taskId}/preview-revert")
    public ResponseEntity<Void> revertPreview(
            @AuthenticationPrincipal Long userId,
            @PathVariable String taskId
    ) {
        previewRevertService.revert(taskId, userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(
            summary = "에이전트 세션 종료",
            description = "현재 사용자의 열린 PreviewSession 을 모두 닫고 Docker 컨테이너를 종료합니다. "
                    + "진행 중이거나 결정(결과 승인 등)을 기다리는 작업의 프리뷰는 닫지 않고 `kept` 에 남깁니다 — 그 작업물은 "
                    + "컨테이너 안에만 있습니다(#650). 끝난 작업(DONE·CANCELLED)·실패한 작업(FAILED)·프로젝트 프리뷰는 닫습니다."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "닫은 수(`closed`)와 남긴 프리뷰(`kept`)"),
            @ApiResponse(responseCode = "404", description = "열린 프리뷰 없음"),
            @ApiResponse(responseCode = "409", description = "PREVIEW_IN_USE — 열린 프리뷰가 모두 작업이 쓰는 것이라 하나도 닫지 않았다. "
                    + "`data.blocked` 에 막은 세션"),
            @ApiResponse(responseCode = "401", description = "인증 필요")
    })
    @DeleteMapping("/session")
    public PreviewCloseAllResponse closeSession(@AuthenticationPrincipal Long userId) {
        BulkPreviewCloseResult result = previewSessionService.closeAllOwned(userId);
        if (result.closed() == 0 && result.kept().isEmpty()) {
            throw new NotFoundException("종료할 PreviewSession을 찾을 수 없습니다.");
        }
        return PreviewCloseAllResponse.from(result);
    }

    private NotFoundException taskNotFound(String taskId) {
        return new NotFoundException("Agent task를 찾을 수 없습니다. taskId=" + taskId);
    }
}
