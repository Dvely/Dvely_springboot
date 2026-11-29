package com.example.dvely.agent.application.orchestrator;

import com.example.dvely.chat.domain.value.ChatMessageKind;
import java.time.Duration;
import com.example.dvely.agent.application.dto.AgentPlan;
import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.application.dto.AgentSubmission;
import com.example.dvely.agent.application.dto.AgentTask;
import com.example.dvely.agent.application.dto.TaskStatus;
import com.example.dvely.agent.application.service.AgentMessageService;
import com.example.dvely.agent.domain.value.AgentType;
import com.example.dvely.agent.domain.value.InfraOperation;
import com.example.dvely.agent.infrastructure.store.InputWaitStore;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import com.example.dvely.approval.domain.model.Approval;
import com.example.dvely.approval.domain.repository.ApprovalRepository;
import com.example.dvely.approval.domain.value.ApprovalStatus;
import com.example.dvely.approval.domain.value.ApprovalType;
import com.example.dvely.approval.domain.value.ApprovalTypeLabel;
import com.example.dvely.chat.domain.model.Conversation;
import com.example.dvely.chat.domain.repository.ConversationRepository;
import com.example.dvely.common.exception.NotFoundException;
import com.example.dvely.project.domain.model.ProjectApprovalPolicy;
import com.example.dvely.project.domain.repository.ProjectApprovalPolicyRepository;
import com.example.dvely.project.domain.repository.ProjectRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class AgentOrchestrator {

    private static final String APPROVAL_HEADLINE = "작업 계획을 만들었습니다. 승인 후 실행합니다.";

    private final TaskStore              taskStore;
    private final ProjectRepository      projectRepository;
    private final ConversationRepository conversationRepository;
    private final ProjectApprovalPolicyRepository policyRepository;
    private final ApprovalRepository approvalRepository;
    private final AgentMessageService agentMessageService;
    private final InputWaitStore     inputWaitStore;
    private final ActiveRunLimit     activeRunLimit;

    /**
     * 계획이 이미 있는 동기 제출 경로(AgentFacade·DomainBindingSubmissionService). PENDING 태스크를
     * 만들고 곧바로 계획을 확정한다 — 한 트랜잭션 안에서 생성→확정이 끝난다.
     *
     * <p>메시지 발화 경로(ChatCommandService)는 이 메서드를 쓰지 않는다. 거기서는 Decision(LLM
     * 호출)이 오래 걸려 요청 스레드를 붙들면 안 되므로, {@link #createPending} 로 taskId 만 먼저
     * 받아 응답하고, 백그라운드에서 Decision 후 {@link #submitDecided} 로 확정한다.</p>
     */
    @Transactional
    public AgentSubmission submit(AgentPlan plan, Long userId, Long conversationId) {
        Long projectId = resolveProjectId(userId, plan.projectId(), conversationId);
        String taskId = newTaskId();
        savePendingTask(taskId, userId, projectId, conversationId);
        return finalizeSubmission(taskId, plan, projectId, userId, conversationId);
    }

    /**
     * taskId 만 즉시 발급하는 절반 — PENDING 태스크(계획 없음)를 만들고 반환한다. 아직 무엇을 할지
     * 모르는 상태이므로 계획·승인·큐잉은 하지 않는다. 짝인 {@link #submitDecided} 가 Decision 후에,
     * 실패하면 {@link #markDecisionFailed} 가 이 태스크를 닫는다 — 둘 중 하나는 반드시 불려서
     * PENDING 이 영구히 남지 않아야 한다(호출부의 책임).
     *
     * <p>projectId 는 {@code submit} 과 똑같이 대화로부터 해석·검증한다({@code requestedProjectId}
     * 는 아직 계획이 없어 null). 그래서 나중 {@link #submitDecided} 가 계획의 projectId 로 다시
     * 해석해도 같은 값이 나온다.</p>
     */
    @Transactional
    public String createPending(Long userId, Long conversationId) {
        Long projectId = resolveProjectId(userId, null, conversationId);
        String taskId = newTaskId();
        savePendingTask(taskId, userId, projectId, conversationId);
        return taskId;
    }

    /**
     * {@link #createPending} 로 만든 PENDING 태스크에 계획을 실어 확정한다(계획 저장 → 승인 생성 →
     * 큐잉 또는 승인 대기). {@code submit} 의 뒷부분과 완전히 같은 로직을 공유한다.
     */
    @Transactional
    public AgentSubmission submitDecided(String taskId, AgentPlan plan, Long userId, Long conversationId) {
        Long projectId = resolveProjectId(userId, plan.projectId(), conversationId);
        return finalizeSubmission(taskId, plan, projectId, userId, conversationId);
    }

    /**
     * 비동기 Decision 이 실패했을 때 {@link #createPending} 로 열어둔 PENDING 태스크를 닫는다.
     * FAILED 로 전이시켜(SSE 로 FE 가 즉시 인지) 태스크가 계획 없이 PENDING 으로 고착되지 않게 하고,
     * 동기 경로가 그랬듯 대화에도 안내를 남긴다. 이 태스크의 Decision 은 소유자가 하나뿐이라
     * (createPending 한 건당 decideAndSubmit 한 건) 여기서 경합·이중 전이는 없다.
     */
    @Transactional
    public void markDecisionFailed(String taskId, Long conversationId, String error) {
        taskStore.markFailed(taskId, error);
        agentMessageService.appendAssistant(conversationId, "요청을 분석하지 못했습니다: " + error,
                ChatMessageKind.TASK_FAILED, taskId);
    }

    private AgentSubmission finalizeSubmission(String taskId,
                                               AgentPlan plan,
                                               Long projectId,
                                               Long userId,
                                               Long conversationId) {
        AgentPlan normalizedPlan = new AgentPlan(plan.steps(), plan.reasoning(), plan.aiProvider(), projectId);
        taskStore.savePlan(taskId, normalizedPlan);

        List<Approval> approvals = createRequiredApprovals(normalizedPlan, taskId, userId, conversationId);
        if (approvals.isEmpty()) {
            agentMessageService.appendAssistant(conversationId, "승인 정책에 따라 작업을 시작합니다.",
                    ChatMessageKind.TASK_PROGRESS, taskId);
            taskStore.enqueue(taskId);
            return new AgentSubmission(taskId, TaskStatus.QUEUED, List.of());
        }

        taskStore.markWaitingApproval(taskId, buildApprovalSummary(approvals));
        agentMessageService.appendAssistant(conversationId, buildApprovalChatMessage(approvals),
                ChatMessageKind.APPROVAL_REQUESTED, taskId);
        return new AgentSubmission(
                taskId,
                TaskStatus.WAITING_APPROVAL,
                approvals.stream().map(Approval::getId).toList()
        );
    }

    private void savePendingTask(String taskId, Long userId, Long projectId, Long conversationId) {
        // 새 런이 생기는 곳은 여기 하나다(submit·createPending). 상한을 넘으면 429 로 돌려보낸다(#509).
        activeRunLimit.check(userId);
        taskStore.save(new AgentTask(
                taskId,
                userId,
                projectId,
                conversationId,
                TaskStatus.PENDING,
                null,
                null,
                null,
                null,
                Instant.now()
        ));
    }

    private String newTaskId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /**
     * ADR-Y1 §1 step⑥-plan guard (#55): callers only ever reach this once every plan approval for
     * the task has already been observed APPROVED under the task lock (ApprovalCommandService's
     * locking read) or via the sweep's equivalent re-verification — so at this point the task's
     * status is authoritative, not a race: no concurrent decision-maker for this taskId can be
     * mutating it (the task lock the caller already holds serializes them out). Any status other
     * than WAITING_APPROVAL or FAILED reaching here is therefore a caller/state-machine bug, not a
     * timing window, and surfaces as 409 rather than silently transitioning an unexpected state.
     */
    public void executeApproved(String taskId) {
        AgentTask task = taskStore.get(taskId);
        AgentPlan plan = taskStore.getPlan(taskId);
        if (task == null || plan == null) {
            throw new IllegalStateException("실행할 Agent task를 찾을 수 없습니다. taskId=" + taskId);
        }
        if (task.status() != TaskStatus.WAITING_APPROVAL && task.status() != TaskStatus.FAILED) {
            throw new IllegalStateException(
                    "승인 완료 처리를 진행할 수 없는 상태입니다. taskId=" + taskId + " status=" + task.status());
        }
        // 승인 대기·실패는 동시 런 상한(#509)이 세지 않는 상태라, 여기서 실행으로 올리면 런이 하나 는다. 넘으면 429 로
        // 승인 전체가 롤백돼 승인은 PENDING 으로 남는다(사용자가 나중에 다시 누르면 된다). 호출부(approve)는 태스크 행을
        // 이미 잠갔고 이 뒤에 토큰 갱신(사용자 행을 별도 트랜잭션에서 잠금)을 부르지 않는다.
        activeRunLimit.check(task.ownerUserId());
        if (task.status() == TaskStatus.FAILED) {
            if (!taskStore.retry(taskId, task.ownerUserId())) {
                throw new IllegalStateException("재시도할 수 없는 Agent task입니다. taskId=" + taskId);
            }
            return;
        }
        taskStore.enqueue(taskId);
    }

    /**
     * Resumes a task past its RESULT approval (design D3/§4.2) — deliberately a separate method
     * from {@link #executeApproved}, not a reuse of it: {@code executeApproved} has a
     * FAILED-then-retry branch (build-failure recovery) that has nothing to do with this "resume
     * a still-in-progress task's remaining steps" case, and its "every approval decided" chat
     * message would be wrong here (RESULT approvals never join the plan-approval
     * {@code allApproved} vote — see {@code ApprovalCommandService}'s RESULT branch). Throws
     * (-> 409, E-RA-03) instead of silently no-op'ing so a racing duplicate approve — or an
     * approve arriving after the task was independently cancelled — surfaces as a conflict rather
     * than pretending to have resumed something that no longer needs resuming.
     */
    public void resumeAfterResult(String taskId) {
        if (!taskStore.resumeAfterResultApproval(taskId)) {
            throw new IllegalStateException(
                    "결과 승인 대기 상태가 아닌 Agent task입니다. taskId=" + taskId);
        }
    }

    /**
     * {@link #resumeAfterResult}와 상태 전이는 같고 이벤트만 다른 거절 경로 — 게이트를 거절했는데도
     * 태스크는 계속 진행하는 REPOSITORY_BINDING 거절 전용이다. RESULT 거절은 여기가 아니라
     * {@link #reject}로 가서 태스크째 취소된다.
     */
    public void declineAfterResult(String taskId, String message) {
        if (!taskStore.resumeAfterResultDecline(taskId, message)) {
            throw new IllegalStateException(
                    "결과 승인 대기 상태가 아닌 Agent task입니다. taskId=" + taskId);
        }
    }

    /**
     * Review follow-up (BLOCKING-3): the "may this RESULT approval still proceed" half of
     * resuming a task past its result-approval gate, split out from {@link #resumeAfterResult} so
     * {@code ApprovalCommandService} can call this <em>before</em> {@code
     * ResultApprovalService#reflect()}'s irreversible GitHub merge, and only call {@link
     * #resumeAfterResult} itself after that merge has already succeeded. See {@code
     * TaskStore#requireWaitingResultApproval} for the row-locking contract that makes the later
     * {@link #resumeAfterResult} call safe to assume will not fail on this same guard.
     */
    public void verifyResumableAfterResult(String taskId) {
        taskStore.requireWaitingResultApproval(taskId);
    }

    /**
     * Y6-a (#55): now shares {@link #cancelTaskCascade} with user cancel — a rejected task's
     * sibling PENDING approvals are cancelled too, closing audit G6's asymmetry (previously reject
     * left them PENDING while cancel already cancelled them). See {@link #cancelTaskCascade}'s
     * javadoc for the invariant this establishes.
     */
    public void reject(String taskId, Long ownerUserId) {
        if (!cancelTaskCascade(taskId, ownerUserId)) {
            throw new IllegalStateException("거절할 Agent task를 찾을 수 없습니다. taskId=" + taskId);
        }
    }

    /**
     * 사용자가 직접 취소한 경우. 취소 사실을 대화에 남긴다 — 화면에서는 방금 누른 행동이라
     * 자명하지만, 나중에 대화를 다시 열었을 때 "여기서 멈췄다"가 남아 있어야 이력이 읽힌다.
     *
     * 안내문은 {@link #cancelTaskCascade} 가 아니라 여기서 남긴다. 그 캐스케이드는 승인 거절도
     * 공유하는데, 거절은 ApprovalCommandService 가 이미 자기 문구를 남기므로 거기에 넣으면 두
     * 번 나온다.
     */
    @Transactional
    public boolean cancel(String taskId, Long ownerUserId) {
        AgentTask task = taskStore.getOwned(taskId, ownerUserId);
        if (!cancelTaskCascade(taskId, ownerUserId)) {
            return false;
        }
        agentMessageService.appendAssistant(
                task == null ? null : task.conversationId(),
                "작업을 취소했습니다.",
                ChatMessageKind.TASK_CANCELLED,
                taskId
        );
        return true;
    }

    /**
     * Y6-a (#55): shared by user cancel ({@code DELETE /tasks/{id}}) and approval reject — both
     * must leave the task CANCELLED with every sibling PENDING approval also CANCELLED. This
     * establishes the invariant "task 터미널 ⇒ PENDING 승인 없음": a sibling approve arriving after
     * either path now 409s on {@code Approval#decide}'s own PENDING guard instead of leaving a
     * decided-but-orphaned APPROVED record on an already-terminal task (closes audit G6), and it is
     * what lets ADR-Y2's sweep condition ("every approval APPROVED") stay a simple predicate with no
     * extra "and no terminal-task leftovers" special case.
     * <p>
     * Review follow-up (BLOCKING-1, y-hardening-review.md): the sibling scan below MUST be a
     * locking read ({@code findByTaskIdOrderByIdAscForUpdate}), not the plain {@code
     * findByTaskIdOrderByIdAsc} this used before — "the caller's transaction already holds the
     * task lock by the time this runs" is true but insufficient. Design §1's REPEATABLE READ rule
     * ("a transaction's first non-locking SELECT fixes the snapshot every later non-locking SELECT
     * in that transaction reuses") bites here specifically because {@code
     * ApprovalCommandService.reject()}'s very first statement is {@code routingFor()} (a plain
     * scalar read, step① of ADR-Y1) — which runs <em>before</em> {@code taskStore.lockTask}. That
     * fixes this transaction's snapshot before the task lock is even acquired, so a later plain
     * read here — even though it runs after the lock is held — can still observe a sibling
     * approval as stale PENDING when it was actually already committed APPROVED by a concurrent
     * approve() that finished and released the task lock in between. Unlike {@code
     * ApprovalEntity}, which carries no {@code @Version}, that stale read would silently overwrite
     * the sibling's real APPROVED decision with CANCELLED — no exception, no log, a genuine data
     * corruption via write-skew, exactly the class of bug ADR-Y1 exists to eliminate. A locking
     * read bypasses the snapshot and always observes the latest committed version, same as
     * approve()'s all-approved check (§1) and {@code recoverStuckApprovedTask}'s re-verification.
     * It never actually contends here either: this transaction is already the sole task-lock
     * holder, so there is no other writer to block on.
     * <p>
     * Approvals are visited in id-ascending order (LO-1, design §2.1).
     */
    private boolean cancelTaskCascade(String taskId, Long ownerUserId) {
        if (!taskStore.cancel(taskId, ownerUserId)) {
            return false;
        }
        approvalRepository.findByTaskIdOrderByIdAscForUpdate(taskId).stream()
                .filter(approval -> approval.getStatus() == ApprovalStatus.PENDING)
                .forEach(approval -> {
                    approval.cancel();
                    approvalRepository.save(approval);
                });
        return true;
    }

    /**
     * 이 태스크가 기다리는 PENDING 승인이 {@code REPOSITORY_BINDING} 인가 (#401).
     *
     * <p>스윕은 상태로 후보를 고르는데 {@code RepositoryBindingGate} 도 {@code RESULT} 와 같은
     * {@code WAITING_RESULT_APPROVAL} 을 쓴다({@code RepositoryBindingGate} 참조) — 상태만으로는
     * 둘을 가를 수 없어서 승인 타입을 봐야 한다.</p>
     *
     * <p>잠금 읽기를 쓰는 이유는 {@link #cancelTaskCascade} 와 같다. 호출자가 태스크 행을 이미
     * 잠갔더라도 비잠금 읽기는 이 트랜잭션이 먼저 고정한 스냅샷을 재사용하므로, 그 사이 커밋된
     * 결정을 놓칠 수 있다.</p>
     */
    private boolean isAwaitingRepositoryBinding(AgentTask task) {
        // WAITING_RESULT_APPROVAL 에서만 본다. 아래 마침 경로가 쓰는 전이가 그 상태를 요구하므로,
        // 다른 상태에서 이 분기를 타면 전이가 거절되고(false) 태스크가 매 스윕마다 같은 자리에서
        // 실패해 영구히 안 닫힌다. REPOSITORY_BINDING 승인은 RepositoryBindingGate 가
        // markWaitingResultApproval 과 함께 만들므로 실제로 다른 상태에 놓일 일은 없지만,
        // "없을 일"에 의존해 조용히 갇히는 경로를 만들지 않는다.
        if (task.status() != TaskStatus.WAITING_RESULT_APPROVAL) {
            return false;
        }
        return approvalRepository.findByTaskIdOrderByIdAscForUpdate(task.taskId()).stream()
                .filter(approval -> approval.getStatus() == ApprovalStatus.PENDING)
                .anyMatch(approval -> approval.getType() == ApprovalType.REPOSITORY_BINDING);
    }

    /**
     * 저장소 연결을 묻고 있던 태스크를 <b>취소하지 않고</b> 마친다 (#401).
     *
     * <p>{@code REPOSITORY_BINDING} 승인은 실행을 막는 게이트가 아니다. CODE 작업은 이미 성공했고
     * 그 결과를 저장소에 남길지만 묻는다. 그래서 {@code ApprovalCommandService} 의 거절 경로와
     * 프리뷰 만료 경로가 둘 다 {@link #declineAfterResult} 로 <b>작업을 마친다</b> — 그쪽 주석이
     * 이유를 적고 있다: "{@code cancelTaskCascade} 를 태우면 멀쩡히 끝난 작업이 {@code CANCELLED}
     * 로 뒤집힌다".</p>
     *
     * <p>스윕은 그 구분 없이 {@code cancelTaskCascade} 를 태우고 있었다. 같은 조건(프리뷰 회수)을
     * 사용자가 눌렀을 때와 스윕이 먼저 도달했을 때 다르게 처리하던 것이다.</p>
     *
     * <p>승인 카드는 닫는다. 열린 채 두면 누르면 실패하는 버튼이 남고, 그것을 없애는 것이
     * {@code LostPreviewApprovalSweeper}(#380) 의 본래 목적이다.</p>
     *
     * @return 정리했으면 {@code true}. 상태 전이가 거절되면 {@code false} — 그 사이 누군가 결정했다
     */
    private boolean finishTaskWithoutRepositoryBinding(String taskId, String resumeReason) {
        approvalRepository.findByTaskIdOrderByIdAscForUpdate(taskId).stream()
                .filter(approval -> approval.getStatus() == ApprovalStatus.PENDING)
                .forEach(approval -> {
                    approval.cancel();
                    approvalRepository.save(approval);
                });
        // 승인 경로와 같은 전이를 쓴다. resumeAfterResult 를 쓰면 승인하지 않았는데 스트림에
        // RESULT_APPROVED 가 찍힌다 — declineAfterResult 가 전이는 같고 이벤트만 다른 짝이다.
        return taskStore.resumeAfterResultDecline(taskId, resumeReason);
    }

    /**
     * ADR-Y2 (#55) — the sweep's actual lock-and-reverify step, invoked per candidate by {@code
     * StuckApprovalSweeper}. Uses the exact same lock order as the plan-approve path above (task
     * row first, then a *locking* read of every approval), so a still-in-flight approve() call for
     * the same task simply makes this call wait for the lock rather than race it; once acquired,
     * the status re-check below means a task the in-flight approve() already resolved is a correct,
     * silent no-op here — never a double transition.
     * <p>
     * Under ADR-Y1's lock hierarchy this stuck state can no longer newly occur, so any real
     * candidate reaching the transition below is itself a regression signal — logged at WARN
     * accordingly (design §4.3 "발동 자체가 이상 신호").
     */
    @Transactional
    public void recoverStuckApprovedTask(String taskId) {
        AgentTask task = taskStore.lockTask(taskId);
        if (task.status() != TaskStatus.WAITING_APPROVAL) {
            return; // a racing approve/reject/cancel already resolved it — no-op (design §4.3)
        }
        List<Approval> approvals = approvalRepository.findByTaskIdOrderByIdAscForUpdate(taskId);
        boolean allApproved = !approvals.isEmpty() && approvals.stream()
                .allMatch(approval -> approval.getStatus() == ApprovalStatus.APPROVED);
        if (!allApproved) {
            return; // normal in-progress wait — not every approval has been decided yet
        }
        taskStore.recoverStuckApproval(taskId);
        log.warn("[AgentOrchestrator] 고착된 승인 완료 태스크를 스윕으로 복구했습니다 — ADR-Y1 이후 이 로그의 발생은 "
                + "회귀 신호입니다. taskId={}", taskId);
        agentMessageService.appendAssistant(task.conversationId(), "지연된 승인 처리를 복구해 작업을 시작합니다.",
                ChatMessageKind.TASK_PROGRESS, taskId);
    }

    /**
     * 프리뷰가 이미 회수된 결과 승인 대기 태스크를 닫는다. {@code LostPreviewApprovalSweeper} 가
     * 후보마다 부른다.
     *
     * <p>승인 대상 작업물은 컨테이너 안에만 있다. 컨테이너가 사라지면 승인해도 반영할 것이 없는데,
     * 승인은 {@code PENDING} 으로 남아 카드가 계속 떠 있었다 — 사용자는 <b>누르면 실패하는 버튼</b>을
     * 보고 있었다(#380).</p>
     *
     * <p>{@link #abandonStaleApprovalTask} 와 같은 잠금 규율(태스크 행 잠금 → 상태 재검사)을 쓴다.
     * 다만 {@code WAITING_APPROVAL} 은 받지 않는다 — 계획 승인은 CODE 실행 전이라 프리뷰가 아예
     * 없고, 그것까지 이 경로로 들이면 모든 계획 승인이 즉시 취소된다.</p>
     *
     * <p>사유에 시간을 숫자로 적는 것은 의도다. "오래 방치되어" 는 사용자가 다음번에 대비할 수
     * 없지만 "6시간 동안" 은 할 수 있다. 값은 {@code preview.approval-hold} 에서 오므로 설정을
     * 바꿔도 문구가 어긋나지 않는다.</p>
     */
    @Transactional
    public boolean abandonApprovalTaskWithLostPreview(String taskId, Duration hold) {
        AgentTask task = taskStore.lockTask(taskId);
        if (task.status() != TaskStatus.WAITING_RESULT_APPROVAL) {
            return false; // 스캔과 잠금 사이에 누군가 결정했다 — 정상적인 no-op
        }
        // 저장소 연결을 묻고 있던 태스크는 취소하지 않는다 (#401). CODE 작업은 이미 성공했고,
        // 사용자가 직접 거절했을 때·승인했지만 프리뷰가 없을 때 둘 다 작업을 마치는 쪽으로 간다.
        if (isAwaitingRepositoryBinding(task)) {
            if (!finishTaskWithoutRepositoryBinding(
                    taskId, "프리뷰가 만료되어 저장소를 연결하지 못한 채 작업을 마칩니다.")) {
                return false;
            }
            log.info("[AgentOrchestrator] 프리뷰가 회수된 저장소 연결 대기 태스크를 마쳤습니다. taskId={}", taskId);
            agentMessageService.appendAssistant(
                    task.conversationId(),
                    describeHold(hold) + " 동안 결정이 없어 프리뷰가 정리되었고, 저장소를 연결하지 못한 채"
                            + " 이 작업을 마쳤습니다.\n"
                            + "같은 내용을 다시 요청하면 새로 만들어 연결할 수 있습니다.",
                    ChatMessageKind.TASK_CLOSED, // 태스크는 DONE 이다 — 취소 모양으로 그리지 않는다(#461)
                    taskId
            );
            return true;
        }
        if (!cancelTaskCascade(taskId, task.ownerUserId())) {
            return false;
        }
        log.info("[AgentOrchestrator] 프리뷰가 회수된 승인 대기 태스크를 정리했습니다. taskId={}", taskId);
        agentMessageService.appendAssistant(
                task.conversationId(),
                describeHold(hold) + " 동안 결정이 없어 프리뷰가 정리되었고, 이 작업을 종료했습니다.\n"
                        + "변경 내용은 남아 있지 않습니다. 필요하면 다시 요청해주세요.",
                ChatMessageKind.TASK_CANCELLED,
                taskId
        );
        return true;
    }

    /**
     * 같은 프로젝트의 다음 작업이 프리뷰를 이어 받아(저장소 없는 프로젝트) 이 작업이 묻던 저장소 연결이 갈 곳을 잃었을 때.
     *
     * <p>프리뷰는 사라진 것이 아니다 — 이 작업물 위에 다음 작업이 고치고 있고, 저장소 연결은 그 작업이 끝날 때 모두를
     * 담아 다시 묻는다. 그래서 "결정이 없어 정리되었다" 가 아니라 그대로 말하고 작업을 마친다.
     * {@link #abandonApprovalTaskWithLostPreview} 와 같은 잠금 규율이다.</p>
     *
     * @return 마쳤으면 true. 저장소 연결을 묻던 작업이 아니면 false — 부르는 쪽이 원래 정리로 넘어간다
     */
    @Transactional
    public boolean finishApprovalTaskHandedOver(String taskId) {
        AgentTask task = taskStore.lockTask(taskId);
        if (task.status() != TaskStatus.WAITING_RESULT_APPROVAL || !isAwaitingRepositoryBinding(task)) {
            return false;
        }
        if (!finishTaskWithoutRepositoryBinding(
                taskId, "다음 요청이 프리뷰를 이어 받아 저장소 연결은 그 작업에서 다시 묻습니다.")) {
            return false;
        }
        log.info("[AgentOrchestrator] 다음 작업이 프리뷰를 이어 받아 저장소 연결 대기를 마쳤습니다. taskId={}", taskId);
        agentMessageService.appendAssistant(
                task.conversationId(),
                "다음 요청이 이 프리뷰를 이어 받았습니다. 지금까지의 작업물은 그대로이고, "
                        + "저장소 연결은 그 작업이 끝날 때 다시 묻습니다.",
                ChatMessageKind.TASK_CLOSED,
                taskId
        );
        return true;
    }

    private String describeHold(Duration hold) {
        if (hold == null || hold.isZero() || hold.isNegative()) {
            return "한동안";
        }
        long hours = hold.toHours();
        return hours > 0 ? hours + "시간" : Math.max(1, hold.toMinutes()) + "분";
    }

    /**
     * 방치된 승인 대기 태스크를 닫는다. {@code AbandonedApprovalSweeper} 가 후보마다 부른다.
     *
     * {@link #recoverStuckApprovedTask} 와 같은 잠금 순서(태스크 행 → 승인 잠금 읽기)를 쓰므로,
     * 아직 진행 중인 approve/reject 는 이 호출을 경쟁시키는 대신 잠금에서 기다리게 만든다. 잠금을
     * 잡은 뒤의 상태 재검사가 "그 사이에 결정된 태스크"를 조용한 no-op 으로 만든다.
     *
     * 정리는 {@link #cancelTaskCascade} 를 그대로 쓴다. 사용자가 직접 취소했을 때와 같은 결과를
     * 남겨야 하고("task 터미널 ⇒ PENDING 승인 없음"), 그 불변식과 잠금 규율이 이미 거기 있다.
     * 소유자는 잠금 아래 읽은 태스크에서 가져오므로 스윕이 남의 태스크를 건드릴 수 없다.
     *
     * WAITING_RESULT_APPROVAL 도 대상이다. 그 태스크는 이미 코드를 만들고 프리뷰까지 띄운
     * 상태지만, 결정이 오지 않으면 프리뷰는 자체 TTL 로 만료되고 태스크만 영구히 남는다. 취소가
     * 되돌리는 것은 없다 — 이미 한 일은 그대로 두고 대기만 닫는다.
     */
    @Transactional
    public boolean abandonStaleApprovalTask(String taskId) {
        AgentTask task = taskStore.lockTask(taskId);
        if (task.status() != TaskStatus.WAITING_APPROVAL
                && task.status() != TaskStatus.WAITING_RESULT_APPROVAL) {
            return false; // 스캔과 잠금 사이에 누군가 결정했다 — 정상적인 no-op
        }
        // 프리뷰 회수 스윕과 같은 구분 (#401) — 저장소 연결 대기는 취소가 아니라 마침이다.
        if (isAwaitingRepositoryBinding(task)) {
            if (!finishTaskWithoutRepositoryBinding(
                    taskId, "저장소 연결이 결정되지 않아 연결하지 못한 채 작업을 마칩니다.")) {
                return false;
            }
            log.info("[AgentOrchestrator] 방치된 저장소 연결 대기 태스크를 마쳤습니다. taskId={}", taskId);
            agentMessageService.appendAssistant(
                    task.conversationId(),
                    "오랫동안 결정되지 않아 저장소를 연결하지 못한 채 이 작업을 마쳤습니다.\n"
                            + "나중에 연결하려면 프로젝트 설정에서 저장소를 연결하거나 배포를 요청해주세요.",
                    ChatMessageKind.TASK_CLOSED, // 태스크는 DONE 이다 — 취소 모양으로 그리지 않는다(#461)
                    taskId
            );
            return true;
        }
        if (!cancelTaskCascade(taskId, task.ownerUserId())) {
            return false;
        }
        log.info("[AgentOrchestrator] 결정되지 않은 채 방치된 승인 대기 태스크를 정리했습니다. taskId={} status={}",
                taskId, task.status());
        agentMessageService.appendAssistant(
                task.conversationId(),
                "오랫동안 결정되지 않아 이 작업을 종료했습니다. 필요하면 다시 요청해주세요.",
                ChatMessageKind.TASK_CANCELLED,
                taskId
        );
        return true;
    }

    /**
     * 시작되지 않은 채 방치된 PENDING 태스크를 닫는다. {@code StuckPendingSweeper} 가 후보마다 부른다.
     *
     * <p>{@code createPending} 으로 연 PENDING 은 원래 곧바로 뒤따르는 비동기 Decision 이 확정
     * (QUEUED/승인 대기)하거나 {@link #markDecisionFailed} 가 FAILED 로 닫는다. 그런데 그 사이에
     * 프로세스가 죽으면(배포 재기동 등) 태스크가 계획 없이 PENDING 으로 남고, 워커는 이 상태를 집지
     * 않으므로 스스로 빠져나올 길이 없다 — 이 메서드가 그 유일한 출구다.</p>
     *
     * <p>{@link #abandonStaleApprovalTask} 와 같은 잠금 규율(태스크 행 잠금 → 상태 재검사)을 쓴다.
     * grace 를 한 번의 Decision 최대 소요보다 넉넉히 잡으므로 살아 있는 Decision 과 경합하지 않지만,
     * 만에 하나 겹치더라도 잠금 아래 상태가 이미 PENDING 이 아니면(그 사이 Decision 이 확정/실패시킴)
     * 조용히 no-op 한다. PENDING 태스크는 아직 승인이 없으므로 취소 캐스케이드가 필요 없다.</p>
     */
    @Transactional
    public boolean failStalePendingTask(String taskId) {
        AgentTask task = taskStore.lockTask(taskId);
        if (task.status() != TaskStatus.PENDING) {
            return false; // 그 사이 Decision 이 확정/실패시켰다 — 정상적인 no-op
        }
        taskStore.markFailed(taskId, "요청 처리가 시작되지 않아 종료했습니다.");
        log.info("[AgentOrchestrator] 시작되지 않은 채 방치된 PENDING 태스크를 정리했습니다. taskId={}", taskId);
        agentMessageService.appendAssistant(
                task.conversationId(),
                "요청 처리가 시작되지 않아 이 작업을 종료했습니다. 다시 시도해주세요.",
                ChatMessageKind.TASK_CANCELLED,
                taskId
        );
        return true;
    }

    /**
     * Issue #64 fix: brought into ADR-Y1's task-bound-decision discipline (same lock hierarchy as
     * approve/reject/cancel/RESULT/sweep — see {@link TaskStore#lockTask} javadoc) so its
     * "no PENDING approval blocks retry" check and the retry action itself are now one atomic unit
     * under a single task-row mutex hold, instead of the pre-#64 TOCTOU: a non-locking check
     * ({@code findPendingApprovalId}) followed by {@code taskStore.retry(...)} in what was
     * effectively a second, unsynchronized decision — a PENDING approval could be decided (or the
     * task's status could change) in the gap between the two with nothing serializing against it.
     * <p>
     * Lock order is task row first (identical to every other task-bound decision), so this
     * introduces no new deadlock class — it actually removes one: pre-#64, two concurrent direct
     * {@code retry()} calls on the same task (e.g. a duplicate click) each ran {@code
     * taskStore.retry(...)}'s non-locking read-then-write with nothing serializing them, which
     * MySQL could only resolve by killing one transaction with a real deadlock
     * ({@code CannotAcquireLockException}) — a raw 500-class failure instead of a clean refusal.
     * See {@code OrchestrationConcurrencyIntegrationTest
     * #concurrentDirectRetryCallsOnTheSameFailedTaskNeverDeadlockAndOnlyOneEverSucceeds} for the
     * Red/Green proof (reliably deadlocks on the pre-#64 code, passes deterministically after this
     * fix) and {@code
     * #concurrentRetryAndApproveOfItsBlockingPendingApprovalNeverDoubleRetriesTheSameFailedTask}
     * for the retry-vs-approve interleaving (exactly one of {retry(), the FAILED-branch retry
     * inside approve()'s {@link #executeApproved}} ever performs the transition; the other
     * correctly refuses — never both, never neither). Both rely on the same fact: a concurrent
     * approve()/retry() on this taskId already takes the identical {@code taskStore.lockTask}
     * first, so every pair of task-bound decisions now simply serializes on this row instead of
     * racing.
     * <p>
     * Uses a *locking* read ({@code findByTaskIdOrderByIdAscForUpdate}), not the non-locking
     * {@link #findPendingApprovalId} the read-only {@code GET /tasks/{id}} "retryable" hint still
     * uses — under MySQL REPEATABLE READ a plain SELECT here could still observe a pre-lock
     * snapshot even after waiting for and acquiring the task lock (design §1, the same reasoning
     * {@code ApprovalCommandService.approve()}'s all-approved check and {@code cancelTaskCascade}'s
     * sibling scan already rely on). {@code taskStore.retry(...)} below then runs inside this same
     * transaction (default {@code REQUIRED} propagation — deliberately not {@code REQUIRES_NEW},
     * so it joins rather than opens a second transaction that would not benefit from the lock this
     * method just acquired) and performs its own fresh, non-locking status/attempt check — safe
     * here specifically because it is that non-locking read, not the locking approvals scan above,
     * that becomes this transaction's first non-locking read: it is taken while this transaction is
     * already the row's sole lock holder, so no concurrent writer can be racing it.
     */
    /**
     * 사용자가 실패한 런을 다시 돌릴 때(AgentController). {@link #retry} 와 같지만 동시 런 상한(#509)을 먼저 본다 —
     * FAILED 는 세지 않는 상태라, 재시도는 새 런을 만드는 것과 같은 효과다. 빌드 실패 자동 복구는 이미 돌던 런의
     * 연장이라 {@link #retry} 를 그대로 쓴다.
     *
     * <p>잠금 순서는 태스크 행 → 사용자 행이다. 다른 결정 경로가 태스크 행을 먼저 잡는 것과 같은 순서다. 어차피
     * 재시도할 수 없는 런(남의 것·FAILED 아님)은 상한을 보지 않고 {@link #retry} 의 거절(409)로 보낸다.</p>
     */
    @Transactional
    public boolean retryByOwner(String taskId, Long ownerUserId) {
        AgentTask task = taskStore.lockTask(taskId);
        if (task.status() == TaskStatus.FAILED && task.ownerUserId().equals(ownerUserId)) {
            activeRunLimit.check(ownerUserId);
        }
        return retry(taskId, ownerUserId);
    }

    @Transactional
    public boolean retry(String taskId, Long ownerUserId) {
        // ADR-Y1 lock order: task row first, before any approvals read (mirrors
        // approve/reject/cancel/sweep exactly — see class-level lock-hierarchy note above).
        taskStore.lockTask(taskId);
        boolean pendingApprovalBlocksRetry = approvalRepository.findByTaskIdOrderByIdAscForUpdate(taskId).stream()
                .anyMatch(approval -> approval.getStatus() == ApprovalStatus.PENDING);
        return !pendingApprovalBlocksRetry && taskStore.retry(taskId, ownerUserId);
    }

    /**
     * Read-only "is this task still blocked on an approval" hint (#57, QA report §5.6/H1/M3),
     * surfaced by {@code GET /tasks/{id}} to fold into {@code retryable} and expose
     * {@code pendingApprovalId} — before #57, {@code AgentTaskFailure.retryable()} computed
     * eligibility from {@code attempt < maxAttempts} alone, with no knowledge of a still-PENDING
     * approval such as {@code BuildFailureRecoveryService}'s "자동 수정 및 재build" CHANGE approval,
     * so a FAILED task could read {@code retryable:true} and still 409 on {@code /retry}.
     * <p>
     * Post-#64: {@link #retry} no longer calls this method — it needs a *locking* re-verification
     * under the task-row lock it now holds (see its javadoc), while this method is intentionally
     * non-locking (a plain {@code findByTaskIdOrderByIdAsc}) since it backs a read-only GET and
     * taking no lock is exactly right for a display hint that never blocks on contention. Both
     * still share the identical judgment — "any PENDING approval, any {@link
     * com.example.dvely.approval.domain.value.ApprovalType}, blocks retry" — so the two can never
     * silently drift apart on *what* counts as blocking, only on *how fresh* the read is
     * (non-locking snapshot here vs. always-latest-committed inside {@link #retry}'s transaction).
     * A narrow window where this hint reads stale (e.g. {@code retryable:true} for a moment after
     * a PENDING approval was just created) is an acceptable trade for a GET endpoint — the action
     * gate ({@link #retry}) is what actually enforces correctness, and it re-reads under lock
     * regardless of what this hint last said.
     * <p>
     * Returns the oldest (id-ascending, LO-1) PENDING approval's id when more than one exists, or
     * {@code null} when the task has no outstanding approval at all.
     */
    public Long findPendingApprovalId(String taskId) {
        return approvalRepository.findByTaskIdOrderByIdAsc(taskId).stream()
                .filter(approval -> approval.getStatus() == ApprovalStatus.PENDING)
                .map(Approval::getId)
                .findFirst()
                .orElse(null);
    }

    /**
     * Y6-b (#55): collects every required step's summary per {@link ApprovalType} instead of
     * keeping only the first (the old {@code putIfAbsent} silently dropped every later step's
     * summary — a plan with two CODE steps showed only the first one in its single CHANGE
     * approval, §16.7 information loss). Approval cardinality still stays one-per-type — see
     * {@link #mergeSummaries} javadoc for why step-per-approval is deliberately out of scope here.
     */
    private List<Approval> createRequiredApprovals(AgentPlan plan,
                                                   String taskId,
                                                   Long userId,
                                                   Long conversationId) {
        ProjectApprovalPolicy policy = resolvePolicy(plan.projectId());
        Map<ApprovalType, List<String>> summariesByType = new LinkedHashMap<>();
        for (AgentStep step : plan.steps()) {
            ApprovalType type = toApprovalType(step);
            if (type == null || !policy.requires(type)) {
                continue;
            }
            summariesByType.computeIfAbsent(type, key -> new ArrayList<>()).add(summarize(step));
        }

        List<Approval> approvals = new ArrayList<>();
        summariesByType.forEach((type, stepSummaries) -> approvals.add(approvalRepository.save(new Approval(
                userId,
                plan.projectId(),
                conversationId,
                taskId,
                type,
                mergeSummaries(stepSummaries)
        ))));
        return approvals;
    }

    /**
     * Merges every step's one-line summary for a single approval type into one numbered block
     * ("1) …\n2) …") — a single-step type stays exactly as it was before (no "1) " prefix added)
     * so this is behavior-preserving for the common case. Approval cardinality deliberately stays
     * one-per-type (design Y6-b): a step-per-approval model would ripple into the plan-approve
     * all-approved vote, build-failure recovery's dedupe lookup ({@code
     * BuildFailureRecoveryService#findPendingRecoveryApproval}), and the FE approval UI — out of
     * scope for a concurrency-hardening unit. Truncated to 480 (not the {@code approvals.summary
     * VARCHAR(500)} column's full 500) to always leave headroom for the "..." marker without ever
     * exceeding the column.
     */
    private String mergeSummaries(List<String> stepSummaries) {
        if (stepSummaries.size() == 1) {
            return truncateSummary(stepSummaries.get(0));
        }
        StringBuilder merged = new StringBuilder();
        for (int i = 0; i < stepSummaries.size(); i++) {
            if (i > 0) {
                merged.append('\n');
            }
            merged.append(i + 1).append(") ").append(stepSummaries.get(i));
        }
        return truncateSummary(merged.toString());
    }

    private String truncateSummary(String text) {
        int maxLength = 480;
        return text.length() <= maxLength ? text : text.substring(0, maxLength - 3) + "...";
    }

    private ProjectApprovalPolicy resolvePolicy(Long projectId) {
        if (projectId == null) {
            return new ProjectApprovalPolicy(null);
        }
        return policyRepository.findByProjectId(projectId)
                .orElseGet(() -> new ProjectApprovalPolicy(projectId));
    }

    /**
     * Takes the whole {@link AgentStep} (design D7), not just its {@link AgentType} — INFRA_OPERATE
     * is the first type whose approval requirement depends on a step parameter (the "operation"
     * catalog entry) rather than being fixed per type. An unparseable/missing operation and a
     * read-only or unsupported operation both resolve to {@code null} (no approval): the former
     * because there is nothing concrete to approve yet (InfraOpsAgentService will respond with
     * guidance instead), the latter per the catalog's own {@code approvalRequired()} contract.
     */
    private ApprovalType toApprovalType(AgentStep step) {
        return switch (step.agentType()) {
            case CODE -> ApprovalType.CHANGE;
            case DEPLOY -> ApprovalType.DEPLOYMENT;
            // 해제(operation=DELETE)는 별도 유형 — 되돌리기 어려운 삭제라 화면이 "연결"이라 오표시하지
            // 않게(#8). bind 는 그대로 DOMAIN_BINDING.
            case DOMAIN_BIND -> "DELETE".equalsIgnoreCase(step.parameters().getOrDefault("operation", ""))
                    ? ApprovalType.DOMAIN_UNBIND
                    : ApprovalType.DOMAIN_BINDING;
            case INFRA_OPERATE -> InfraOperation.parse(step.parameters().get("operation"))
                    .filter(InfraOperation::approvalRequired)
                    .map(op -> ApprovalType.INFRA_OPERATION)
                    .orElse(null);
            // 프리뷰 런타임 설정은 과금이 없고 되돌릴 수 있는 프로젝트 설정이라 승인 없이 즉시 적용한다.
            case RUNTIME_SETUP -> null;
            // BACKEND_DEPLOY 는 스텝 안에서 표준 승인(DATABASE_PROVISION·SERVER_PROVISION)을
            // 직접 만들므로 플랜 레벨 승인은 없다(RUNTIME_SETUP 과 동일).
            case BACKEND_DEPLOY -> null;
            case CHAT -> null;
            // CLARIFY 는 사용자에게 질문만 한다 — 실행할 액션이 없으니 플랜 레벨 승인도 없다.
            case CLARIFY -> null;
        };
    }

    /**
     * Truncated instruction text used as the Approval row's one-line summary. For INFRA_OPERATE
     * steps that carry a detected impact (BI-176/177), the catalog's marker(s) — e.g.
     * {@code "[서비스 영향] "} — are prepended so the impact is visible at the single point the user
     * sees before approving (design D7/§16.7), rather than only being known internally to the
     * approval-gating decision above. Truncation stays at 200 chars on the instruction itself (the
     * marker is added on top of that, well within the summary column's 500-char limit).
     */
    private String summarize(AgentStep step) {
        // userSummary 가 우선이다. instruction 은 하위 에이전트에게 주는 지시문이라 사람이 읽으라고
        // 쓴 글이 아니다 — 언어도 모델 마음대로여서, 승인 카드에 영어 지시문이 그대로 나갔다
        // (2026-09-07 dev 실측: "Deploy the existing single-page todo web application (projectId=44)
        // to production. … Do not modify the code — build and deploy the current project as-is").
        // 승인 카드는 사용자가 예/아니오를 누르는 자리라, 거기 있는 문장은 사용자를 위한 것이어야 한다.
        String instruction = step.parameters().getOrDefault("userSummary", "").trim();
        if (instruction.isEmpty()) {
            // 모델이 userSummary 를 빠뜨리면 지시문으로 되돌아간다. 어색해도 구체적인 편이,
            // "CODE 작업" 같은 뭉뚱그린 문구보다 승인 판단에 낫다.
            instruction = step.parameters().getOrDefault("instruction", "").trim();
        }
        if (instruction.isEmpty()) {
            instruction = step.agentType().name() + " 작업";
        }
        String truncated = instruction.length() <= 200 ? instruction : instruction.substring(0, 197) + "...";
        String markers = step.agentType() == AgentType.INFRA_OPERATE
                ? InfraOperation.parse(step.parameters().get("operation")).map(InfraOperation::impactMarkers).orElse("")
                : "";
        return markers + truncated;
    }

    /**
     * 태스크의 summary. 화면의 승인 카드와 나란히 놓이지 않으므로 지시문을 그대로 담는다 —
     * 태스크만 조회했을 때 무엇을 기다리는 중인지 알 수 있어야 한다.
     */
    /**
     * 태스크 요약이자 타임라인 줄. 타임라인은 이 글을 그대로 보이므로 승인 ID·원시 enum({@code [1695] CHANGE})
     * 대신 사람이 읽는 유형 이름을 쓴다 — 채팅 안내({@link #buildApprovalChatMessage})와 같은 이유(#457).
     * 승인 ID 는 태스크의 {@code pendingApprovalId}·승인 탭이 들고 있다.
     */
    private String buildApprovalSummary(List<Approval> approvals) {
        StringBuilder message = new StringBuilder(APPROVAL_HEADLINE);
        for (Approval approval : approvals) {
            message.append("\n- ")
                    .append(ApprovalTypeLabel.of(approval.getType()))
                    .append(": ")
                    .append(approval.getSummary());
        }
        return message.toString();
    }

    /**
     * 채팅에 남길 안내. 지시문은 담지 않는다.
     *
     * 바로 아래에 승인 카드가 붙고 그 카드가 같은 summary 를 그리므로, 여기까지 지시문을 실으면
     * 같은 내용이 두 번 보인다(사용자 요청 원문까지 치면 세 번이다). 지시문은 카드가 소유하고
     * 이 메시지는 "어떤 승인이 걸렸는지"만 기록한다 — 카드는 결정하면 사라지지만 이 줄은 대화
     * 이력으로 남는다.
     *
     * <p>유형은 사람이 읽는 이름으로 남긴다(#457). {@code - [48] CHANGE} 처럼 ID 와 원시 enum 을
     * 찍으면 카드·승인 탭이 숨겨 둔 내부 값이 채팅에서 다시 보인다. 승인 ID 는 승인 탭이 들고 있다.
     */
    private String buildApprovalChatMessage(List<Approval> approvals) {
        StringBuilder message = new StringBuilder(APPROVAL_HEADLINE);
        for (Approval approval : approvals) {
            message.append("\n- ").append(ApprovalTypeLabel.of(approval.getType()));
        }
        return message.toString();
    }

    /**
     * WAITING_INPUT 태스크에 사용자의 답을 넣고, <b>그 답을 대화에도 남긴다.</b>
     *
     * <p>남기지 않으면 대화에 질문만 있고 답이 없다. 되묻기 폼은 답한 순간 사라지도록 설계돼
     * 있으므로(이중 제출 방지), 답이 대화에 없으면 사용자가 무엇을 골랐는지 확인할 방법이 아예
     * 사라진다 — 새로고침하면 "할 일 앱을 어떤 프론트엔드 스택으로 만들까요?"만 남고 자기가 고른
     * Vanilla 는 어디에도 없다(2026-09-07 dev 실측, project 45). CLARIFY 뿐 아니라 배포 저장소
     * 이름·도메인 입력도 같은 엔드포인트를 쓰므로 셋 다 같은 증상이었다.</p>
     *
     * <p>역할을 USER 가 아니라 ASSISTANT 로 남기는 이유: {@code getUserIntentHistory} 가 USER 발화만
     * 골라 계획 수립에 넘기면서 <b>마지막 USER 발화를 "지금 처리할 요청"으로 표시</b>한다. 답을 USER
     * 로 남기면 "Vanilla (HTML/CSS/JS, 빌드 없음)" 이 요청 자리를 차지하고 정작 진짜 요청은
     * "이전 요청" 으로 밀려난다. 답은 요청이 아니라 요청에 딸린 값이므로, 대화에는 기록으로 남기고
     * 계획 입력에서는 빠지는 편이 맞다 — 재-decide 는 어차피 질문·답을 따로 실어 보낸다
     * ({@code AgentPlanExecutor#handleClarify}).</p>
     *
     * @return 태스크가 답을 받아들였으면 true. false 면 호출부가 404 로 응답한다
     */
    @Transactional
    public boolean supplyInput(String taskId, Long userId, Long conversationId, String value) {
        // 되묻기 대기는 동시 런 상한(#509)이 세지 않는 상태라, 답을 받으면 런이 하나 는다. 태스크 행 → 사용자 행 순서로
        // 잠근다(retryByOwner 와 같다). 남의 것·이미 답한 것은 상한을 보지 않고 아래 supply 가 false 로 돌려보낸다.
        AgentTask task = taskStore.get(taskId);
        if (task != null && userId.equals(task.ownerUserId())
                && taskStore.lockTask(taskId).status() == TaskStatus.WAITING_INPUT) {
            activeRunLimit.check(userId);
        }
        if (!inputWaitStore.supply(taskId, userId, value)) {
            return false;
        }
        agentMessageService.appendAssistant(conversationId, "답변을 반영해 작업을 이어갑니다: " + value.trim(),
                ChatMessageKind.CLARIFICATION_ANSWER, taskId);
        return true;
    }

    public Long resolveProjectId(Long userId, Long requestedProjectId, Long conversationId) {
        Long projectId = requestedProjectId;
        if (conversationId != null) {
            Conversation conversation = conversationRepository
                    .findByIdAndUserIdAndDeletedFalse(conversationId, userId)
                    .orElseThrow(() -> new NotFoundException("대화를 찾을 수 없습니다. conversationId=" + conversationId));
            if (projectId != null && !projectId.equals(conversation.getProjectId())) {
                throw new IllegalArgumentException("대화와 프로젝트가 일치하지 않습니다.");
            }
            projectId = conversation.getProjectId();
        }

        if (projectId != null && projectRepository
                .findByIdAndOwnerUserIdAndDeletedFalse(projectId, userId)
                .isEmpty()) {
            throw new NotFoundException("프로젝트를 찾을 수 없습니다. projectId=" + projectId);
        }

        return projectId;
    }
}
