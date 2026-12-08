package com.example.dvely.agent.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.application.dto.AgentPlan;
import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.domain.value.AgentType;
import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agent.infrastructure.store.TaskStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 에이전트 커밋 메시지(#599) — 계획의 사용자 요약을 제목으로, 태스크 id 를 트레일러로. */
class AgentCommitMessageTest {

    private static final String OLD_TITLE = "feat: apply Qeploy Agent task task-1";
    private static final String FALLBACK = OLD_TITLE + "\n\nQeploy-Task: task-1\n";

    private final TaskStore taskStore = mock(TaskStore.class);
    private final AgentCommitMessage commitMessage = new AgentCommitMessage(taskStore);

    @Test
    void theTitleIsTheCodeStepsSummaryAndTheLastLineIsTheTaskTrailer() {
        when(taskStore.getPlan("task-1")).thenReturn(plan(code("할 일 추가·완료·삭제가 되는 한 페이지 앱을 만듭니다")));

        assertThat(commitMessage.forTask("task-1"))
                .isEqualTo("할 일 추가·완료·삭제가 되는 한 페이지 앱을 만듭니다\n\nQeploy-Task: task-1\n");
    }

    @Test
    void lineBreaksAndControlCharactersNeverReachTheTitle() {
        String message = AgentCommitMessage.compose("task-1",
                plan(code("  첫 줄\r\n둘째\t줄\u0007 ‮edoc​ 끝 마지막  ")));

        String title = message.lines().findFirst().orElseThrow();
        assertThat(title).isEqualTo("첫 줄 둘째 줄 edoc 끝 마지막");
        assertThat(title.codePoints()).noneMatch(cp -> Character.getType(cp) == Character.CONTROL
                || Character.getType(cp) == Character.FORMAT);
    }

    @Test
    void aLongSummaryIsCutAt72CharactersAndKeptWholeInTheBody() {
        String summary = "가".repeat(100);

        String message = AgentCommitMessage.compose("task-1", plan(code(summary)));

        assertThat(message).isEqualTo("가".repeat(71) + "…\n\n- " + summary + "\n\nQeploy-Task: task-1\n");
    }

    @Test
    void cuttingNeverSplitsACharacterOutsideTheBasicPlane() {
        String message = AgentCommitMessage.compose("task-1", plan(code("🚀".repeat(80))));

        String title = message.lines().findFirst().orElseThrow();
        assertThat(title.codePointCount(0, title.length())).isEqualTo(72);
        assertThat(title).isEqualTo("🚀".repeat(71) + "…");
    }

    @Test
    void everyCodeStepIsListedWhenThereIsMoreThanOne() {
        String message = AgentCommitMessage.compose("task-1", plan(
                code("할 일 앱을 만듭니다"),
                step(AgentType.DEPLOY, "만든 앱을 GitHub Pages 에 배포합니다"),
                code("다크 모드를 더합니다")));

        assertThat(message).isEqualTo("할 일 앱을 만듭니다\n\n- 할 일 앱을 만듭니다\n- 다크 모드를 더합니다\n\nQeploy-Task: task-1\n");
    }

    @Test
    void bodyItemsAreLimitedInLengthAndCount() {
        List<AgentStep> steps = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            steps.add(code(i + "나".repeat(250)));
        }

        String message = AgentCommitMessage.compose("task-1", new AgentPlan(steps, "r", AiProvider.ANTHROPIC, 11L));

        List<String> items = message.lines().filter(line -> line.startsWith("- ")).toList();
        assertThat(items).hasSize(10);
        assertThat(items).allSatisfy(item -> assertThat(item.substring(2).codePointCount(0, item.length() - 2))
                .isEqualTo(200));
        assertThat(items.getLast()).startsWith("- 9나").endsWith("…");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("plansWithoutAUsableSummary")
    void withoutAUsableSummaryTheOldTitleStays(String label, AgentPlan plan) {
        assertThat(AgentCommitMessage.compose("task-1", plan)).isEqualTo(FALLBACK);
    }

    static Stream<Arguments> plansWithoutAUsableSummary() {
        Map<String, String> noSummary = new HashMap<>();
        noSummary.put("instruction", "Scaffold a todo app in /workspace/app");
        return Stream.of(
                Arguments.of("plan 없음(옛 태스크)", null),
                Arguments.of("요약 없는 CODE 스텝", plan(new AgentStep(AgentType.CODE, noSummary))),
                Arguments.of("파라미터 없는 CODE 스텝", plan(new AgentStep(AgentType.CODE, null))),
                Arguments.of("공백·제어문자뿐인 요약", plan(code(" \n\t‮\u0007 "))),
                Arguments.of("CODE 아닌 스텝뿐", plan(step(AgentType.DEPLOY, "만든 앱을 배포합니다"))));
    }

    /** 메시지를 못 만든다고 push 가 실패하면 안 된다 — 작업물이 컨테이너와 함께 사라진다. */
    @Test
    void anUnreadablePlanFallsBackInsteadOfFailingThePush() {
        when(taskStore.getPlan("task-1")).thenThrow(new IllegalStateException("저장된 Agent plan을 읽지 못했습니다."));

        assertThat(commitMessage.forTask("task-1")).isEqualTo(FALLBACK);
    }

    private static AgentPlan plan(AgentStep... steps) {
        return new AgentPlan(List.of(steps), "reason", AiProvider.ANTHROPIC, 11L);
    }

    private static AgentStep code(String userSummary) {
        return step(AgentType.CODE, userSummary);
    }

    private static AgentStep step(AgentType type, String userSummary) {
        return new AgentStep(type, Map.of("instruction", "agent-facing instruction", "userSummary", userSummary));
    }
}
