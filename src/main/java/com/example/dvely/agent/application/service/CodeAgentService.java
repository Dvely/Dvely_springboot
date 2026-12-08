package com.example.dvely.agent.application.service;

import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.application.exception.AgentIterationLimitException;
import com.example.dvely.agent.application.exception.AgentTokenBudgetExceededException;
import com.example.dvely.agent.application.exception.CodeAgentExecutionException;
import com.example.dvely.agent.application.logging.AgentLogText;
import com.example.dvely.agent.application.port.out.LlmToolPort;
import com.example.dvely.agent.infrastructure.llm.LlmToolRouter;
import com.example.dvely.agent.application.port.out.LlmToolResponse;
import com.example.dvely.agent.application.port.out.ToolCall;
import com.example.dvely.agent.application.port.out.ToolDefinition;
import com.example.dvely.agent.domain.value.AiModelOptions;
import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agent.infrastructure.config.AiProperties;
import com.example.dvely.agent.infrastructure.codingagent.CodingAgentWorkspaceBridge;
import com.example.dvely.agentskill.application.AgentSkillService;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.common.exception.LlmProviderException;
import com.example.dvely.common.limit.UserLimitExceededException;
import com.example.dvely.preview.application.result.PreviewSessionInfo;
import com.example.dvely.preview.application.service.PreviewRuntimeLauncher;
import com.example.dvely.preview.application.service.PreviewServeException;
import com.example.dvely.preview.application.service.PreviewSessionService;
import com.example.dvely.preview.application.service.PreviewWorkspaceService;
import com.example.dvely.template.domain.model.Template;
import com.example.dvely.agent.infrastructure.docker.ContainerFileWriteException;
import com.example.dvely.agent.infrastructure.docker.ContainerFileWriter;
import com.example.dvely.agent.infrastructure.docker.ContainerPaths;
import com.example.dvely.chat.application.pin.PreviewPinService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CodeAgentService {

    // A single container command's output — `npm install`, `npm create vite`, a failing build —
    // routinely runs to tens of thousands of characters, and every tool result stays in `messages`
    // and is re-sent on every subsequent round. Left untrimmed, the transcript grows fast enough
    // that a run spends its whole round budget re-reading its own logs: latency and cost climb per
    // round, and the model loses the earlier instructions it needs to actually finish. Head and
    // tail are what carry signal (the command that ran, and the error it ended on), so the middle
    // is what gets dropped. The untruncated output still reaches BuildFailureAnalyzer — that reads
    // /tmp/qeploy-build.log from the container, not this transcript.
    private static final int MAX_TOOL_RESULT_CHARS  = 8_000;
    private static final int TOOL_RESULT_HEAD_CHARS = 2_000;

    // Stop reasons meaning "the model ran out of output budget mid-generation" — Anthropic's
    // max_tokens, and the "length" that every provider speaking the OpenAI chat-completions format
    // reports (OpenAI itself, and GLM through OpenRouter). The final tool call of such a response
    // can be cut off mid-arguments, so it must not be executed (see truncatedToolCallIndex).
    private static final String CLAUDE_TRUNCATED_STOP_REASON = "max_tokens";
    private static final String OPENAI_TRUNCATED_STOP_REASON = "length";

    private static final String TRUNCATED_TOOL_CALL_MESSAGE =
            "[qeploy] 직전 tool 호출이 모델 출력 한도에 걸려 잘렸으므로 실행하지 않았습니다. "
                    + "파일을 더 작은 단위로 나눠 다시 호출하세요.";

    // How many recent tool calls to keep as the failure's log excerpt when the round budget runs out.
    private static final int PROGRESS_TRACE_TAIL = 12;
    // Cap for the command/path inside one trace line. Same length the trace always used.
    private static final int TRACE_INPUT_MAX_CHARS = 120;

    private final LlmToolRouter           llmToolRouter;
    private final DockerContainerService  dockerService;
    private final PreviewSessionService   previewSessionService;
    private final PreviewRuntimeLauncher   previewRuntimeLauncher;
    private final PreviewWorkspaceService previewWorkspaceService;
    private final BuildFailureAnalyzer    buildFailureAnalyzer;
    private final TemplateSeedingService  templateSeedingService;
    private final AiProperties            aiProperties;
    private final CodingAgentWorkspaceBridge codingAgentWorkspaceBridge;
    private final ContainerFileWriter     containerFileWriter;
    private final PreviewPinService       previewPinService;
    private final PreviewPinSourceFinder  previewPinSourceFinder;
    private final CodingAgentActivityLog  codingAgentActivityLog;
    private final PreviewSnapshotService  previewSnapshotService;
    private final AgentSkillService       agentSkillService;

    private static final String SYSTEM_PROMPT = """
            You are an expert full-stack developer working inside a Docker container (node:20-alpine).
            Your job is to fully implement what the user requests inside /workspace.

            ## Workflow — New Project
            1. Check /workspace first (execute_command: ls /workspace).
            2. The project MUST live in /workspace/app. Everything after you — the git push to the
               preview branch, the change diff, the deploy — looks in /workspace/app and nowhere
               else, so files written to /workspace itself are silently left behind.
               Scaffold only if no project exists yet:
               - Vite + React (preferred): npm create vite@latest app -- --template react
               - CRA:                      npx create-react-app app
               - Next.js:                  npx create-next-app@latest app --no-git
               - Vue:                      npm create vue@latest app
               - Plain HTML/CSS/JS, when the request asks for no framework and no build step:
                 do NOT run a scaffolder. Run `mkdir -p /workspace/app` and write index.html and
                 its assets there yourself. This is the one case with no scaffolder to create the
                 directory for you, so you must create it.
            3. !! IMPLEMENT THE REQUESTED FEATURE — THIS IS MANDATORY !!
               - Read the scaffolded source files first (read_file src/App.jsx etc.).
               - Rewrite or create ALL necessary source files to implement the feature.
               - Do NOT stop here — the scaffold is just a blank slate, not the result.
            4. Install any additional dependencies if needed.
            5. Build ONLY after implementation is complete:
               cd /workspace/app && npm run build
               Skip this step for a plain HTML/CSS/JS project — it has no build step and no
               package.json, and the preview serves /workspace/app directly.

            ## Workflow — Modifying Existing Project
            1. ls /workspace to find the project directory.
            2. Read relevant source files to understand the structure.
            3. Implement the requested changes completely.
            4. Rebuild: cd /workspace/<project> && npm run build

            ## Rules
            - STOP after the build completes. Do NOT start a preview server — it is handled externally.
            - CRITICAL: scaffold → implement feature → build. Never build before implementing.
            - If a command fails, read the error and fix it before continuing.
            - Each execute_command runs independently; chain with: cd /path && command
            - Do NOT pin a router basename, or a build-time `base`, to a deploy path. The usual
              GitHub Pages recipe — `<BrowserRouter basename={import.meta.env.BASE_URL}>` — is
              inlined when the app is built, but the preview serves it under a different path that
              changes every time it is opened. The router then matches nothing and shows a
              blank page with no console error, which is nearly impossible to diagnose.
              Leave both unset; deployment sets its own base at build time.
            - When the build succeeds, respond with TEXT ONLY (no tool calls). This closing text is
              shown DIRECTLY TO THE END USER — the non-technical owner of the app, not a developer —
              so write a short, friendly product summary, NOT a build log. Rules for it:
              * Write in the same language the user used in their request.
              * Say what the app can do now, in plain terms the owner cares about (the features they
                can use), in a few sentences.
              * NEVER mention internals: the container, /workspace, file paths, framework or tool
                names, database engine/version, environment variables, ports, or smoke tests. Never
                say things like "the container was empty" or "no database was reachable" — to a user
                these read as errors, not progress.
              * You may end with one or two things they could ask for next, phrased as product
                features (e.g. "you could add a photo to each entry"), never as code or dev tasks.
            """;

    private static final List<ToolDefinition> TOOLS = List.of(
            new ToolDefinition(
                    "execute_command",
                    "Execute a shell command inside the Docker container. Returns stdout and stderr.",
                    Map.of(
                            "type",       "object",
                            "properties", Map.of(
                                    "command", Map.of("type", "string", "description", "Shell command to run")
                            ),
                            "required", List.of("command")
                    )
            ),
            new ToolDefinition(
                    "write_file",
                    "Write content to a file inside the Docker container.",
                    Map.of(
                            "type",       "object",
                            "properties", Map.of(
                                    "path",    Map.of("type", "string", "description", "Absolute file path"),
                                    "content", Map.of("type", "string", "description", "File content")
                            ),
                            "required", List.of("path", "content")
                    )
            ),
            new ToolDefinition(
                    "read_file",
                    "Read the content of a file inside the Docker container.",
                    Map.of(
                            "type",       "object",
                            "properties", Map.of(
                                    "path", Map.of("type", "string", "description", "Absolute file path")
                            ),
                            "required", List.of("path")
                    )
            )
    );

    public CodeResult execute(AgentStep step,
                              AiProvider provider,
                              Long userId,
                              Long projectId,
                              String taskId) {
        return execute(step, provider, userId, projectId, taskId, AiModelOptions.defaults());
    }

    public CodeResult execute(AgentStep step,
                              AiProvider provider,
                              Long userId,
                              Long projectId,
                              String taskId,
                              AiModelOptions modelOptions) {
        String instruction = step.parameters().getOrDefault("instruction", "");
        log.info("[CodeAgent] 실행 시작 | userId={} provider={} projectId={} instruction={}",
                userId, provider, projectId, AgentLogText.instruction(instruction));

        // 저장소 없는 프로젝트는 앞 작업이 만든 앱이 프리뷰 컨테이너 안에만 있다. 새 빈 컨테이너가 아니라 그것을 이어 받는다
        if (projectId != null && !previewWorkspaceService.hasSourceRepository(userId, projectId)) {
            previewSessionService.adoptProjectPreview(taskId);
        }
        PreviewSessionInfo previewSession = previewSessionService.acquire(taskId);
        String containerId = previewSession.containerId();

        // 기존 프로젝트인 경우 GitHub 저장소를 컨테이너에 clone/pull
        if (projectId != null) {
            previewWorkspaceService.prepareProject(containerId, userId, projectId);
        }

        // 저장소를 먼저 받은 뒤에 씨딩을 시도한다. 순서가 반대면 clone 이 씨앗을 덮거나
        // 비어 있지 않은 디렉터리에 clone 하려다 실패한다. 씨딩은 작업 디렉터리가 비었을
        // 때만 일어나므로, 저장소가 있는 프로젝트에서는 자연히 건너뛴다.
        Optional<Template> seededTemplate = templateSeedingService.seedIfNeeded(containerId, projectId);
        if (seededTemplate.isPresent()) {
            instruction = withTemplateContext(instruction, seededTemplate.get());
        }
        // 사용자가 프리뷰에서 짚은 곳(§16.6). 계획이 지시를 고쳐 쓰면서 요소 정보를 빠뜨려도 여기서는 빠지지 않는다
        instruction = withPreviewPins(instruction, taskId, containerId);
        // 맺음말은 사람에게 그대로 보인다. 계획이 한국어 요청을 영어 지시로 옮겨도 한국어로 답하게
        instruction = ReplyLanguage.append(instruction, step.parameters().getOrDefault("userSummary", ""));
        // 고치기 전 앱 파일을 떠 둔다. 바뀐 화면을 본 사람이 "되돌리기" 를 고를 수 있게(저장소 없는 프로젝트)
        previewSnapshotService.take(taskId, containerId);

        try {
            // GLM shares OpenAI's loop rather than getting its own: OpenRouter returns
            // OpenAI-shaped tool_calls, so the transcript built here is identical down to the
            // message keys. A second copy would only be a copy that has to stay in step.
            String summary = switch (provider) {
                case ANTHROPIC -> runClaudeLoop(
                        llmToolRouter.route(provider, userId), instruction, containerId, modelOptions);
                case OPENAI -> runOpenAiCompatibleLoop(
                        llmToolRouter.route(provider, userId), "OpenAI", instruction, containerId, modelOptions);
                case GLM -> runOpenAiCompatibleLoop(
                        llmToolRouter.route(provider, userId), "GLM", instruction, containerId, modelOptions);
                // A coding agent does not share this loop: it brings its own container and edits a
                // bind-mounted host checkout, while everything here drives tools inside the running
                // preview container. The bridge carries the project across and back, so the rest of
                // the step — preview launch, diff, push — sees the same /workspace/app it always has.
                // 도는 동안 한 일(읽기·고치기·명령)은 태스크 이벤트로 남아 타임라인에 바로 보인다(#600)
                // 기본 스킬(#725)은 사용자가 끄지 않았으면 붙는다. 파일과 "읽고 따르라" 는 안내가 함께 간다
                case CLAUDE_CODE, CODEX -> codingAgentWorkspaceBridge.run(
                        containerId, userId, provider, instruction, codingAgentActivityLog.forTask(taskId),
                        agentSkillService.skillsFor(userId));
            };

            // 세션은 PROVISIONING 으로 만들어져 있다. 서버가 실제로 뜬 뒤에만 ACTIVE 로 올려야
            // FE 가 "열면 보인다"는 계약대로 iframe 을 붙일 수 있다. 실패하면 PROVISIONING 인 채
            // 두지 않고 사유와 함께 FAILED 로 닫는다 — 안 그러면 FE 가 준비 중 화면을 무한히 돈다.
            // API 루프는 모델이 컨테이너 안에서 직접 빌드한다(시스템 프롬프트가 시킨다). 코딩 에이전트는 자기
            // 컨테이너(레지스트리가 막혀 있다)에서 빌드하지 못하고, 다리는 반입 뒤 npm install 만 한다 — 그래서 Vite
            // 같은 빌드형 앱은 dist 가 없어 "빌드 결과 디렉터리를 찾지 못했습니다" 로 실패했다(2026-11-30 실측).
            // build 스크립트가 있으면 여기서 빌드한다. 실패는 아래 빌드실패 경로(분석·재시도)로 간다
            if (provider.isCodingAgent()) {
                try {
                    previewWorkspaceService.buildIfConfigured(containerId);
                } catch (RuntimeException buildFailure) {
                    // 아래 서빙 실패처럼 세션을 닫는다. PROVISIONING 으로 두면 재시도가 새 세션을 또 만들어, 서빙
                    // 단계가 같은 태스크의 준비 중 세션 둘을 만나 깨졌다(markServing 단일 결과 조회)
                    previewSessionService.markServeFailed(taskId, "프로젝트 빌드에 실패했습니다. 고쳐서 다시 빌드합니다.");
                    throw buildFailure;
                }
            }
            codingAgentActivityLog.previewStarting(taskId);
            try {
                // 에이전트가 만든 코드도 런타임 타입에 맞춰 서빙한다(정적/NODE_SERVER/JAVA).
                previewRuntimeLauncher.launch(projectId, containerId);
            } catch (RuntimeException exception) {
                // 사유는 FE 가 사용자에게 그대로 보여주므로 내부 예외 문구를 넣지 않는다.
                // 원인은 아래 PreviewServeFailedException 의 cause 로 전파되며 로그에 남는다.
                previewSessionService.markServeFailed(
                        taskId,
                        "빌드는 끝났지만 프리뷰 서버를 시작하지 못했습니다. 다시 시도해주세요.");
                // 그대로 다시 던진다. 서버가 안 뜬/안 응답한 런타임 실패는 PreviewServeException
                // 이라 아래 전용 catch 가 빌드실패 분석·재시도를 건너뛴다. 빌드 산출물 자체가 없는
                // 실패는 IllegalStateException 이라 아래 catch(Exception) 의 빌드실패 경로로 간다
                // (그건 LLM 이 빌드를 고칠 여지가 있어 재시도가 맞다).
                throw exception;
            }
            previewSessionService.markServing(taskId);

            String previewUrl = previewSession.publicUrl();
            log.info("[CodeAgent] 완료 | previewUrl={}", previewUrl);
            return new CodeResult(previewUrl, summary);
        } catch (LlmProviderException e) {
            // Not a build failure, so it must not go through the branch below: an exhausted credit
            // balance analyzed as a build log produces "프로젝트 빌드가 완료되지 않았습니다" — a
            // verdict on the user's project for a problem in the provider account — and then burns
            // the task's retry budget on a call that cannot start succeeding between attempts.
            log.error("[CodeAgent] AI 제공자 호출 실패 | userId={} provider={} reason={}",
                    userId, e.providerName(), e.reason());
            throw e;
        } catch (AgentTokenBudgetExceededException e) {
            // 아래 빌드실패 경로로 흘리면 안 된다. 빌드 로그를 분석해 "프로젝트 빌드가 완료되지
            // 않았습니다" 로 닫히는데, 빌드는 실패하지 않았고 재시도해도 같은 상한에 곧바로 다시
            // 걸린다 — 사용자에게는 원인이 안 보이는 실패 두 번이 된다.
            log.warn("[CodeAgent] 토큰 예산 초과로 중단 | userId={} containerId={} used={} budget={}",
                    userId, containerId, e.usedTokens(), e.budgetTokens());
            throw e;
        } catch (AgentIterationLimitException e) {
            // Deliberately not routed through BuildFailureAnalyzer like the branch below: nothing
            // here says the *build* failed — the run simply did not reach the end of its work — so
            // analyzing a build log would attach a diagnosis the run never produced. The
            // suggestedFix matters beyond its wording: AgentPlanExecutor#withSuggestedFix appends
            // it to the instruction on retry, and the retry reuses this same container, so it is
            // what turns the retry into "continue" instead of "start over".
            log.warn("[CodeAgent] 반복 한도 도달로 미완료 | userId={} containerId={} maxIterations={}",
                    userId, containerId, e.maxIterations(), e);
            throw new CodeAgentExecutionException(
                    "요청한 작업이 한 번의 실행 안에 끝나지 않았습니다(LLM 반복 " + e.maxIterations() + "회 한도 도달).",
                    e.progressLog(),
                    "이미 생성된 파일은 그대로 두고 아직 끝내지 못한 작업만 이어서 진행한 뒤, 마지막에 build를 실행합니다.",
                    e
            );
        } catch (PreviewServeException e) {
            // 서버 시작/응답 실패는 빌드 실패가 아니다(코드 재생성으로 안 고쳐진다) — 빌드실패
            // 분석/재시도로 흘려보내지 않고 그대로 올려, AgentPlanExecutor 가 태스크를 한 번에
            // 실패로 닫게 한다(재시도로 예산을 태우지 않는다).
            throw e;
        } catch (UserLimitExceededException e) {
            // 서버 전체 코딩 에이전트 상한(#624) — 아무것도 바꾸기 전에 거절된 것이다. 아래로 흘리면 빌드 로그를 분석해
            // "빌드가 완료되지 않았습니다" 로 닫히고 상한 안내가 사라진다. AgentPlanExecutor 가 문장 그대로 남긴다.
            throw e;
        } catch (Exception e) {
            log.error("[CodeAgent] 실패 | userId={} containerId={}", userId, containerId, e);
            String buildLog = dockerService.exec(
                    containerId,
                    "tail -n 80 /tmp/qeploy-build.log 2>/dev/null || true"
            );
            BuildFailureAnalyzer.Analysis analysis = buildFailureAnalyzer.analyze(
                    buildLog + "\n" + (e.getMessage() == null ? "" : e.getMessage())
            );
            throw new CodeAgentExecutionException(
                    analysis.userMessage(),
                    analysis.logExcerpt(),
                    analysis.suggestedFix(),
                    e
            );
        }
    }

    /**
     * 씨딩된 템플릿을 지시문 앞에 붙인다.
     *
     * 시스템 프롬프트는 "프로젝트가 없으면 스캐폴드" 로 시작한다. 파일이 이미 있으니 모델이
     * 알아서 수정 경로를 타는 것이 정상이지만, 그 판단을 추측에 맡기지 않는다 — 한 번이라도
     * 스캐폴더가 돌면 사용자가 고른 템플릿이 통째로 덮인다.
     *
     * contentHints 를 함께 넘기는 것이 요점이다. 사용자가 원하는 것은 "내용만 바꾸기" 인데,
     * 어디가 내용이고 어디가 구조인지 모델이 스스로 판단하면 레이아웃까지 건드린다.
     */
    private String withTemplateContext(String instruction, Template template) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("## Starting point — a template is ALREADY in place\n")
                .append("The user picked the \"").append(template.name())
                .append("\" template and it is already extracted into ").append(ContainerPaths.APP_DIR)
                .append(".\n")
                .append("DO NOT scaffold. DO NOT run any project generator (create-vite, create-react-app,\n")
                .append("create-next-app, ...). Running one would overwrite what the user chose.\n")
                .append("Start by reading what is there: execute_command `ls -A ")
                .append(ContainerPaths.APP_DIR).append("`, then read the files before editing.\n");

        if (template.stack() != null) {
            prompt.append("Stack: ").append(template.stack())
                    .append(" (entry: ").append(template.entry() == null ? "index.html" : template.entry())
                    .append(").\n");
        }

        if (template.contentHints() != null && !template.contentHints().isEmpty()) {
            prompt.append("\nThe template declares which parts are \"content\" — meant to be replaced:\n");
            for (Template.ContentHint hint : template.contentHints()) {
                prompt.append("- ").append(hint.key())
                        .append(" (").append(hint.where()).append("): ").append(hint.desc()).append("\n");
            }
        }

        prompt.append("\nKeep the template's structure and visual design unless the user asks to change it.\n")
                .append("Preserve the language of the existing copy unless the user asks otherwise.\n")
                .append("\n## What the user asked for\n")
                .append(instruction);

        return prompt.toString();
    }

    /**
     * 태스크를 낳은 사용자 발화에 짚은 곳이 있으면 지시 뒤에 붙인다. 화면 글은 그 블록의 펜스 안에만 있다. 소스 후보는 이 작업의
     * 프리뷰 컨테이너 작업 공간에서 찾는다(§16.7) — 기기 공유 짚기처럼 에이전트가 먼저 열어 볼 곳이다.
     */
    private String withPreviewPins(String instruction, String taskId, String containerId) {
        return previewPinService.promptForTask(taskId, places -> previewPinSourceFinder.find(containerId, places))
                .map(block -> instruction + "\n\n" + block)
                .orElse(instruction);
    }

    public record CodeResult(String previewUrl, String summary) {}

    // ── Claude 루프 ──────────────────────────────────────────────────────────
    private String runClaudeLoop(LlmToolPort toolClient,
                                 String instruction,
                                 String containerId,
                                 AiModelOptions modelOptions) {
        int maxIterations = maxIterations();
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "user", "content", instruction));
        List<String> trace = new ArrayList<>();

        for (int i = 0; i < maxIterations; i++) {
            log.info("[CodeAgent/Claude] LLM 호출 (round {}/{})", i + 1, maxIterations);
            LlmToolResponse response = toolClient.completeWithTools(SYSTEM_PROMPT, messages, TOOLS, modelOptions);

            messages.add(Map.of("role", "assistant", "content", response.contentBlocks()));

            if (!response.hasToolCalls()) {
                log.info("[CodeAgent/Claude] 완료 신호 수신 (round {})", i + 1);
                return extractFinalText(response.contentBlocks());
            }

            List<ToolCall> toolCalls = response.toolCalls();
            int truncatedIndex = truncatedToolCallIndex(response, CLAUDE_TRUNCATED_STOP_REASON);
            List<Map<String, Object>> toolResults = new ArrayList<>();
            for (int t = 0; t < toolCalls.size(); t++) {
                ToolCall tc = toolCalls.get(t);
                // Every tool_use block still needs a matching tool_result or the next request is
                // rejected, so a truncated call is answered with an explanation rather than skipped.
                String result = t == truncatedIndex
                        ? TRUNCATED_TOOL_CALL_MESSAGE
                        : truncateForModel(executeTool(tc, containerId));
                logToolCallResult(tc, result);
                trace.add(traceEntry(i + 1, tc));
                toolResults.add(Map.of(
                        "type",        "tool_result",
                        "tool_use_id", tc.id(),
                        "content",     result
                ));
            }
            messages.add(Map.of("role", "user", "content", toolResults));
        }
        log.warn("[CodeAgent/Claude] 최대 반복 횟수({}) 도달", maxIterations);
        throw new AgentIterationLimitException(maxIterations, recentTrace(trace));
    }

    // ── OpenAI 호환 루프 (OpenAI, OpenRouter 경유 GLM) ────────────────────────
    private String runOpenAiCompatibleLoop(LlmToolPort toolClient,
                                           String providerLabel,
                                           String instruction,
                                           String containerId,
                                           AiModelOptions modelOptions) {
        int maxIterations = maxIterations();
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "user", "content", instruction));
        List<String> trace = new ArrayList<>();

        for (int i = 0; i < maxIterations; i++) {
            log.info("[CodeAgent/{}] LLM 호출 (round {}/{})", providerLabel, i + 1, maxIterations);
            LlmToolResponse response = toolClient.completeWithTools(SYSTEM_PROMPT, messages, TOOLS, modelOptions);

            messages.add(response.contentBlocks().get(0));

            if (!response.hasToolCalls()) {
                log.info("[CodeAgent/{}] 완료 신호 수신 (round {})", providerLabel, i + 1);
                return (String) response.contentBlocks().get(0).getOrDefault("content", "");
            }

            List<ToolCall> toolCalls = response.toolCalls();
            int truncatedIndex = truncatedToolCallIndex(response, OPENAI_TRUNCATED_STOP_REASON);
            for (int t = 0; t < toolCalls.size(); t++) {
                ToolCall tc = toolCalls.get(t);
                String result = t == truncatedIndex
                        ? TRUNCATED_TOOL_CALL_MESSAGE
                        : truncateForModel(executeTool(tc, containerId));
                logToolCallResult(tc, result);
                trace.add(traceEntry(i + 1, tc));
                messages.add(Map.of(
                        "role",         "tool",
                        "tool_call_id", tc.id(),
                        "content",      result
                ));
            }
        }
        log.warn("[CodeAgent/{}] 최대 반복 횟수({}) 도달", providerLabel, maxIterations);
        throw new AgentIterationLimitException(maxIterations, recentTrace(trace));
    }

    private int maxIterations() {
        return aiProperties.getCodeAgent().getMaxIterations();
    }

    /**
     * Index of the one tool call in this response that may have been cut off mid-generation, or -1
     * if none was. Only the last block can be partial: everything before it was already emitted in
     * full before the output budget ran out. Executing a truncated call is worse than not running
     * it — a {@code write_file} whose content stopped halfway writes a broken source file that the
     * model then has to discover and repair, spending rounds on damage this loop caused.
     */
    private int truncatedToolCallIndex(LlmToolResponse response, String truncatedStopReason) {
        return truncatedStopReason.equals(response.stopReason())
                ? response.toolCalls().size() - 1
                : -1;
    }

    private String truncateForModel(String result) {
        if (result == null) {
            return "";
        }
        if (result.length() <= MAX_TOOL_RESULT_CHARS) {
            return result;
        }
        int omitted = result.length() - MAX_TOOL_RESULT_CHARS;
        return result.substring(0, TOOL_RESULT_HEAD_CHARS)
                + "\n...[qeploy: 출력 " + result.length() + "자 중 가운데 " + omitted + "자 생략]...\n"
                + result.substring(result.length() - (MAX_TOOL_RESULT_CHARS - TOOL_RESULT_HEAD_CHARS));
    }

    /**
     * 실패했을 때 사용자에게 로그 발췌로 보이는 한 줄이다. 예전에는 input 의 앞 120자를 그대로 넣어서
     * {@code write_file} 이면 파일 내용 앞부분이 실렸다(#617). 로그와 같은 요약을 쓴다.
     */
    private String traceEntry(int round, ToolCall tc) {
        return "round " + round + ": " + tc.name() + " "
                + AgentLogText.toolInput(tc.name(), tc.input(), TRACE_INPUT_MAX_CHARS, TRACE_INPUT_MAX_CHARS);
    }

    private String recentTrace(List<String> trace) {
        if (trace.isEmpty()) {
            return "실행된 tool 호출이 없습니다.";
        }
        List<String> recent = trace.size() <= PROGRESS_TRACE_TAIL
                ? trace
                : trace.subList(trace.size() - PROGRESS_TRACE_TAIL, trace.size());
        return String.join("\n", recent);
    }

    @SuppressWarnings("unchecked")
    private String extractFinalText(List<Map<String, Object>> contentBlocks) {
        return contentBlocks.stream()
                .filter(b -> "text".equals(b.get("type")))
                .map(b -> (String) b.get("text"))
                .findFirst()
                .orElse("");
    }

    // ── Tool 실행 ─────────────────────────────────────────────────────────────
    /**
     * Arguments are validated before use rather than cast straight out of the map: a tool call can
     * arrive with a missing or non-string argument (a model mistake, or a call the provider parsed
     * out of a response that stopped mid-arguments). Casting blindly turned that into an NPE that
     * propagated out of the loop and failed the whole task with an unrelated message, when the
     * recoverable answer is to tell the model what was missing and let it call again.
     */
    private String executeTool(ToolCall tc, String containerId) {
        Map<String, Object> input = tc.input() == null ? Map.of() : tc.input();
        return switch (tc.name()) {
            case "execute_command" -> {
                String command = stringArg(input, "command");
                yield command == null
                        ? missingArgument("execute_command", "command")
                        : executeCommand(containerId, command);
            }
            case "write_file" -> {
                String path = stringArg(input, "path");
                // An empty file is a legitimate write, so content is only checked for presence.
                Object content = input.get("content");
                yield path == null || !(content instanceof String text)
                        ? missingArgument("write_file", "path 또는 content")
                        : writeFile(containerId, path, text);
            }
            case "read_file" -> {
                String path = stringArg(input, "path");
                yield path == null
                        ? missingArgument("read_file", "path")
                        : dockerService.exec(containerId, "cat " + path);
            }
            default -> "알 수 없는 tool: " + tc.name();
        };
    }

    private String stringArg(Map<String, Object> input, String key) {
        return input.get(key) instanceof String value && !value.isBlank() ? value : null;
    }

    private String missingArgument(String toolName, String argumentName) {
        return "[qeploy] " + toolName + " 호출에 " + argumentName
                + " 인자가 없어 실행하지 못했습니다. 인자를 채워 다시 호출하세요.";
    }

    private String executeCommand(String containerId, String command) {
        if (isBuildCommand(command)) {
            return dockerService.exec(
                    containerId,
                    "set -o pipefail; (" + command + ") 2>&1 | tee /tmp/qeploy-build.log"
            );
        }
        return dockerService.exec(containerId, command);
    }

    private boolean isBuildCommand(String command) {
        String normalized = command.toLowerCase();
        return normalized.contains("npm run build")
                || normalized.contains("pnpm build")
                || normalized.contains("yarn build")
                || normalized.contains("bun run build");
    }

    /**
     * 실패는 반드시 "파일 작성 실패" 로 모델에게 돌려준다(#617). 예전에는 exec 의 종료 코드를 보지 않아, 96KiB 를
     * 넘어 쓰기가 실패해도 모델은 "파일 작성 완료" 를 받고 다음 단계로 넘어갔다.
     */
    private String writeFile(String containerId, String path, String content) {
        try {
            return "파일 작성 완료: " + containerFileWriter.write(containerId, path, content);
        } catch (ContainerFileWriteException e) {
            log.warn("[CodeAgent] 파일 작성 실패 | path={} reason={}",
                    AgentLogText.clip(path, AgentLogText.PATH_MAX_CHARS), e.getMessage());
            return "파일 작성 실패: " + e.getMessage();
        } catch (RuntimeException e) {
            // 쓰기 경로의 예외는 ContainerFileWriter 가 모두 감싼다. 여기 오면 버그라 서버 로그에는 스택을 남기고,
            // 모델에게는 메시지가 무엇인지 모르므로 종류만 돌려준다. 실행 전체를 실패시키지는 않는다.
            log.warn("[CodeAgent] 파일 작성 중 예상하지 못한 오류 | path={}",
                    AgentLogText.clip(path, AgentLogText.PATH_MAX_CHARS), e);
            return "파일 작성 실패: 예상하지 못한 오류(" + e.getClass().getSimpleName() + ")";
        }
    }

    /** input 을 통째로 남기면 write_file 의 파일 내용(.env 의 비밀값 포함)이 로그에 남는다(#617). */
    private void logToolCallResult(ToolCall tc, String result) {
        log.info("[CodeAgent] tool_call={} input={} → result={}",
                tc.name(), AgentLogText.toolInput(tc.name(), tc.input()), AgentLogText.toolResult(tc.name(), result));
    }
}
