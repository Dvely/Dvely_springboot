package com.example.dvely.agent.application.service;

import com.example.dvely.agent.application.dto.AgentPlan;
import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.domain.value.AgentType;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 에이전트가 사용자 저장소의 preview 에 남기는 커밋 메시지(#599).
 *
 * <p>예전에는 늘 {@code feat: apply Qeploy Agent task <taskId>} 였다. 지금은 계획의 CODE 스텝 사용자 요약
 * ({@code userSummary})을 제목으로 쓴다. 승인 카드에 나가는 그 문장이라 사람이 읽으라고 쓴 글이다.</p>
 *
 * <pre>
 * 할 일 추가·완료·삭제가 되는 한 페이지 앱을 만듭니다      ← 첫 CODE 스텝 요약, 72자까지
 *
 * - 할 일 추가·완료·삭제가 되는 한 페이지 앱을 만듭니다     ← CODE 스텝이 둘 이상이거나 제목을 잘랐을 때만
 * - 다크 모드를 더합니다
 *
 * Qeploy-Task: 3f9a1c2b7d4e                                ← 늘 마지막 줄
 * </pre>
 *
 * <ul>
 *   <li><b>Conventional Commits 접두사(feat:/fix:)는 붙이지 않는다.</b> 계획에는 변경 종류가 없어서, 늘 feat: 을
 *       붙이면 버그 수정도 feat 가 된다. 사용자 저장소에서 접두사를 읽는 도구(changelog·버전 결정)에 틀린 종류를
 *       주느니 주지 않는다. 에이전트 커밋은 트레일러와 작성자(Qeploy Agent)로 구별한다.</li>
 *   <li><b>요약이 없으면 예전 제목을 쓴다.</b> plan 이 없거나(완료 뒤 지워졌거나 옛 태스크) 읽지 못했거나 요약이
 *       비었을 때다. {@code instruction} 으로는 대신하지 않는다 — 하위 에이전트에게 준 지시문이라 경로·내부 식별자가
 *       섞이고 언어도 일정하지 않다.</li>
 *   <li><b>메시지를 못 만들어도 push 는 막지 않는다.</b> push 가 실패하면 작업물이 컨테이너와 함께 사라진다.</li>
 *   <li><b>트레일러는 결과 승인 범위(ResultScopeService)가 읽는다.</b> 다른 작업·거절된 작업의 커밋을 가려내는
 *       데 쓰므로 키를 바꾸면 그쪽도 같이 바꾼다.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentCommitMessage {

    /** 태스크 id 트레일러의 키. {@code git log --format='%(trailers:key=Qeploy-Task)'} 로 읽힌다. */
    public static final String TASK_TRAILER = "Qeploy-Task";

    /** 제목 상한(코드 포인트). GitHub 이 커밋 제목을 이 길이에서 자른다. */
    static final int TITLE_MAX_CHARS = 72;
    /** 본문 항목 하나의 상한. 승인 카드 요약과 같은 길이다. */
    static final int ITEM_MAX_CHARS = 200;
    static final int ITEMS_MAX = 10;

    private static final String ELLIPSIS = "…";

    private final TaskStore taskStore;

    public String forTask(String taskId) {
        AgentPlan plan;
        try {
            plan = taskStore.getPlan(taskId);
        } catch (RuntimeException e) {
            log.warn("[AgentCommitMessage] plan 을 읽지 못해 기본 제목으로 커밋 | taskId={} cause={}",
                    taskId, e.getClass().getSimpleName());
            plan = null;
        }
        return compose(taskId, plan);
    }

    static String compose(String taskId, AgentPlan plan) {
        List<String> summaries = codeSummaries(plan);
        String trailer = TASK_TRAILER + ": " + taskId + "\n";
        if (summaries.isEmpty()) {
            return "feat: apply Qeploy Agent task " + taskId + "\n\n" + trailer;
        }
        String first = summaries.getFirst();
        String title = clip(first, TITLE_MAX_CHARS);
        StringBuilder message = new StringBuilder(title).append("\n\n");
        if (summaries.size() > 1 || !title.equals(first)) {
            summaries.stream().limit(ITEMS_MAX)
                    .forEach(summary -> message.append("- ").append(clip(summary, ITEM_MAX_CHARS)).append('\n'));
            message.append('\n');
        }
        return message.append(trailer).toString();
    }

    private static List<String> codeSummaries(AgentPlan plan) {
        if (plan == null || plan.steps() == null) {
            return List.of();
        }
        return plan.steps().stream()
                .filter(Objects::nonNull)
                .filter(step -> step.agentType() == AgentType.CODE && step.parameters() != null)
                .map(AgentStep::parameters)
                .map(parameters -> oneLine(parameters.get("userSummary")))
                .filter(summary -> !summary.isEmpty())
                .toList();
    }

    /**
     * 한 줄로 만든다. 줄바꿈·탭 같은 공백은 한 칸으로 줄이고, 제어 문자와 보이지 않는 서식 문자(양방향 재배치
     * U+202E·폭 없는 공백 등)는 지운다. 서식 문자가 남으면 저장소 이력에서 제목이 실제와 다르게 읽힐 수 있다.
     */
    static String oneLine(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        raw.codePoints().forEach(cp -> {
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != ' ') {
                    out.append(' ');
                }
                return;
            }
            int type = Character.getType(cp);
            if (type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE) {
                return;
            }
            out.appendCodePoint(cp);
        });
        return out.toString().strip();
    }

    /** 코드 포인트 단위로 자른다 — 이모지처럼 두 char 인 글자가 반으로 갈리지 않는다. */
    static String clip(String text, int maxChars) {
        if (text.codePointCount(0, text.length()) <= maxChars) {
            return text;
        }
        int end = text.offsetByCodePoints(0, maxChars - 1);
        return text.substring(0, end).stripTrailing() + ELLIPSIS;
    }
}
