package com.example.dvely.agent.infrastructure.codingagent;

/**
 * 코딩 에이전트 실행 하나가 쓴 토큰(#600 PR-3). CLI 의 마지막 줄에서 읽는다 — 돈은 사용자 키에서 나가므로 실행마다 남긴다.
 *
 * <p>숫자는 벤더가 준 그대로다. 둘의 셈이 다르다: Anthropic 의 {@code input_tokens} 는 캐시에서 읽은 것·캐시에 쓴 것을
 * 빼고 센 나머지이고, OpenAI 의 {@code input_tokens} 는 캐시에서 읽은 것({@code cached_input_tokens})을 포함한다.</p>
 *
 * @param inputTokens      입력 토큰(벤더 셈 그대로)
 * @param cacheWriteTokens 캐시에 쓴 입력 토큰
 * @param cacheReadTokens  캐시에서 읽은 입력 토큰
 * @param outputTokens     출력 토큰
 * @param costUsd          CLI 가 셈한 비용(달러), 알려 주지 않으면 {@code null}
 * @param turns            모델을 부른 차례 수, 알려 주지 않으면 {@code null}
 */
record RunUsage(long inputTokens, long cacheWriteTokens, long cacheReadTokens, long outputTokens,
                Double costUsd, Integer turns) {

    /** 로그 한 줄. 내용이 아니라 숫자만 싣는다 */
    String summary() {
        return "input=" + inputTokens + " cacheWrite=" + cacheWriteTokens + " cacheRead=" + cacheReadTokens
                + " output=" + outputTokens
                + (costUsd == null ? "" : " costUsd=" + String.format(java.util.Locale.ROOT, "%.4f", costUsd))
                + (turns == null ? "" : " turns=" + turns);
    }
}
