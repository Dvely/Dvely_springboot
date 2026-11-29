package com.example.dvely.agent.application.service;

import com.example.dvely.agent.application.service.ServerRepositoryCheckout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.dvely.agent.application.dto.AgentStep;
import com.example.dvely.agent.application.exception.AgentIterationLimitException;
import com.example.dvely.agent.application.exception.CodeAgentExecutionException;
import com.example.dvely.agent.application.port.out.LlmToolPort;
import com.example.dvely.agent.application.port.out.LlmToolResponse;
import com.example.dvely.agent.application.port.out.ToolCall;
import com.example.dvely.agent.domain.value.AgentType;
import com.example.dvely.agent.domain.value.AiProvider;
import com.example.dvely.agent.infrastructure.config.AiProperties;
import com.example.dvely.agent.infrastructure.codingagent.CodingAgentWorkspaceBridge;
import com.example.dvely.agentskill.application.AgentSkillService;
import com.example.dvely.agent.infrastructure.docker.ContainerFileWriteException;
import com.example.dvely.agent.infrastructure.docker.ContainerFileWriter;
import com.example.dvely.agent.infrastructure.docker.ContainerGitCredentials;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.agent.infrastructure.llm.LlmToolRouter;
import com.example.dvely.auth.application.command.AuthCommandService;
import com.example.dvely.auth.domain.repository.UserRepository;
import com.example.dvely.common.limit.UserLimitExceededException;
import com.example.dvely.common.response.ErrorCode;
import com.example.dvely.preview.application.result.PreviewSessionInfo;
import com.example.dvely.preview.application.service.PreviewSessionService;
import com.example.dvely.preview.application.service.PreviewWorkspaceService;
import com.example.dvely.preview.application.port.out.PreviewDatabaseProvisioner;
import com.example.dvely.preview.application.service.PreviewEnvComposer;
import com.example.dvely.preview.application.service.PreviewRuntimeConfigService;
import com.example.dvely.preview.application.service.PreviewRuntimeLauncher;
import com.example.dvely.preview.application.service.PreviewServeException;
import com.example.dvely.project.domain.repository.ProjectRepository;
import com.example.dvely.template.domain.model.Template;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

/**
 * Covers the tool loop's termination and transcript behavior — the failure mode reported from the
 * frontend, where a run that never finished came back as the assistant's chat reply
 * ("최대 반복 횟수 도달로 작업이 종료되었습니다.") with the task marked done.
 */
@ExtendWith(MockitoExtension.class)
class CodeAgentServiceTest {

    private static final String CONTAINER_ID = "container-1";
    private static final String TASK_ID = "task-1";
    private static final int MAX_ITERATIONS = 3;
    private static final Long USER_ID = 1L;

    // The service no longer holds provider clients; it asks the router for a port already bound to
    // the caller's own key. One port per provider keeps "which provider's loop ran" observable —
    // the GLM test below asserts exactly that GLM never falls onto the OpenAI or Claude port.
    @Mock private LlmToolRouter llmToolRouter;
    @Mock private LlmToolPort claudeToolPort;
    @Mock private LlmToolPort openAiToolPort;
    @Mock private LlmToolPort glmToolPort;
    @Mock private DockerContainerService dockerService;
    @Mock private PreviewSessionService previewSessionService;
    @Mock private UserRepository userRepository;
    @Mock private AuthCommandService authCommandService;
    @Mock private ProjectRepository projectRepository;
    @Mock private BuildFailureAnalyzer buildFailureAnalyzer;
    // 스텁하지 않으면 Optional.empty() 가 나온다 — 템플릿 없는 프로젝트와 같은 경로다.
    @Mock private TemplateSeedingService templateSeedingService;
    // 실제 쓰기(tar·exec)는 ContainerFileWriterTest 와 도커 통합 테스트가 본다. 여기서는 결과가 모델에게 어떻게 가는지만.
    @Mock private ContainerFileWriter containerFileWriter;
    @Mock private CodingAgentWorkspaceBridge codingAgentWorkspaceBridge;
    // 스텁하지 않으면 Optional.empty() — 프리뷰에서 짚은 곳이 없는 요청과 같은 경로다.
    @Mock private com.example.dvely.chat.application.pin.PreviewPinService previewPinService;
    @Mock private PreviewPinSourceFinder previewPinSourceFinder;
    @Mock private CodingAgentActivityLog codingAgentActivityLog;
    @Mock private PreviewSnapshotService previewSnapshotService;
    @Mock private AgentSkillService agentSkillService;

    private CodeAgentService service;

    @BeforeEach
    void setUp() {
        AiProperties aiProperties = new AiProperties();
        aiProperties.getCodeAgent().setMaxIterations(MAX_ITERATIONS);
        // 워크스페이스 서비스는 실물을 쓴다: 빌드 결과 디렉터리 판별과 serve 기동은 여기 옮겨졌을
        // 뿐 CODE 스텝의 관찰 가능한 동작 그대로이고(같은 dockerService.exec 명령), 이 테스트들이
        // 지키려는 것도 "빌드 안 된 워크스페이스를 서빙하지 않는다"는 그 동작이다.
        PreviewWorkspaceService previewWorkspaceService = new PreviewWorkspaceService(
                dockerService, new ContainerGitCredentials(dockerService),
                projectRepository, userRepository, authCommandService, mock(ServerRepositoryCheckout.class));
        // 이 테스트들은 projectId=null 로 실행하므로 런처는 정적 serve 로 라우팅한다(런타임 설정은
        // 프로젝트 단위라 null 이면 조회하지 않는다). 그래서 실제 런처 + 실물 워크스페이스를 써
        // "빌드 안 된 워크스페이스를 서빙하지 않는다"는 기존 동작을 그대로 검증한다.
        PreviewRuntimeLauncher previewRuntimeLauncher = new PreviewRuntimeLauncher(
                mock(PreviewRuntimeConfigService.class),
                mock(PreviewDatabaseProvisioner.class),
                mock(PreviewEnvComposer.class),
                previewWorkspaceService);
        service = new CodeAgentService(
                llmToolRouter,
                dockerService,
                previewSessionService,
                previewRuntimeLauncher,
                previewWorkspaceService,
                buildFailureAnalyzer,
                templateSeedingService,
                aiProperties,
                codingAgentWorkspaceBridge,
                containerFileWriter,
                previewPinService,
                previewPinSourceFinder,
                codingAgentActivityLog,
                previewSnapshotService,
                agentSkillService
        );
        when(previewSessionService.acquire(TASK_ID)).thenReturn(previewSession());
        // Lenient because each test drives one provider and leaves the other two routes unused.
        // The stubs match on USER_ID, so a service that dropped or changed the caller's id would
        // get a null port back and fail loudly instead of running on someone else's key.
        lenient().when(llmToolRouter.route(AiProvider.ANTHROPIC, USER_ID)).thenReturn(claudeToolPort);
        lenient().when(llmToolRouter.route(AiProvider.OPENAI, USER_ID)).thenReturn(openAiToolPort);
        lenient().when(llmToolRouter.route(AiProvider.GLM, USER_ID)).thenReturn(glmToolPort);
    }

    @Test
    void exhaustingTheRoundBudgetFailsTheStepInsteadOfReportingSuccess() {
        // Every round asks for another tool call and the model never sends a text-only turn, so
        // the loop runs out of rounds. Before the fix this returned a sentence that became the
        // step summary: AgentPlanExecutor marked the task done and posted it as the chat reply.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn", toolCall("call-1", "execute_command", Map.of("command", "ls"))));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenReturn("app");

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC))
                .isInstanceOf(CodeAgentExecutionException.class)
                .hasMessageContaining("한 번의 실행 안에 끝나지 않았습니다")
                .hasMessageContaining(String.valueOf(MAX_ITERATIONS))
                .hasRootCauseInstanceOf(AgentIterationLimitException.class);

        verify(claudeToolPort, times(MAX_ITERATIONS)).completeWithTools(anyString(), anyList(), anyList(), any());
        verify(llmToolRouter).route(AiProvider.ANTHROPIC, USER_ID);
        // The preview server must not be started for a run that never reached a build: doing so is
        // what let an unbuilt workspace be served as a finished result.
        verify(dockerService, never()).exec(eq(CONTAINER_ID), contains("npx serve"));
    }

    @Test
    void iterationLimitFailureCarriesAContinueInstructionAndTheRecentToolTrace() {
        // suggestedFix is not cosmetic: AgentPlanExecutor#withSuggestedFix appends it to the
        // instruction on retry, and the retry reuses this container — that is what makes the retry
        // continue the work rather than scaffold it all over again.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn", toolCall("call-1", "execute_command", Map.of("command", "npm run build"))));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenReturn("built");

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC))
                .isInstanceOfSatisfying(CodeAgentExecutionException.class, exception -> {
                    assertThat(exception.suggestedFix()).contains("이어서 진행");
                    assertThat(exception.logExcerpt())
                            .contains("execute_command")
                            .contains("round " + MAX_ITERATIONS);
                });
    }

    @Test
    void seededTemplateTellsTheModelNotToScaffold() {
        // 씨딩된 프로젝트에서 스캐폴더가 한 번이라도 돌면 사용자가 고른 템플릿이 통째로 덮인다.
        // 시스템 프롬프트가 "프로젝트가 없으면 스캐폴드" 로 시작하므로, 이미 파일이 있다는 사실과
        // 어디가 '내용' 인지를 지시문에 직접 실어 보낸다.
        when(templateSeedingService.seedIfNeeded(eq(CONTAINER_ID), any()))
                .thenReturn(Optional.of(new Template(
                        "landing-minimal", "미니멀 랜딩", "설명", List.of("landing"), "vanilla",
                        "index.html",
                        List.of(new Template.ContentHint("hero.title", "index.html", "히어로 대제목")),
                        "https://demo", "https://thumb.jpg", "https://src.tar.gz")));
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn", toolCall("call-1", "execute_command", Map.of("command", "ls"))));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenReturn("index.html");

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC))
                .isInstanceOf(CodeAgentExecutionException.class);

        ArgumentCaptor<List<Map<String, Object>>> messages = ArgumentCaptor.captor();
        verify(claudeToolPort, atLeastOnce())
                .completeWithTools(anyString(), messages.capture(), anyList(), any());

        String firstUserMessage = String.valueOf(messages.getValue().getFirst().get("content"));
        assertThat(firstUserMessage)
                .contains("미니멀 랜딩")
                .contains("DO NOT scaffold")
                .contains("hero.title")
                .contains("투두 앱을 만들어줘");
    }

    @Test
    void openAiLoopFailsTheSameWayWhenItRunsOutOfRounds() {
        when(openAiToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(openAiToolResponse("stop", toolCall("call-1", "execute_command", Map.of("command", "ls"))));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenReturn("app");

        assertThatThrownBy(() -> execute(AiProvider.OPENAI))
                .isInstanceOf(CodeAgentExecutionException.class)
                .hasRootCauseInstanceOf(AgentIterationLimitException.class);

        verify(openAiToolPort, times(MAX_ITERATIONS)).completeWithTools(anyString(), anyList(), anyList(), any());
        verify(llmToolRouter).route(AiProvider.OPENAI, USER_ID);
    }

    @Test
    void glmRunsOnItsOwnRouteOnTheOpenAiShapedLoop() {
        // GLM reaches OpenRouter, which answers in OpenAI's shape — so it shares that loop, but it
        // must not share the OpenAI route: asking the router for OPENAI would sign the call with
        // the wrong key and bill the wrong account.
        when(glmToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(openAiToolResponse("stop", toolCall("call-1", "execute_command", Map.of("command", "ls"))));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenReturn("app");

        assertThatThrownBy(() -> execute(AiProvider.GLM))
                .isInstanceOf(CodeAgentExecutionException.class)
                .hasRootCauseInstanceOf(AgentIterationLimitException.class);

        verify(glmToolPort, times(MAX_ITERATIONS)).completeWithTools(anyString(), anyList(), anyList(), any());
        verify(openAiToolPort, never()).completeWithTools(anyString(), anyList(), anyList(), any());
        verify(claudeToolPort, never()).completeWithTools(anyString(), anyList(), anyList(), any());
        // The port choice above is only as good as the route that produced it: the caller's own
        // GLM key must be what was asked for, and no other vendor's key may have been resolved.
        verify(llmToolRouter).route(AiProvider.GLM, USER_ID);
        verify(llmToolRouter, never()).route(eq(AiProvider.OPENAI), any());
        verify(llmToolRouter, never()).route(eq(AiProvider.ANTHROPIC), any());
    }

    @Test
    void glmFinishesWhenTheModelStopsAskingForTools() {
        when(glmToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(openAiTextResponse("완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(invocation -> {
            String command = invocation.getArgument(1);
            return command.contains("serve_ready") ? "serve_ready=yes" : "exists";
        });

        CodeAgentService.CodeResult result = service.execute(step(), AiProvider.GLM, USER_ID, null, TASK_ID);

        assertThat(result.summary()).isEqualTo("완료했습니다.");
    }

    @Test
    void keepsOnlyTheHeadAndTailOfAnOversizedToolResultInTheTranscript() {
        // An `npm install` result of this size, re-sent in full on every subsequent round, is what
        // drove the transcript growth that burned rounds in the first place.
        String head = "npm install 시작\n";
        String tail = "\nnpm ERR! build failed";
        String oversized = head + "x".repeat(30_000) + tail;
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn", toolCall("call-1", "execute_command", Map.of("command", "npm install"))))
                .thenReturn(textResponse("완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(invocation -> {
            String command = invocation.getArgument(1);
            if (command.contains("serve_ready")) {
                return "serve_ready=yes";
            }
            return command.contains("npm install") ? oversized : "exists";
        });

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        String toolResult = capturedToolResultContent();
        assertThat(toolResult).hasSizeLessThan(oversized.length());
        assertThat(toolResult).startsWith(head);
        assertThat(toolResult).endsWith(tail);
        assertThat(toolResult).contains("생략");
    }

    @Test
    void doesNotRunAToolCallThatWasCutOffByTheOutputLimit() {
        // stop_reason=max_tokens means the last block stopped mid-generation, so its arguments may
        // be half a file. Writing that truncated content is worse than not writing it.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("max_tokens",
                        toolCall("call-1", "write_file", Map.of("path", "/workspace/app/src/App.jsx", "content", "export default function App() {"))))
                .thenReturn(textResponse("완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(serveReadyOr("exists"));

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        verify(dockerService, never()).exec(eq(CONTAINER_ID), contains("App.jsx"));
        verify(containerFileWriter, never()).write(anyString(), anyString(), anyString());
        assertThat(capturedToolResultContent()).contains("잘렸으므로 실행하지 않았습니다");
    }

    @Test
    void answersAToolCallWithMissingArgumentsInsteadOfFailingTheWholeRun() {
        // A missing argument used to be a raw cast to null and an NPE out of the loop, failing the
        // task with an unrelated message; the model can simply be told what it left out.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn", toolCall("call-1", "execute_command", Map.of())))
                .thenReturn(textResponse("완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(serveReadyOr("exists"));

        CodeAgentService.CodeResult result = service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        assertThat(result.summary()).isEqualTo("완료했습니다.");
        assertThat(capturedToolResultContent()).contains("command 인자가 없어");
    }

    @Test
    void servesTheBuildOutputDirectoryWhenTheBuildProducedOne() {
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("빌드까지 완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(containerWith(
                "/workspace/app/dist"
        ));

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        verify(dockerService).exec(eq(CONTAINER_ID), contains("npx serve -s /workspace/app/dist"));
    }

    @Test
    void doesNotServeAProjectSourceRootAsIfItWereBuildOutput() {
        // A Vite project with no dist/: its /workspace/app/index.html is the source entry point,
        // and serving that is what made a failed build look like a finished task with a preview
        // that renders nothing. Failing here instead hands the build log to BuildFailureAnalyzer.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("빌드까지 완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(containerWith(
                "/workspace/app"  // package.json 이 함께 있는 소스 루트
        ));
        // Reaching the analyzer at all is the point: a missing build is now diagnosed from the
        // build log and retried, instead of being served as a finished preview.
        when(buildFailureAnalyzer.analyze(anyString())).thenReturn(new BuildFailureAnalyzer.Analysis(
                "프로젝트 빌드가 완료되지 않았습니다.", "로그 일부", "build를 다시 실행합니다."
        ));

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC))
                .isInstanceOf(CodeAgentExecutionException.class)
                .hasMessageContaining("빌드가 완료되지 않았습니다");

        verify(dockerService, never()).exec(eq(CONTAINER_ID), contains("npx serve"));
    }

    @Test
    void stillServesAStaticProjectThatHasNoBuildStep() {
        // The index.html fallback exists for exactly this: a plain static site, whose index.html
        // has no package.json beside it, is legitimately its own output.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("정적 페이지를 만들었습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(containerWith(
                "/workspace/site"
        ));

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        verify(dockerService).exec(eq(CONTAINER_ID), contains("npx serve -s /workspace/site"));
    }

    @Test
    void servesAStaticRootWhosePackageJsonHasNoBuildScript() {
        // 2026-11-29 실측: Claude Code 가 정적 카페 페이지에 "start": "serve ." 만 있는 package.json 을 붙였다.
        // package.json 이 있다는 것만으로 빌드가 필요한 루트로 보고 빼서 "빌드 결과물 없음" 으로 실패했다
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("카페 메뉴 페이지를 만들었습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(invocation -> {
            String command = invocation.getArgument(1);
            if (command.contains("serve_ready")) {
                return "serve_ready=yes";
            }
            if (command.startsWith("find /workspace -name 'index.html'")) {
                return "/workspace/app/index.html\n";
            }
            if (command.startsWith("[ -f ")) {
                return command.contains("/workspace/app/package.json") ? "exists" : "missing";
            }
            if (command.startsWith("node -e") && command.contains("'/workspace/app'")) {
                return "static";
            }
            return "missing";
        });

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        verify(dockerService).exec(eq(CONTAINER_ID), contains("npx serve -s /workspace/app"));
    }

    @Test
    void skipsTheSourceRootAndTakesTheBuildOutputWhenBothCarryAnIndexHtml() {
        // The realistic Vite layout once a build has run under a directory the known-name check
        // does not cover: both /workspace/web and /workspace/web/output hold an index.html, and
        // only the former has a package.json beside it.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("빌드까지 완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(invocation -> {
            String command = invocation.getArgument(1);
            if (command.startsWith("find /workspace -name 'index.html'")) {
                return "/workspace/web/index.html\n/workspace/web/output/index.html\n";
            }
            if (command.contains("serve_ready")) {
                return "serve_ready=yes";
            }
            if (command.contains("/workspace/web/package.json")) {
                return "exists";
            }
            return "missing";
        });

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        verify(dockerService).exec(eq(CONTAINER_ID), contains("npx serve -s /workspace/web/output"));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /**
     * Container whose only index.html sits in {@code indexHtmlDir}, and where a package.json
     * exists beside it only when that directory is a project root ({@code /workspace/app} in
     * these tests). Known output directories (dist/build/out) report as present only when
     * {@code indexHtmlDir} names one.
     */
    /**
     * 프리뷰 서버 준비 확인에만 다르게 답하고 나머지는 고정값을 돌려주는 스텁.
     * startPreviewServer 가 포트 응답을 기다린 뒤에야 반환하므로, 서빙과 무관한 테스트도
     * 준비됐다고 답해줘야 execute 가 끝까지 간다.
     */
    private org.mockito.stubbing.Answer<String> serveReadyOr(String defaultValue) {
        return invocation -> {
            String command = invocation.getArgument(1);
            return command.contains("serve_ready") ? "serve_ready=yes" : defaultValue;
        };
    }

    private org.mockito.stubbing.Answer<String> containerWith(String indexHtmlDir) {
        return invocation -> {
            String command = invocation.getArgument(1);
            // 프리뷰 서버 준비 확인. startPreviewServer 는 포트가 응답할 때까지 폴링한 뒤에만
            // 반환하므로, 여기서 준비됐다고 답하지 않으면 서빙 경로 테스트가 전부 실패한다.
            if (command.contains("serve_ready")) {
                return "serve_ready=yes";
            }
            if (command.startsWith("find /workspace -name 'index.html'")) {
                return indexHtmlDir + "/index.html\n";
            }
            if (command.startsWith("[ -d ")) {
                return command.contains("[ -d " + indexHtmlDir + " ]") ? "exists" : "missing";
            }
            if (command.startsWith("[ -f ")) {
                return command.contains("/workspace/app/package.json") ? "exists" : "missing";
            }
            return "";
        };
    }

    /**
     * 빌드는 끝났지만 서버가 응답하지 않는 경우(포트 타임아웃 등)는 빌드 실패가 아니다. 빌드 실패로
     * 오진해 LLM 루프를 재시도하면 gradle 타임아웃·DB 플레이크·포트 미응답을 고치지도 못하면서
     * 예산만 태운다. 그래서 PreviewServeException 으로 나가 빌드실패 분석/재시도를 건너뛴다.
     */
    @Test
    void serverStartFailureIsAServeFailureNotABuildFailure() {
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("완료했습니다."));
        // dist 는 있지만(빌드 산출물 존재) 포트가 안 열린다 → startPreviewServer 가 폴링 타임아웃.
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(invocation -> {
            String command = invocation.getArgument(1);
            return command.contains("serve_ready") ? "serve_ready=no" : "exists";
        });

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC))
                .isInstanceOf(PreviewServeException.class);
        verify(previewSessionService).markServeFailed(eq(TASK_ID), anyString());
        verify(previewSessionService, never()).markServing(anyString());
    }

    @Test
    void aFullCodingAgentCapacityFailsTheStepWithItsOwnSentenceNotAsABuildFailure() {
        // 서버 전체 코딩 에이전트 상한(#624). 빌드실패 경로로 흘리면 빌드 로그를 분석한 "빌드가 완료되지 않았습니다" 로
        // 닫혀 사용자는 기다리면 된다는 것을 모르고, 재시도 예산만 탄다.
        UserLimitExceededException full = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "지금은 서버의 코딩 에이전트가 모두 사용 중이라 실행하지 못했습니다.");
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), eq("투두 앱을 만들어줘"), any(), any()))
                .thenThrow(full);

        assertThatThrownBy(() -> execute(AiProvider.CLAUDE_CODE)).isSameAs(full);

        verify(buildFailureAnalyzer, never()).analyze(anyString());
        verify(previewSessionService, never()).markServing(anyString());
    }

    /**
     * 사용자가 프리뷰에서 짚은 곳(§16.6)은 계획이 쓴 지시 뒤에 그대로 붙어 코딩 에이전트에게 간다. 계획 모델이 지시를
     * 고쳐 쓰면서 선택자·글을 빠뜨려도 CODE 에서는 빠지지 않는다.
     */
    @Test
    void thePlacesPinnedInThePreviewFollowThePlannersInstruction() {
        String block = "## 프리뷰에서 짚은 곳\n\n- 짚은 요소: `<button>` · `#profile > button.save`\n";
        when(previewPinService.promptForTask(eq(TASK_ID), any())).thenReturn(java.util.Optional.of(block));
        UserLimitExceededException stop = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "멈춤");
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), eq("투두 앱을 만들어줘\n\n" + block), any(), any()))
                .thenThrow(stop);

        assertThatThrownBy(() -> execute(AiProvider.CLAUDE_CODE)).isSameAs(stop);
    }

    /** 기본 스킬(#725): 사용자 설정이 정한 스킬이 그대로 코딩 에이전트 실행으로 간다. 지시는 건드리지 않는다. */
    @Test
    void theUsersDefaultSkillsGoWithTheCodingAgentRun() {
        com.example.dvely.agent.application.port.out.CodingAgentSkills skills =
                new com.example.dvely.agent.application.port.out.CodingAgentSkills(List.of(
                        new com.example.dvely.agent.application.port.out.CodingAgentSkills.Skill(
                                "frontend-design", Map.of("SKILL.md", "---\nname: frontend-design\n---\n"))));
        when(agentSkillService.skillsFor(USER_ID)).thenReturn(skills);
        UserLimitExceededException stop = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "멈춤");
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CODEX), eq("투두 앱을 만들어줘"),
                any(), org.mockito.ArgumentMatchers.same(skills)))
                .thenThrow(stop);

        assertThatThrownBy(() -> execute(AiProvider.CODEX)).isSameAs(stop);
    }

    /**
     * 코딩 에이전트는 자기 컨테이너에서 빌드하지 못한다 — 반입 뒤 build 스크립트가 있으면 프리뷰 컨테이너에서 빌드하고 나서
     * 서빙한다. 안 그러면 Vite 앱은 dist 가 없어 실패했다(2026-11-30 실측).
     */
    @Test
    void aCodingAgentRunIsBuiltInThePreviewContainerBeforeItIsServed() {
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), anyString(), any(), any()))
                .thenReturn("만들었습니다");
        when(dockerService.exec(eq(CONTAINER_ID), contains("s.build?'yes':'no'"))).thenReturn("yes");
        when(dockerService.execWithExitCode(eq(CONTAINER_ID), contains("npm run build")))
                .thenReturn(new com.example.dvely.agent.infrastructure.docker.DockerContainerService.ExecResult(1, "boom"));

        assertThatThrownBy(() -> execute(AiProvider.CLAUDE_CODE)).isNotNull();

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(codingAgentWorkspaceBridge, dockerService);
        order.verify(codingAgentWorkspaceBridge).run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), anyString(), any(), any());
        order.verify(dockerService).execWithExitCode(eq(CONTAINER_ID), contains("npm run build"));
        verify(codingAgentActivityLog, never()).previewStarting(TASK_ID);
        // 준비 중 세션을 남기지 않는다 — 남기면 재시도의 새 세션과 겹쳐 서빙 단계가 깨진다
        verify(previewSessionService).markServeFailed(eq(TASK_ID), anyString());
    }

    /** API 루프에는 스킬이 붙지 않으므로 설정을 읽지도 않는다. */
    @Test
    void theToolLoopNeverAsksForSkills() {
        UserLimitExceededException stop = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "멈춤");
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any())).thenThrow(stop);

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC)).isSameAs(stop);

        verify(agentSkillService, never()).skillsFor(any());
    }

    /**
     * 계획 모델이 한국어 요청을 영어 지시로 옮겨도(2026-11-26 실측) 맺음말은 한국어로 — 승인 카드 문장(userSummary)의 말을
     * 지시 끝에 못박는다.
     */
    @Test
    void anEnglishInstructionForAKoreanRequestAsksForAKoreanSummary() {
        UserLimitExceededException stop = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "멈춤");
        org.mockito.ArgumentCaptor<String> instruction = org.mockito.ArgumentCaptor.forClass(String.class);
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), instruction.capture(), any(), any()))
                .thenThrow(stop);
        AgentStep step = new AgentStep(AgentType.CODE, Map.of(
                "instruction", "Create a new single-page project with a title and a button.",
                "userSummary", "\"진행 표시 확인\" 제목과 \"시작\" 버튼이 있는 페이지를 만듭니다"));

        assertThatThrownBy(() -> service.execute(step, AiProvider.CLAUDE_CODE, USER_ID, null, TASK_ID)).isSameAs(stop);

        assertThat(instruction.getValue())
                .startsWith("Create a new single-page project with a title and a button.")
                .contains("Write your closing summary for them in Korean, even though this instruction may be in another language.")
                .endsWith("so write those in Korean too.");
    }

    @Test
    void theFilesBeforeTheChangeAreKeptBeforeTheAgentTouchesThem() {
        // 변경 전후를 비교한 사람이 "되돌리기" 를 고를 수 있게, 에이전트가 고치기 전에 떠 둔다
        UserLimitExceededException stop = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "멈춤");
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), anyString(), any(), any()))
                .thenThrow(stop);
        AgentStep step = new AgentStep(AgentType.CODE, Map.of("instruction", "저장 버튼을 크게"));

        assertThatThrownBy(() -> service.execute(step, AiProvider.CLAUDE_CODE, USER_ID, null, TASK_ID)).isSameAs(stop);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(previewSnapshotService, codingAgentWorkspaceBridge);
        order.verify(previewSnapshotService).take(TASK_ID, CONTAINER_ID);
        order.verify(codingAgentWorkspaceBridge).run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), anyString(), any(), any());
    }

    @Test
    void aProjectWithoutARepositoryAdoptsItsLivePreviewBeforeTheContainerIsAcquired() {
        // 저장소가 없으면 앞 작업이 만든 앱은 프리뷰 컨테이너 안에만 있다. 새 빈 컨테이너가 아니라 그것을 이어 받는다
        Long projectId = 11L;
        com.example.dvely.project.domain.model.Project project = org.mockito.Mockito.mock(
                com.example.dvely.project.domain.model.Project.class);
        when(project.getSourceRepository()).thenReturn(null);
        when(projectRepository.findByIdAndOwnerUserId(projectId, USER_ID)).thenReturn(java.util.Optional.of(project));
        UserLimitExceededException stop = new UserLimitExceededException(
                ErrorCode.CODING_AGENT_CAPACITY_EXCEEDED, "멈춤");
        when(codingAgentWorkspaceBridge.run(eq(CONTAINER_ID), eq(USER_ID), eq(AiProvider.CLAUDE_CODE), anyString(), any(), any()))
                .thenThrow(stop);

        assertThatThrownBy(() -> service.execute(new AgentStep(AgentType.CODE, Map.of("instruction", "저장 버튼을 크게")),
                AiProvider.CLAUDE_CODE, USER_ID, projectId, TASK_ID)).isSameAs(stop);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(previewSessionService);
        order.verify(previewSessionService).adoptProjectPreview(TASK_ID);
        order.verify(previewSessionService).acquire(TASK_ID);
    }

    @Test
    void aProjectWithARepositoryDoesNotAdoptAndKeepsCloningFromIt() {
        Long projectId = 11L;
        com.example.dvely.project.domain.model.Project project = org.mockito.Mockito.mock(
                com.example.dvely.project.domain.model.Project.class);
        when(project.getSourceRepository()).thenReturn("owner/repo");
        when(projectRepository.findByIdAndOwnerUserId(projectId, USER_ID)).thenReturn(java.util.Optional.of(project));

        try {
            service.execute(new AgentStep(AgentType.CODE, Map.of("instruction", "x")),
                    AiProvider.CLAUDE_CODE, USER_ID, projectId, TASK_ID);
        } catch (RuntimeException ignored) {
            // 저장소 받기는 이 테스트의 목들로는 끝까지 가지 않는다. 이어 받지 않았는지만 본다
        }

        verify(previewSessionService, never()).adoptProjectPreview(anyString());
    }

    // ── write_file 결과가 모델에게 그대로 간다(#617) ─────────────────────────────

    @Test
    void aFailedWriteIsReportedToTheModelAsAFailure() {
        // 예전에는 exec 의 종료 코드를 보지 않아, 96KiB 를 넘는 파일이 실패해도 모델은 "파일 작성 완료" 를 받았다.
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn",
                        toolCall("call-1", "write_file", Map.of("path", "/workspace/app/src/App.jsx", "content", "x"))))
                .thenReturn(textResponse("완료했습니다."));
        when(containerFileWriter.write(CONTAINER_ID, "/workspace/app/src/App.jsx", "x"))
                .thenThrow(new ContainerFileWriteException("디렉터리를 만들지 못했습니다(/workspace/app/src, exit=20): denied"));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(serveReadyOr("exists"));

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        assertThat(capturedToolResultContent())
                .startsWith("파일 작성 실패: ")
                .contains("디렉터리를 만들지 못했습니다")
                .doesNotContain("완료");
    }

    @Test
    void anUnexpectedWriterErrorIsStillAFailureAndDoesNotEndTheRun() {
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn",
                        toolCall("call-1", "write_file", Map.of("path", "/workspace/app/a.js", "content", "SECRET_IN_MESSAGE"))))
                .thenReturn(textResponse("완료했습니다."));
        when(containerFileWriter.write(anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("SECRET_IN_MESSAGE"));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(serveReadyOr("exists"));

        CodeAgentService.CodeResult result = service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        assertThat(result.summary()).isEqualTo("완료했습니다.");
        assertThat(capturedToolResultContent())
                .isEqualTo("파일 작성 실패: 예상하지 못한 오류(IllegalStateException)");
    }

    @Test
    void aSuccessfulWriteReportsTheNormalizedPathItWrote() {
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn",
                        toolCall("call-1", "write_file", Map.of("path", "/workspace/app/./src/App.jsx", "content", "x"))))
                .thenReturn(textResponse("완료했습니다."));
        when(containerFileWriter.write(CONTAINER_ID, "/workspace/app/./src/App.jsx", "x"))
                .thenReturn("/workspace/app/src/App.jsx");
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(serveReadyOr("exists"));

        service.execute(step(), AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);

        assertThat(capturedToolResultContent()).isEqualTo("파일 작성 완료: /workspace/app/src/App.jsx");
    }

    // ── 로그에 파일 내용·비밀이 남지 않는다(#617) ─────────────────────────────────

    /** 로그 한 줄의 상한. 지시문 500자 + 고정 문구를 넉넉히 덮고, 4KB 파일 내용은 절대 못 들어간다. */
    private static final int LOG_LINE_MAX_CHARS = 1_000;
    private static final String SECRET = "qeploy-fake-secret-DO-NOT-LOG";

    @Test
    void writingA4KbEnvFileLogsItsPathAndLengthButNotItsContent() {
        String envFile = envFileOf(4_096);
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn",
                        toolCall("call-1", "write_file", Map.of("path", "/workspace/app/.env", "content", envFile))))
                .thenReturn(toolResponse("end_turn",
                        toolCall("call-2", "read_file", Map.of("path", "/workspace/app/.env"))))
                .thenReturn(textResponse("완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(invocation -> {
            String command = invocation.getArgument(1);
            if (command.startsWith("cat /workspace/app/.env")) {
                return envFile;
            }
            return command.contains("serve_ready") ? "serve_ready=yes" : "exists";
        });

        ListAppender<ILoggingEvent> logs = captureLogs();
        try {
            execute(AiProvider.ANTHROPIC);
        } finally {
            releaseLogs(logs);
        }

        List<String> lines = logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(lines).isNotEmpty();
        assertThat(lines).allSatisfy(line -> {
            assertThat(line).doesNotContain(SECRET);
            assertThat(line.length()).isLessThanOrEqualTo(LOG_LINE_MAX_CHARS);
        });
        assertThat(lines).anySatisfy(line -> assertThat(line)
                .contains("tool_call=write_file")
                .contains("path=/workspace/app/.env")
                .contains("content=" + envFile.length() + "자"));
        assertThat(lines).anySatisfy(line -> assertThat(line)
                .contains("tool_call=read_file")
                .contains("result=(" + envFile.length() + "자)"));
    }

    @Test
    void aLongInstructionIsLoggedClippedWithItsTotalLength() {
        String instruction = "가".repeat(3_000) + SECRET;
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(textResponse("완료했습니다."));
        when(dockerService.exec(eq(CONTAINER_ID), anyString())).thenAnswer(serveReadyOr("exists"));

        ListAppender<ILoggingEvent> logs = captureLogs();
        try {
            service.execute(new AgentStep(AgentType.CODE, Map.of("instruction", instruction)),
                    AiProvider.ANTHROPIC, USER_ID, null, TASK_ID);
        } finally {
            releaseLogs(logs);
        }

        List<String> lines = logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(lines).allSatisfy(line -> {
            assertThat(line).doesNotContain(SECRET);
            assertThat(line.length()).isLessThanOrEqualTo(LOG_LINE_MAX_CHARS);
        });
        assertThat(lines).anySatisfy(line -> assertThat(line)
                .contains("실행 시작")
                .contains("(" + instruction.length() + "자)"));
    }

    @Test
    void theFailureTraceShownToTheUserDoesNotCarryFileContent() {
        // 반복 한도에 걸리면 최근 tool 호출 목록이 사용자에게 로그 발췌로 보인다. 예전에는 input 의 앞
        // 120자를 그대로 실어 write_file 이면 파일 내용 앞부분이 들어갔다.
        String envFile = "OPENAI_API_KEY=" + SECRET + "\n";
        when(claudeToolPort.completeWithTools(anyString(), anyList(), anyList(), any()))
                .thenReturn(toolResponse("end_turn",
                        toolCall("call-1", "write_file", Map.of("path", "/workspace/app/.env", "content", envFile))));

        assertThatThrownBy(() -> execute(AiProvider.ANTHROPIC))
                .isInstanceOfSatisfying(CodeAgentExecutionException.class, exception ->
                        assertThat(exception.logExcerpt())
                                .contains("write_file path=/workspace/app/.env content=" + envFile.length() + "자")
                                .doesNotContain(SECRET));
    }

    private static String envFileOf(int size) {
        StringBuilder file = new StringBuilder("OPENAI_API_KEY=" + SECRET + "\n");
        while (file.length() < size) {
            file.append("# filler line to reach a realistic file size\n");
        }
        return file.substring(0, size);
    }

    private ListAppender<ILoggingEvent> captureLogs() {
        Logger logger = (Logger) LoggerFactory.getLogger(CodeAgentService.class);
        logger.setLevel(Level.DEBUG);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private void releaseLogs(ListAppender<ILoggingEvent> appender) {
        Logger logger = (Logger) LoggerFactory.getLogger(CodeAgentService.class);
        logger.detachAppender(appender);
        logger.setLevel(null);
    }

    private CodeAgentService.CodeResult execute(AiProvider provider) {
        return service.execute(step(), provider, USER_ID, null, TASK_ID);
    }

    private AgentStep step() {
        return new AgentStep(AgentType.CODE, Map.of("instruction", "투두 앱을 만들어줘"));
    }

    private PreviewSessionInfo previewSession() {
        return new PreviewSessionInfo(
                "session-1", USER_ID, null, 21L, TASK_ID, CONTAINER_ID, "172.18.0.2",
                "http://localhost:8080/api/v1/previews/session-1/token/", LocalDateTime.now().plusMinutes(30)
        );
    }

    private ToolCall toolCall(String id, String name, Map<String, Object> input) {
        return new ToolCall(id, name, input);
    }

    private LlmToolResponse toolResponse(String stopReason, ToolCall call) {
        Map<String, Object> block = Map.of(
                "type", "tool_use", "id", call.id(), "name", call.name(), "input", call.input()
        );
        return new LlmToolResponse(List.of(call), List.of(block), stopReason);
    }

    private LlmToolResponse openAiToolResponse(String finishReason, ToolCall call) {
        Map<String, Object> message = Map.of("role", "assistant", "tool_calls", List.of(Map.of("id", call.id())));
        return new LlmToolResponse(List.of(call), List.of(message), finishReason);
    }

    /** The OpenAI-shaped "done, here is the answer" turn: an assistant message, no tool_calls. */
    private LlmToolResponse openAiTextResponse(String text) {
        return new LlmToolResponse(
                List.of(), List.of(Map.of("role", "assistant", "content", text)), "stop"
        );
    }

    private LlmToolResponse textResponse(String text) {
        return new LlmToolResponse(
                List.of(), List.of(Map.of("type", "text", "text", text)), "end_turn"
        );
    }

    /**
     * Content of the tool_result the loop fed back for the tool call it made in round 1 — i.e.
     * what the model actually gets to see about that call.
     *
     * <p>Found by scanning rather than by call index: the loop appends to and re-sends a single
     * list instance, so every captured argument aliases the same (final) transcript.</p>
     */
    private String capturedToolResultContent() {
        ArgumentCaptor<List<Map<String, Object>>> captor = ArgumentCaptor.forClass(List.class);
        verify(claudeToolPort, times(2))
                .completeWithTools(anyString(), captor.capture(), any(), any());
        List<Map<String, Object>> transcript = captor.getValue();
        for (Map<String, Object> message : transcript) {
            if (!(message.get("content") instanceof List<?> blocks)) {
                continue;
            }
            for (Object block : blocks) {
                if (block instanceof Map<?, ?> map && "tool_result".equals(map.get("type"))) {
                    return (String) map.get("content");
                }
            }
        }
        throw new AssertionError("tool_result 메시지를 찾지 못했습니다: " + transcript);
    }
}
