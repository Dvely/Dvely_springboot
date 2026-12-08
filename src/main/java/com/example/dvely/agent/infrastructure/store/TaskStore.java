package com.example.dvely.agent.infrastructure.store;

import com.example.dvely.agent.application.dto.AgentPlan;
import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.AnsweredClarification;
import com.example.dvely.agent.application.dto.ClarificationRequest;
import com.example.dvely.agent.application.dto.AgentTaskEvent;
import com.example.dvely.agent.application.dto.AgentTaskFailure;
import com.example.dvely.agent.application.dto.TaskStatus;
import com.example.dvely.agent.application.stream.AgentEventAppendedEvent;
import com.example.dvely.agent.infrastructure.persistence.entity.AgentRunEntity;
import com.example.dvely.agent.infrastructure.persistence.entity.AgentRunEventEntity;
import com.example.dvely.agent.infrastructure.persistence.repository.SpringDataAgentRunEventRepository;
import com.example.dvely.agent.infrastructure.persistence.repository.SpringDataAgentRunRepository;
import com.example.dvely.common.worker.WorkQueue;
import com.example.dvely.common.worker.WorkQueuedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@Slf4j
@RequiredArgsConstructor
public class TaskStore {

    private static final List<String> RUNNABLE_STATUSES = List.of(
            TaskStatus.QUEUED.name(),
            TaskStatus.RETRY_WAIT.name()
    );
    private static final Duration LEASE_DURATION = Duration.ofMinutes(2);
    // ADR-Y2: grace period before a WAITING_APPROVAL task becomes a sweep candidate — correctness
    // comes entirely from the task-row lock taken inside recoverStuckApprovedTask (a task whose
    // approve() is genuinely still in flight simply loses that lock race and the sweep no-ops), so
    // this grace period is purely to avoid pointless lock waits against a task an approve() call is
    // actively finishing up on. Not a correctness-affecting number.
    private static final Duration STUCK_APPROVAL_GRACE = Duration.ofSeconds(30);
    // 사람의 결정을 기다리는 상태들. 워커가 집을 수 없으므로(RUNNABLE_STATUSES 밖) 결정이
    // 오지 않으면 스스로 빠져나올 길이 없다 — 방치 스윕이 닫아주는 대상이다.
    private static final List<String> AWAITING_DECISION_STATUSES = List.of(
            TaskStatus.WAITING_APPROVAL.name(),
            TaskStatus.WAITING_RESULT_APPROVAL.name()
    );

    private final SpringDataAgentRunRepository runRepository;
    private final SpringDataAgentRunEventRepository eventRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void save(AgentTask task) {
        runRepository.save(AgentRunEntity.from(task));
        appendEvent(task.taskId(), "CREATED", task.status(), "요청을 받았습니다.");
    }

    @Transactional(readOnly = true)
    public AgentTask getOwned(String taskId, Long ownerUserId) {
        return runRepository.findByTaskIdAndOwnerUserId(taskId, ownerUserId)
                .map(AgentRunEntity::toTask)
                .orElse(null);
    }

    /**
     * 스트림 루프용 1쿼리 프로젝션(#339 4-1). 소유자가 아니거나 태스크가 없으면 {@code null}.
     *
     * <p>{@link #getOwned} 를 매초 부르던 자리다 — 그 호출은 루프가 쓰지도 않는
     * {@code plan_json} LONGTEXT 까지 실어 왔다. 여기서는 상태와 마지막 이벤트 번호만 한
     * 문장으로 읽는다. 소유권 조건은 그 문장 안에 그대로 남는다 — 같은 인덱스 조회라 공짜다.</p>
     */
    @Transactional(readOnly = true)
    public StreamState getStreamState(String taskId, Long ownerUserId) {
        return runRepository.findStreamState(taskId, ownerUserId)
                .map(state -> new StreamState(
                        TaskStatus.valueOf(state.status()),
                        state.lastEventId() == null ? 0L : state.lastEventId()))
                .orElse(null);
    }

    /** 스트림 한 틱이 알아야 할 전부 — 태스크 상태와 마지막 이벤트 번호. */
    public record StreamState(TaskStatus status, long lastEventId) {}

    /**
     * 스트림 루프의 이벤트 조회. {@link #getEvents} 와 달리 소유권을 다시 묻지 않는다 —
     * 같은 틱의 {@link #getStreamState} 가 이미 소유자 조건으로 걸러냈고, 그것을 여기서 한 번 더
     * 확인하면 매 틱 쿼리가 하나 늘어난다.
     */
    @Transactional(readOnly = true)
    public List<AgentTaskEvent> getEventsSince(String taskId, long afterEventId) {
        return eventRepository
                .findByTaskIdAndIdGreaterThanOrderByIdAsc(taskId, afterEventId)
                .stream()
                .map(AgentRunEventEntity::toResult)
                .toList();
    }

    @Transactional(readOnly = true)
    public AgentTask get(String taskId) {
        return runRepository.findById(taskId)
                .map(AgentRunEntity::toTask)
                .orElse(null);
    }

    @Transactional
    public void savePlan(String taskId, AgentPlan plan) {
        AgentRunEntity run = requireRun(taskId);
        run.savePlan(writePlan(plan));
    }

    @Transactional(readOnly = true)
    public AgentPlan getPlan(String taskId) {
        return runRepository.findById(taskId)
                .map(AgentRunEntity::getPlanJson)
                .filter(json -> !json.isBlank())
                .map(this::readPlan)
                .orElse(null);
    }

    private static final List<String> TERMINAL_STATUSES = List.of("DONE", "FAILED", "CANCELLED");

    /**
     * 대화의 현재 살아있는(비-terminal) 태스크 포인터. 새로고침 후 FE 가 WAITING_INPUT(되묻기) 폼이나
     * 진행 상태를 복구하는 데 쓴다 — 없으면 empty. 소유자만 보고, terminal(DONE/FAILED/CANCELLED)은 제외.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<ActiveTask> findActiveTask(Long conversationId, Long userId) {
        if (conversationId == null || userId == null) {
            return java.util.Optional.empty();
        }
        return runRepository.findActiveRuns(
                        conversationId, userId, TERMINAL_STATUSES,
                        org.springframework.data.domain.PageRequest.of(0, 1))
                .stream().findFirst()
                .map(view -> new ActiveTask(view.getTaskId(), TaskStatus.valueOf(view.getStatus())));
    }

    /** 대화의 현재 살아있는 태스크 포인터(id + 상태). */
    public record ActiveTask(String taskId, TaskStatus status) {}

    /** WAITING_INPUT 인 CLARIFY 태스크의 구조화 질문. 없거나 단순 텍스트 입력이면 null(FE 는 텍스트로 폴백). */
    @Transactional(readOnly = true)
    public ClarificationRequest getClarification(String taskId) {
        return parseClarification(runRepository.findById(taskId)
                .map(AgentRunEntity::getClarificationJson)
                .orElse(null));
    }

    /**
     * 이미 답한 되묻기. 답이 없었거나(되묻기를 거치지 않은 태스크) 스냅샷을 못 읽으면 null 이다 —
     * 읽기 실패로 태스크 조회 전체를 깨뜨리지 않는다. 이 값은 화면을 꾸미는 부가 정보라,
     * 없으면 예전처럼 보이는 것으로 충분하다.
     */
    public AnsweredClarification getAnsweredClarification(String taskId) {
        return parseAnsweredClarification(taskId, runRepository.findById(taskId)
                .map(AgentRunEntity::getAnsweredClarificationJson)
                .orElse(null));
    }

    /**
     * {@code GET /agent/tasks/{taskId}} 가 run 행에서 필요한 전부를 한 문장으로 읽는다(#619). 소유자가 아니거나
     * 태스크가 없으면 {@code null}.
     *
     * <p>FE 가 2초마다 폴링하는 경로다. 예전에는 {@link #getOwned}·{@link #getFailure}·{@link #getClarification}·
     * {@link #getAnsweredClarification} 이 같은 행을 엔티티로 네 번 읽고(매번 {@code plan_json LONGTEXT} 포함)
     * 트랜잭션도 각자 열었다. 값은 그 네 메서드와 같게 만든다 — 되묻기 파싱은 같은 함수를 쓴다.</p>
     */
    @Transactional(readOnly = true)
    public StatusSnapshot getStatusSnapshot(String taskId, Long ownerUserId) {
        return runRepository.findStatusView(taskId, ownerUserId)
                .map(view -> new StatusSnapshot(
                        view.taskId(),
                        TaskStatus.valueOf(view.status()),
                        view.previewUrl(),
                        view.summary(),
                        view.error(),
                        view.question(),
                        new AgentTaskFailure(view.failureLog(), view.suggestedFix(), view.attempt(), view.maxAttempts()),
                        parseClarification(view.clarificationJson()),
                        parseAnsweredClarification(taskId, view.answeredClarificationJson())))
                .orElse(null);
    }

    /**
     * 작업 id 들의 상태를 한 문장으로 읽는다(#651 내 프리뷰 목록). 런 행이 없는 id 는 결과에 없다. 소유자는 보지 않는다 —
     * 부르는 쪽이 이미 자기 세션의 작업 id 만 넘긴다.
     */
    @Transactional(readOnly = true)
    public Map<String, TaskStatus> statusesOf(Collection<String> taskIds) {
        if (taskIds.isEmpty()) {
            return Map.of();
        }
        Map<String, TaskStatus> statuses = new HashMap<>();
        for (SpringDataAgentRunRepository.ActiveRunView view : runRepository.findStatusesByTaskIdIn(taskIds)) {
            statuses.put(view.getTaskId(), TaskStatus.valueOf(view.getStatus()));
        }
        return statuses;
    }

    /** {@link #getStatusSnapshot} 의 결과. 실패 정보는 행이 있으면 언제나 있다({@link #getFailure} 와 같다). */
    public record StatusSnapshot(
            String taskId,
            TaskStatus status,
            String previewUrl,
            String summary,
            String error,
            String question,
            AgentTaskFailure failure,
            ClarificationRequest clarification,
            AnsweredClarification answeredClarification
    ) {}

    private ClarificationRequest parseClarification(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ClarificationRequest.class);
        } catch (Exception e) {
            return null;
        }
    }

    private AnsweredClarification parseAnsweredClarification(String taskId, String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AnsweredClarification.class);
        } catch (Exception e) {
            log.warn("answered clarification 파싱 실패: taskId={}", taskId, e);
            return null;
        }
    }

    @Transactional
    public void removePlan(String taskId) {
        requireRun(taskId).clearPlan();
    }

    @Transactional
    public void markWaitingApproval(String taskId, String summary) {
        AgentRunEntity run = requireRun(taskId);
        run.waitForApproval(summary);
        appendEvent(taskId, "WAITING_APPROVAL", TaskStatus.WAITING_APPROVAL, summary);
    }

    @Transactional
    public void enqueue(String taskId) {
        AgentRunEntity run = requireRun(taskId);
        run.enqueue(false);
        // 타임라인에 그대로 보이는 글이라 사용자 말로 쓴다(내부 용어 "Agent task"·"worker" 를 쓰지 않는다)
        appendEvent(taskId, "QUEUED", TaskStatus.QUEUED, "실행 순서를 기다리고 있습니다.");
        signalWorkQueued();
    }

    @Transactional
    public boolean retry(String taskId, Long ownerUserId) {
        AgentRunEntity run = runRepository.findByTaskIdAndOwnerUserId(taskId, ownerUserId)
                .orElse(null);
        if (run == null
                || TaskStatus.valueOf(run.getStatus()) != TaskStatus.FAILED
                || run.getAttempt() >= run.getMaxAttempts()) {
            return false;
        }
        run.enqueue(true);
        appendEvent(taskId, "RETRY_QUEUED", TaskStatus.RETRY_WAIT, "수정안을 적용해 작업을 다시 실행합니다.");
        signalWorkQueued();
        return true;
    }

    /**
     * 폴링 한 번이 하는 일 전부 — 만료 리스 회수와 claim 을 <b>한 트랜잭션</b>으로 묶는다(#340 5-1).
     *
     * <p>둘을 따로 부르면 폴링 한 번이 트랜잭션 두 개가 되고, 트랜잭션 하나는
     * {@code SET autocommit=0} → 쿼리 → {@code COMMIT} → {@code SET autocommit=1} 로 왕복 네 번이다.
     * 유휴 상태 실측에서 비용의 대부분이 SELECT 가 아니라 이 의례였다 — 합치는 것만으로 절반이
     * 줄어든다.</p>
     *
     * <p>덤으로 회수 지연이 한 폴링 짧아진다. 회수 UPDATE 가 같은 트랜잭션에서 먼저 반영되므로,
     * 방금 RETRY_WAIT 로 돌아온 태스크를 <b>같은 폴링의</b> claim 이 곧바로 집는다.</p>
     *
     * @param claimLimit 0 이하면 claim 쿼리를 아예 내지 않는다 — 실행기가 포화라 집어봐야 곧바로
     *                   되돌려야 하는 상황(ADR-Y3)에서도 <b>회수는 계속 돌아야</b> 하기 때문이다.
     *                   포화를 이유로 폴링을 통째로 건너뛰면 좀비 리스가 그만큼 오래 남는다.
     */
    @Transactional
    public PollBatch recoverAndClaim(String workerId, int claimLimit) {
        List<String> leaseExhausted = recoverExpiredLeases();
        List<String> claimed = claimLimit > 0 ? claimRunnableTasks(workerId, claimLimit) : List.of();
        return new PollBatch(leaseExhausted, claimed);
    }

    /**
     * 폴링 한 번의 결과.
     *
     * @param leaseExhausted 복구 횟수를 소진해 FAILED 로 닫힌 taskId — 호출자가 사용자에게 알린다
     * @param claimed        이번 폴링이 집은 taskId
     */
    public record PollBatch(List<String> leaseExhausted, List<String> claimed) {

        /** 이번 폴링이 무언가라도 건드렸는가 — 워커의 백오프 판단 근거. */
        public boolean touchedWork() {
            return !leaseExhausted.isEmpty() || !claimed.isEmpty();
        }
    }

    @Transactional
    public List<String> claimRunnableTasks(String workerId, int limit) {
        List<String> candidates = runRepository.findRunnableTaskIds(
                RUNNABLE_STATUSES,
                LocalDateTime.now(),
                PageRequest.of(0, limit)
        );
        LocalDateTime leaseUntil = LocalDateTime.now().plus(LEASE_DURATION);
        return candidates.stream()
                .filter(taskId -> runRepository.claim(
                        taskId,
                        workerId,
                        leaseUntil,
                        TaskStatus.RUNNING.name(),
                        RUNNABLE_STATUSES
                ) == 1)
                .peek(taskId -> appendEvent(
                        taskId,
                        "STARTED",
                        TaskStatus.RUNNING,
                        "작업을 시작했습니다."
                ))
                .toList();
    }

    /**
     * ADR-Y5: rewritten from read-then-modify to per-task conditional UPDATEs (the same
     * "affected-row-count decides whether we get to act" shape as {@link #claimRunnableTasks}'s
     * {@code claim}, F9's model). This is what makes concurrent recovery attempts against the same
     * expired row safe — two instances (or an instance racing itself across two scheduler ticks)
     * both reading the same stale candidate can each attempt their conditional UPDATE, but only the
     * one that actually still finds {@code status='RUNNING'} at UPDATE time succeeds; the loser's
     * WHERE clause matches zero rows and it silently no-ops instead of double-incrementing
     * {@code attempt} or appending a duplicate event (closes audit G7). Candidate IDs are read
     * unlocked and in taskId-ascending order (LO-2) — the ordering mostly documents intent for a
     * future multi-row batch; today at most one row is realistically contended at a time.
     */
    /**
     * @return 최대 복구 횟수를 넘겨 FAILED 로 닫힌 taskId 들. 호출자가 이 목록으로 사용자에게
     *         알린다 — 이 경로는 사람이 만든 실패가 아니라 실행이 통째로 사라진 경우이므로,
     *         채팅에 아무 말도 남지 않으면 화면이 그냥 멈춘 것처럼 보인다. 여기서 직접 채팅에
     *         쓰지 않는 이유는 이 클래스가 인프라 계층이라 AgentMessageService 를 들 수 없기
     *         때문이다.
     */
    @Transactional
    public List<String> recoverExpiredLeases() {
        List<String> candidates = runRepository.findExpiredLeaseTaskIds(
                TaskStatus.RUNNING.name(),
                LocalDateTime.now()
        );
        List<String> exhausted = new ArrayList<>();
        for (String taskId : candidates) {
            if (recoverOneExpiredLease(taskId)) {
                exhausted.add(taskId);
            }
        }
        return exhausted;
    }

    /** @return 복구 횟수를 소진해 FAILED 로 닫혔으면 true. */
    private boolean recoverOneExpiredLease(String taskId) {
        LocalDateTime now = LocalDateTime.now();
        int exhausted = runRepository.failExhaustedLease(
                taskId,
                TaskStatus.RUNNING.name(),
                now,
                TaskStatus.FAILED.name(),
                "중단된 실행의 최대 복구 횟수에 도달했습니다.",
                "task 로그를 확인한 뒤 새 요청으로 다시 실행해주세요."
        );
        if (exhausted == 1) {
            appendEvent(
                    taskId,
                    "RECOVERY_EXHAUSTED",
                    TaskStatus.FAILED,
                    "중단된 실행의 최대 복구 횟수에 도달했습니다."
            );
            return true;
        }
        int recovered = runRepository.recoverLease(
                taskId,
                TaskStatus.RUNNING.name(),
                now,
                TaskStatus.RETRY_WAIT.name()
        );
        if (recovered == 1) {
            appendEvent(
                    taskId,
                    "LEASE_RECOVERED",
                    TaskStatus.RETRY_WAIT,
                    "중단된 실행을 감지해 다시 대기열에 넣었습니다."
            );
        }
        // If neither UPDATE affected a row, some other actor (a racing recovery attempt, or a
        // heartbeat that renewed the lease a moment ago) already resolved this row between the
        // candidate read above and now — a correct, silent no-op.
        return false;
    }

    /**
     * ADR-Y3: atomically hands a claimed-but-rejected task back to QUEUED without touching
     * {@code attempt} — executor pool saturation is backpressure caused by system load, not a
     * failed run, so it must not spend the task's retry budget (maxAttempts=3, design's explicit
     * deviation from "RETRY_WAIT" — see the ADR for why QUEUED is correct here). The WHERE clause
     * mirrors {@code claim}'s own conditional-UPDATE pattern (task_id + status + lease_owner), so
     * this can never race a concurrent {@link #recoverExpiredLeases} attempt at the same row into a
     * double transition: whichever UPDATE commits first wins, the other's WHERE clause matches
     * zero rows.
     *
     * @return true iff this call actually performed the transition (and therefore appended the
     *         {@code DISPATCH_REJECTED} event) — false means some other actor already moved the
     *         row off RUNNING first (e.g. a lease-expiry recovery beat this call to it).
     */
    @Transactional
    public boolean releaseClaim(String taskId, String workerId, long backoffMillis) {
        int updated = runRepository.releaseClaim(
                taskId,
                workerId,
                LocalDateTime.now().plus(Duration.ofMillis(backoffMillis)),
                TaskStatus.RUNNING.name(),
                TaskStatus.QUEUED.name()
        );
        if (updated == 1) {
            appendEvent(
                    taskId,
                    "DISPATCH_REJECTED",
                    TaskStatus.QUEUED,
                    "실행기가 포화 상태라 작업을 재대기열로 반환했습니다."
            );
        }
        return updated == 1;
    }

    /**
     * ADR-Y1's task-row mutex — the single first lock every task-bound decision (approve/reject
     * (plan and RESULT alike)/cancel/sweep) must acquire before touching any {@code approvals} row
     * (lock hierarchy {@code agent_runs -> approvals}, design §2). {@code MANDATORY} propagation is
     * a deliberate contract trap: this method is only meaningful inside an existing transaction —
     * the row lock is released the instant the surrounding transaction ends, so calling this
     * without one would silently open-and-immediately-close a transaction around a lock the caller
     * no longer holds by its very next statement. Failing loudly here (an unambiguous
     * {@code IllegalTransactionStateException}) turns that class of bug into an immediate,
     * unmissable failure instead of an intermittent race discovered in production.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AgentTask lockTask(String taskId) {
        return runRepository.findByTaskIdForUpdate(taskId)
                .map(AgentRunEntity::toTask)
                .orElseThrow(() -> new IllegalStateException("Agent task를 찾을 수 없습니다. taskId=" + taskId));
    }

    /**
     * ADR-Y2 sweep candidates: WAITING_APPROVAL tasks that have sat unchanged past the grace
     * period. Unlocked scalar read — real re-verification happens under the task lock in
     * {@code AgentOrchestrator#recoverStuckApprovedTask}, so a false positive here (e.g. an
     * approve() that is still genuinely in flight) only costs that call a lock wait, never a wrong
     * transition.
     */
    @Transactional(readOnly = true)
    public List<String> findStuckWaitingApprovalTaskIds() {
        return runRepository.findStuckWaitingApprovalTaskIds(
                TaskStatus.WAITING_APPROVAL.name(),
                LocalDateTime.now().minus(STUCK_APPROVAL_GRACE)
        );
    }

    /**
     * 방치 스윕 후보: 사람의 결정을 기다리는 두 상태 중 TTL 을 넘기도록 아무 변화가 없었던
     * 태스크. {@link #findStuckWaitingApprovalTaskIds} 와 조건이 정반대라는 점이 중요하다 —
     * 저쪽은 승인이 전부 APPROVED 인데 실행으로 못 넘어간 것을 구조하고, 이쪽은 아무도 결정하지
     * 않아 영영 남을 것을 닫는다. 그래서 PENDING 승인을 가진 태스크는 저쪽 스윕에서 매 분 후보로
     * 잡혔다가 매 분 그냥 지나쳐졌다.
     *
     * 비잠금 스칼라 읽기다. 재확인은 {@code AgentOrchestrator#abandonStaleApprovalTask} 가
     * 태스크 행 잠금 아래에서 하므로, 여기서의 오검출(예: 방금 결정이 커밋된 태스크)은 그 호출이
     * 상태 재검사로 조용히 no-op 되는 것으로 끝난다.
     */
    @Transactional(readOnly = true)
    /**
     * 결과 승인을 기다리는 태스크 전부. {@code LostPreviewApprovalSweeper} 가 이 중에서 프리뷰가
     * 이미 회수된 것을 골라낸다 — 나이로 거르지 않으므로 여기서는 시간 조건을 두지 않는다.
     */
    public List<String> findResultApprovalWaitingTaskIds() {
        return runRepository.findResultApprovalWaitingTaskIds(TaskStatus.WAITING_RESULT_APPROVAL.name());
    }

    public List<String> findAbandonedApprovalTaskIds(Duration ttl) {
        return runRepository.findAbandonedApprovalTaskIds(
                AWAITING_DECISION_STATUSES,
                LocalDateTime.now().minus(ttl)
        );
    }

    /**
     * 시작되지 않은 채 방치된 PENDING 태스크 후보. {@code ChatCommandService} 의 비동기 Decision 이
     * {@code createPending} 으로 PENDING 을 먼저 커밋한 뒤 프로세스가 죽으면(배포 재기동 등) 계획
     * 없이 PENDING 으로 남는데, 워커도 다른 스윕도 이 상태를 집지 않는다 — 이 스윕이 유일한 출구다.
     *
     * 비잠금 스칼라 읽기다. 재확인은 {@code AgentOrchestrator#failStalePendingTask} 가 태스크 행
     * 잠금 아래에서 하므로, 오검출(예: 방금 확정으로 넘어간 태스크)은 상태 재검사로 조용히 no-op 된다.
     */
    @Transactional(readOnly = true)
    public List<String> findStalePendingTaskIds(Duration grace) {
        return runRepository.findStalePendingTaskIds(
                TaskStatus.PENDING.name(),
                LocalDateTime.now().minus(grace)
        );
    }

    /**
     * ADR-Y2's actual state transition for a sweep-recovered task — mirrors {@link #enqueue}
     * (WAITING_APPROVAL -&gt; QUEUED) but appends a distinctly-named audit event instead of the
     * generic "QUEUED" one, so this recovery path is distinguishable from an ordinary approve on
     * the {@code agent_run_events} timeline (and, per the ADR, its very occurrence is itself a
     * regression signal worth alarming on).
     */
    @Transactional
    public void recoverStuckApproval(String taskId) {
        AgentRunEntity run = requireRun(taskId);
        run.enqueue(false);
        appendEvent(
                taskId,
                "APPROVAL_SWEEP_RECOVERED",
                TaskStatus.QUEUED,
                "지연된 승인 처리를 복구해 작업을 시작합니다."
        );
        signalWorkQueued();
    }

    /**
     * ADR-Y4: renewal is scoped to exactly the task IDs the caller's {@code
     * AgentExecutionRegistry} can currently vouch for — an empty collection skips the query
     * entirely rather than issuing a pointless {@code task_id IN ()}. Unconditionally renewing
     * "every RUNNING row owned by workerId" (the pre-#55 behavior) was precisely the D2/G1 bug:
     * a task the executor rejected still looked RUNNING in the DB with no thread behind it, and
     * this call used to keep its lease alive forever regardless.
     */
    @Transactional
    public void renewWorkerLeases(String workerId, Collection<String> taskIds) {
        if (taskIds.isEmpty()) {
            return;
        }
        runRepository.renewWorkerLeases(
                workerId,
                LocalDateTime.now().plus(LEASE_DURATION),
                TaskStatus.RUNNING.name(),
                taskIds
        );
    }

    @Transactional
    public void markStepCompleted(String taskId, int nextStep) {
        requireRun(taskId).completeStep(nextStep);
    }

    @Transactional
    public void updateProgress(String taskId, String previewUrl, String summary) {
        requireRun(taskId).updateProgress(previewUrl, summary);
    }

    @Transactional(readOnly = true)
    public int getCurrentStep(String taskId) {
        return requireRun(taskId).getCurrentStep();
    }

    @Transactional
    public void markDone(String taskId, String previewUrl, String summary) {
        AgentRunEntity run = requireRun(taskId);
        if (TaskStatus.valueOf(run.getStatus()) == TaskStatus.CANCELLED) {
            return;
        }
        run.markDone(previewUrl, summary);
        appendEvent(taskId, "COMPLETED", TaskStatus.DONE, summary);
    }

    @Transactional
    public void markFailed(String taskId, String error) {
        markFailed(taskId, error, null, null);
    }

    @Transactional
    public void markFailed(String taskId, String error, String failureLog, String suggestedFix) {
        AgentRunEntity run = requireRun(taskId);
        if (TaskStatus.valueOf(run.getStatus()) == TaskStatus.CANCELLED) {
            return;
        }
        run.markFailed(error, failureLog, suggestedFix);
        appendEvent(taskId, "FAILED", TaskStatus.FAILED, error);
    }

    /**
     * Track Z (#56) §5.2 ordering contract: callers must invoke this only after the CODE step's
     * diff has already been recorded ({@code ChangeService.record}) and the preview branch has
     * already been pushed to GitHub — this method is the state-transition step of the gate
     * sequence, not a place to trigger those side effects. {@code message} is logged on the
     * {@code agent_run_events} audit trail (mirroring every other {@code markX} method here); it
     * intentionally does not touch the entity's {@code summary} (see
     * {@link AgentRunEntity#waitForResultApproval()} javadoc for why).
     * <p>
     * Review follow-up (BLOCKING-2): guarded with the same {@code if (CANCELLED) return;} pattern
     * already used by {@link #markDone}, {@link #markFailed}, and {@link #markWaitingInput} — this
     * method was the one gap in that convention. Without it, a task cancelled (e.g. via
     * {@code DELETE /tasks/{id}}) while the gate's slow preview-branch push was still in flight
     * would get silently revived from CANCELLED back into WAITING_RESULT_APPROVAL the moment the
     * gate's push finally completed, because {@link AgentRunEntity#waitForResultApproval()} used
     * to transition unconditionally. {@link AgentRunEntity#waitForResultApproval()} now also
     * guards against this directly (defense in depth for any future caller that bypasses
     * {@code TaskStore}), so this check is technically redundant with the entity's own guard —
     * kept anyway so the early {@code return} here also skips appending a misleading
     * "WAITING_RESULT_APPROVAL" audit event for a transition that never actually happened.
     */
    @Transactional
    public void markWaitingResultApproval(String taskId, String message) {
        AgentRunEntity run = requireRun(taskId);
        if (TaskStatus.valueOf(run.getStatus()) == TaskStatus.CANCELLED) {
            return;
        }
        run.waitForResultApproval();
        appendEvent(taskId, "WAITING_RESULT_APPROVAL", TaskStatus.WAITING_RESULT_APPROVAL, message);
    }

    /**
     * Review follow-up (BLOCKING-3): locks the task row ({@code PESSIMISTIC_WRITE}, held for the
     * rest of the caller's transaction) and verifies it is still WAITING_RESULT_APPROVAL —
     * without performing the QUEUED transition itself (that remains {@link
     * #resumeAfterResultApproval}'s job). Callers (the RESULT branch of {@code
     * ApprovalCommandService.approve}) must call this <em>before</em> {@code
     * ResultApprovalService#reflect()}'s irreversible GitHub merge, so a precondition failure
     * (e.g. the task raced to CANCELLED via a concurrent {@code DELETE /tasks/{id}}) aborts with
     * zero external side effects. Previously this same check only ran (via {@link
     * #resumeAfterResultApproval}) <em>after</em> {@code reflect()} had already merged — a failure
     * there rolled back the DB but could not undo the GitHub merge that had already happened.
     * <p>
     * The lock acquired here is what makes the later {@link #resumeAfterResultApproval} call
     * (same transaction, same Hibernate persistence context — no second row fetch) safe to assume
     * will still observe WAITING_RESULT_APPROVAL and therefore succeed.
     *
     * @throws IllegalStateException (-&gt; 409, E-RA-03) if the task is missing or not currently
     *         WAITING_RESULT_APPROVAL.
     */
    @Transactional
    public void requireWaitingResultApproval(String taskId) {
        AgentRunEntity run = runRepository.findByTaskIdForUpdate(taskId)
                .orElseThrow(() -> new IllegalStateException(
                        "결과 승인 대기 상태가 아닌 Agent task입니다. taskId=" + taskId));
        if (TaskStatus.valueOf(run.getStatus()) != TaskStatus.WAITING_RESULT_APPROVAL) {
            throw new IllegalStateException(
                    "결과 승인 대기 상태가 아닌 Agent task입니다. taskId=" + taskId);
        }
    }

    /**
     * Requeues a task past its RESULT approval (design D3) — returns {@code false} (no event
     * appended) instead of throwing when the task is not currently WAITING_RESULT_APPROVAL, so
     * {@code AgentOrchestrator.resumeAfterResult} can turn that into a clean 409 (E-RA-03) rather
     * than a raw "task not found"-style error.
     */
    @Transactional
    public boolean resumeAfterResultApproval(String taskId) {
        return resumePastResultGate(taskId, "RESULT_APPROVED", "결과 승인이 완료되어 남은 작업을 재개합니다.");
    }

    /**
     * 게이트에서 <em>거절</em>했지만 태스크는 그대로 진행해야 하는 경로 — 현재는 REPOSITORY_BINDING
     * 거절 하나뿐이다. RESULT 거절과 달리 태스크가 취소되지 않으므로
     * ({@code ApprovalCommandService.reject}의 주석 참고) 상태 전이는 승인과 완전히 같고, 이벤트만
     * 갈라진다. 같은 전이라고 {@link #resumeAfterResultApproval}을 재사용하면 사용자가 거절한
     * 시점에 이벤트 스트림에 {@code RESULT_APPROVED}("결과 승인이 완료되어...")가 찍힌다.
     *
     * @param message 이벤트에 실릴 문구. {@link #markWaitingResultApproval}과 같이 호출자가 넘긴다 —
     *                무엇을 거절했는지는 승인 타입을 아는 approval 레이어만 정확히 말할 수 있다.
     */
    @Transactional
    public boolean resumeAfterResultDecline(String taskId, String message) {
        return resumePastResultGate(taskId, "RESULT_DECLINED", message);
    }

    private boolean resumePastResultGate(String taskId, String eventType, String message) {
        AgentRunEntity run = requireRun(taskId);
        if (!run.resumeAfterResultApproval()) {
            return false;
        }
        appendEvent(taskId, eventType, TaskStatus.QUEUED, message);
        signalWorkQueued();
        return true;
    }

    @Transactional
    public void markWaitingInput(String taskId, String question) {
        markWaitingInput(taskId, question, null);
    }

    /** 구조화 되묻기(CLARIFY)면 clarification 을 함께 싣는다 — FE 가 컨트롤을 렌더하도록. 단순 텍스트면 null. */
    @Transactional
    public void markWaitingInput(String taskId, String question, ClarificationRequest clarification) {
        AgentRunEntity run = requireRun(taskId);
        if (TaskStatus.valueOf(run.getStatus()) == TaskStatus.CANCELLED) {
            return;
        }
        run.waitForInput(question, clarification == null ? null : writeClarification(clarification));
        appendEvent(taskId, "WAITING_INPUT", TaskStatus.WAITING_INPUT, question);
    }

    /**
     * 스펙 되묻기 답을 반영해 재-decide 한 새 플랜으로 교체하고 처음부터 재실행하도록 재큐한다.
     * CLARIFY 스텝이 답을 소비한 뒤 실행기가 부른다 — 이후 워커가 새 플랜(스택 일관)을 처음부터 돌린다.
     */
    @Transactional
    public void replacePlanAndRequeue(String taskId, AgentPlan newPlan) {
        AgentRunEntity run = requireRun(taskId);
        if (TaskStatus.valueOf(run.getStatus()) == TaskStatus.CANCELLED) {
            return;
        }
        run.replacePlan(writePlan(newPlan));
        appendEvent(taskId, "REPLANNED", TaskStatus.QUEUED, "되묻기 답을 반영해 재계획했습니다.");
        signalWorkQueued();
    }

    /**
     * 이 태스크가 워커가 집을 수 있는 상태가 됐다고 알린다(#340 5-1).
     *
     * <p>{@code WorkerPollGate} 가 커밋 뒤에 받아 백오프를 즉시 푼다. 이 신호가 없으면, 유휴가
     * 길어져 폴링 간격이 상한까지 늘어난 상태에서 사용자가 메시지를 보냈을 때 그 상한만큼
     * 기다리게 된다 — 명백한 UX 회귀다. 신호가 있으면 백오프 값과 무관하게 다음 틱(≤1초)에
     * 집힌다.</p>
     */
    private void signalWorkQueued() {
        eventPublisher.publishEvent(new WorkQueuedEvent(WorkQueue.AGENT_RUN));
    }

    private String writeClarification(ClarificationRequest clarification) {
        try {
            return objectMapper.writeValueAsString(clarification);
        } catch (Exception e) {
            throw new IllegalStateException("clarification 직렬화 실패", e);
        }
    }

    @Transactional
    public boolean supplyInput(String taskId, Long ownerUserId, String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        AgentRunEntity run = runRepository.findByTaskIdAndOwnerUserId(taskId, ownerUserId)
                .orElse(null);
        if (run == null || TaskStatus.valueOf(run.getStatus()) != TaskStatus.WAITING_INPUT) {
            return false;
        }
        run.supplyInput(value.trim());
        appendEvent(taskId, "INPUT_RECEIVED", TaskStatus.QUEUED, "사용자 입력을 받아 task를 다시 대기열에 넣었습니다.");
        signalWorkQueued();
        return true;
    }

    @Transactional
    public Optional<String> consumeInput(String taskId) {
        AgentRunEntity run = requireRun(taskId);
        return Optional.ofNullable(run.consumeInput())
                .filter(value -> !value.isBlank());
    }

    /**
     * ADR-Y1 §2.2: upgraded from an unlocked {@code findByTaskIdAndOwnerUserId} read to the same
     * locking {@code findByTaskIdForUpdate} query {@link #lockTask} uses — this IS the cancel
     * path's task-row-lock acquisition (LO-1's "① task행" for the cancel/reject cascade). Before
     * this change, the task row's effective lock only materialized implicitly at Hibernate's dirty-
     * checking flush (commit time), whose ordering relative to a concurrent approve()'s explicit
     * lock was undefined; an explicit {@code FOR UPDATE} here makes the ordering deterministic
     * instead of dependent on flush timing. Ownership is still checked afterward inside {@link
     * AgentRunEntity#cancel(Long)} — a wrong-owner attempt now briefly takes and releases the row
     * lock with no effect, an acceptable trade for a single shared entry point.
     */
    @Transactional
    public boolean cancel(String taskId, Long ownerUserId) {
        AgentRunEntity run = runRepository.findByTaskIdForUpdate(taskId).orElse(null);
        if (run == null || !run.cancel(ownerUserId)) {
            return false;
        }
        appendEvent(taskId, "CANCELLED", TaskStatus.CANCELLED, "사용자가 Agent task를 취소했습니다.");
        return true;
    }

    private static final List<String> WORKING_STATUSES = List.of(
            TaskStatus.PENDING.name(),
            TaskStatus.QUEUED.name(),
            TaskStatus.RETRY_WAIT.name(),
            TaskStatus.RUNNING.name()
    );

    /**
     * 기계가 일하고 있는 런 수 — 사용자별 동시 런 상한(#509)의 셈이다. 승인·되묻기를 기다리는 런은 스레드를 쓰지 않아
     * 세지 않는다.
     *
     * <p>새 트랜잭션에서 센다. 호출자는 사용자 행을 잠근 뒤 이것을 부르는데, MySQL REPEATABLE READ 에서 평범한
     * SELECT 는 그 트랜잭션의 첫 읽기 시점 스냅샷을 본다. 채팅 전송은 잠금 전에 대화를 이미 읽으므로, 같은 트랜잭션
     * 안에서 세면 앞서 잠금을 쥐고 커밋한 요청의 런이 안 보여 둘 다 통과한다. 새 트랜잭션은 잠금을 얻은 뒤에
     * 시작하므로 앞선 커밋을 본다. 잠금 읽기(FOR SHARE)로 세지 않는 이유는 {@code ActiveRunLimit} 에 있다.</p>
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public long countWorkingRuns(Long ownerUserId) {
        return runRepository.countByOwnerUserIdAndStatusIn(ownerUserId, WORKING_STATUSES);
    }

    @Transactional(readOnly = true)
    public boolean isCancelled(String taskId) {
        AgentTask task = get(taskId);
        return task != null && task.status() == TaskStatus.CANCELLED;
    }

    @Transactional(readOnly = true)
    public AgentTaskFailure getFailure(String taskId, Long ownerUserId) {
        return runRepository.findByTaskIdAndOwnerUserId(taskId, ownerUserId)
                .map(run -> new AgentTaskFailure(
                        run.getFailureLog(),
                        run.getSuggestedFix(),
                        run.getAttempt(),
                        run.getMaxAttempts()
                ))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<AgentTaskEvent> getEvents(String taskId, Long ownerUserId, Long afterEventId) {
        if (runRepository.findByTaskIdAndOwnerUserId(taskId, ownerUserId).isEmpty()) {
            return List.of();
        }
        return eventRepository
                .findByTaskIdAndIdGreaterThanOrderByIdAsc(taskId, afterEventId == null ? 0L : afterEventId)
                .stream()
                .map(AgentRunEventEntity::toResult)
                .toList();
    }

    private AgentRunEntity requireRun(String taskId) {
        return runRepository.findById(taskId)
                .orElseThrow(() -> new IllegalStateException("Agent task를 찾을 수 없습니다. taskId=" + taskId));
    }

    private void appendEvent(String taskId, String type, TaskStatus status, String message) {
        eventRepository.save(new AgentRunEventEntity(taskId, type, status, message));
        signalEventAppended(taskId);
    }

    // 열려 있는 SSE 스트림을 깨운다(#339 4-2). 커밋된 뒤에 전달되므로(AFTER_COMMIT) 스트림이
    // 깨어났을 때는 이 행이 이미 보인다.
    private void signalEventAppended(String taskId) {
        eventPublisher.publishEvent(new AgentEventAppendedEvent(taskId));
    }

    /**
     * 스텝의 시작·완료를 이벤트로 남긴다. 태스크 상태는 건드리지 않는다 — 이건 진행 표시용이지
     * 상태 전이가 아니다.
     *
     * <p>여태 이벤트는 태스크 생명주기(CREATED/QUEUED/STARTED/COMPLETED)뿐이라, 코드 생성처럼
     * 몇 분 걸리는 스텝이 도는 동안 화면에 아무 변화가 없었다. 사용자는 진행 중인지 멈춘 건지
     * 오류인지 구분할 수 없다.</p>
     *
     * <p>이벤트 적재는 실패해도 작업을 멈추지 않는다. 진행 표시가 안 보이는 것과 작업이 죽는 것은
     * 무게가 다르다.</p>
     */
    @Transactional
    public void appendStepEvent(String taskId,
                                String type,
                                TaskStatus status,
                                String message,
                                int stepIndex,
                                int stepTotal,
                                String agentType) {
        try {
            eventRepository.save(new AgentRunEventEntity(
                    taskId, type, status, message, stepIndex, stepTotal, agentType));
            signalEventAppended(taskId);
        } catch (RuntimeException e) {
            log.warn("스텝 진행 이벤트 적재 실패(작업은 계속): taskId={} type={} step={}/{}",
                    taskId, type, stepIndex, stepTotal, e);
        }
    }

    /**
     * 코딩 에이전트가 도는 동안 한 일 한 줄(#600). 태스크 상태는 건드리지 않고, 가장 최근 단계 이벤트의 단계 정보를
     * 그대로 달아 화면의 단계 막대·아이콘이 지금 단계에 머물게 한다.
     *
     * <p>{@link #appendStepEvent} 처럼 실패해도 작업을 멈추지 않는다. 컨테이너 출력 스레드에서 불린다.</p>
     */
    @Transactional
    public void appendActivityEvent(String taskId, String type, String message) {
        try {
            AgentRunEventEntity step = eventRepository.findFirstByTaskIdAndStepIndexIsNotNullOrderByIdDesc(taskId).orElse(null);
            eventRepository.save(new AgentRunEventEntity(taskId, type, TaskStatus.RUNNING, message,
                    step == null ? null : step.getStepIndex(),
                    step == null ? null : step.getStepTotal(),
                    step == null ? null : step.getAgentType()));
            signalEventAppended(taskId);
        } catch (RuntimeException e) {
            log.warn("코딩 에이전트 진행 이벤트 적재 실패(작업은 계속): taskId={} type={}", taskId, type, e);
        }
    }

    private String writePlan(AgentPlan plan) {
        try {
            return objectMapper.writeValueAsString(plan);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Agent plan을 저장하지 못했습니다.", exception);
        }
    }

    private AgentPlan readPlan(String json) {
        try {
            return objectMapper.readValue(json, AgentPlan.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("저장된 Agent plan을 읽지 못했습니다.", exception);
        }
    }
}
