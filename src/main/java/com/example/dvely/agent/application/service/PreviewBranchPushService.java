package com.example.dvely.agent.application.service;

import com.example.dvely.agent.infrastructure.docker.ContainerPaths;
import com.example.dvely.agent.infrastructure.docker.ContainerGitCredentials;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Pushes a Docker container's working tree to the {@code preview} branch of a GitHub repository.
 * Extracted from {@link DeployAgentService} (design D10, Track Z #56) so the result-approval gate
 * (which must push the CODE step's output to {@code preview} the moment it decides to hold a task
 * for RESULT approval — before the DEPLOY step ever runs) and the DEPLOY step's own push can share
 * one implementation instead of maintaining the git/credential/.gitignore sequence twice.
 * <p>
 * Behavior is unchanged from the code this was extracted from: git is installed on demand, a
 * short-lived credential file is written (never logged), and the push is commit-if-changed
 * (idempotent — re-running with no working-tree changes is a no-op push of the existing HEAD).
 */
@Service
@RequiredArgsConstructor
public class PreviewBranchPushService {

    private static final Pattern REPOSITORY_NAME =
            Pattern.compile("[A-Za-z0-9-]+/[A-Za-z0-9._-]+");

    private final DockerContainerService dockerService;
    private final ContainerGitCredentials gitCredentials;
    private final ServerPreviewBranch serverPreviewBranch;
    private final AgentCommitMessage commitMessage;

    /**
     * @param isNew 이 컨테이너에 재사용할 .git 이 없어 새로 init 해야 하면 true. 시작용 .gitignore 를
     *              쓴다. 원격 저장소를 방금 만들었는지와는 무관하다. false 면 이전 clone 으로 생긴
     *              .git 을 그대로 쓴다(CodeAgentService.prepareProjectInContainer).
     */
    public void push(String containerId,
                     String userToken,
                     String username,
                     String repoFullName,
                     boolean isNew,
                     String taskId) {
        // 서버 측 git(#523)이 켜져 있으면 컨테이너 git 을 쓰지 않는다. 보호 경로 변경은 승인 없이 올리지 않는다.
        if (serverPreviewBranch.enabled()) {
            serverPreviewBranch.publish(containerId, userToken, username, repoFullName, taskId, isNew,
                    java.util.Optional.empty(), false);
            return;
        }
        // apk 는 이미 git 이 있거나 이미지가 alpine 이 아닐 수 있어 실패를 허용한다. 정말 git 이
        // 없으면 아래 strict 명령들이 대신 드러낸다.
        dockerService.installPackages(containerId, "git");
        dockerService.exec(containerId, "git config --global user.email 'agent@qeploy.com'");
        dockerService.exec(containerId, "git config --global user.name 'Qeploy Agent'");

        requireAppDir(containerId);

        // 자격은 인증이 필요한 두 명령(fetch·push)에만 붙는다 (#413). 파일을 두지 않으므로 같은
        // 컨테이너에서 도는 앱 코드·npm 의존성이 읽을 경로가 없다.
        pushToPreview(containerId, username, userToken, repoFullName, isNew, taskId);
    }

    private void pushToPreview(String containerId, String username, String userToken,
                               String repoFullName, boolean isNew, String taskId) {

        String remoteUrl = githubUrl(repoFullName);
        boolean hasGit = "yes".equals(
                dockerService.exec(containerId, "[ -d " + ContainerPaths.APP_DIR + "/.git ] && echo yes || echo no").trim());

        if (!hasGit) {
            if (isNew) writeGitignore(containerId);
            execOrThrow(containerId, ContainerPaths.inApp("git init -b preview"), "git init");
            execOrThrow(containerId, ContainerPaths.inApp("git remote add origin " + remoteUrl), "git remote add");
            // 원격에 이미 preview 가 있으면 그 커밋을 부모로 삼는다. 저장소를 연결할 때
            // preparePreviewBranch 가 기본 브랜치 HEAD 에서 preview 를 갈라두기 때문에, 갓 init 한
            // 로컬 히스토리를 그대로 올리면 두 히스토리에 공통 조상이 없어 push 가 거부된다.
            // --soft 라서 작업 트리와 인덱스는 건드리지 않고 HEAD 만 원격 끝으로 옮긴다.
            gitCredentials.exec(containerId, username, userToken,
                    ContainerPaths.inApp("(git fetch " + remoteUrl + " preview 2>/dev/null "
                            + "&& git reset --soft FETCH_HEAD) || true"));
        } else {
            execOrThrow(containerId, ContainerPaths.inApp("git remote set-url origin " + remoteUrl), "git remote set-url");
            execOrThrow(containerId, ContainerPaths.inApp("git checkout -B preview"), "git checkout -B preview");
        }

        execOrThrow(containerId, ContainerPaths.inApp("git add -A"), "git add");
        // 변경이 없으면 git diff --cached --quiet 가 0 으로 끝나 커밋을 건너뛴다. 변경이 있으면
        // 1 을 주고 커밋이 돌며, 그 커밋이 실패하면 전체가 0 이 아니다 — 그대로 실패로 본다.
        execOrThrow(containerId, ContainerPaths.inApp("git diff --cached --quiet || " + commitCommand(taskId)),
                "git commit");
        // remote 이름이 아니라 URL 로 보낸다. 인증 호출이 컨테이너 안 remote 설정을 따르지 않게 한다.
        execAuthedOrThrow(containerId, username, userToken,
                ContainerPaths.inApp("git push " + remoteUrl + " HEAD:refs/heads/preview"), "git push");
    }

    /**
     * 메시지는 계획 요약에서 온 문장이라(#599) 셸 문자열에 그대로 넣지 않는다. 작은따옴표 하나로 명령이 깨지고
     * {@code $(...)} 는 컨테이너에서 실행된다. base64 로 바꿔 넘기고 컨테이너에서 풀어 표준 입력으로 준다 —
     * base64 글자({@code A-Z a-z 0-9 + / =})는 셸이 해석하지 않는다. 앱 컨테이너는 모두 node:20-alpine 이라
     * busybox {@code base64} 가 있다. 풀기에 실패하면 git 이 빈 메시지로 커밋을 거부해 실패로 드러난다.
     */
    private String commitCommand(String taskId) {
        String encoded = Base64.getEncoder()
                .encodeToString(commitMessage.forTask(taskId).getBytes(StandardCharsets.UTF_8));
        return "(printf %s '" + encoded + "' | base64 -d | git commit -F -)";
    }

    /** 저장소 이름이 셸·URL 에 그대로 들어가므로 GitHub 이름 규칙 밖의 문자는 받지 않는다. */
    static String githubUrl(String repoFullName) {
        if (repoFullName == null || !REPOSITORY_NAME.matcher(repoFullName).matches()) {
            throw new IllegalArgumentException("저장소 이름 형식이 올바르지 않습니다: " + repoFullName);
        }
        return "https://github.com/" + repoFullName + ".git";
    }

    /**
     * 실패하면 던진다.
     *
     * push 가 실패해도 조용히 넘어가던 것이 이 메서드가 생긴 이유다. DockerContainerService#exec
     * 은 종료 코드를 읽지 않아 인증 실패든 보호 브랜치든 그냥 문자열이 돌아왔고, 호출자는
     * 성공으로 알고 다음으로 갔다. 그 결과 감사 로그에는 PREVIEW_BRANCH_PUSHED 가 성공으로 남고,
     * 사용자에게는 "작업물을 preview 브랜치에 올렸습니다 — 프리뷰가 만료돼도 코드는 남습니다"가
     * 표시된다. 실제로는 아무것도 올라가지 않았고, 컨테이너가 만료되면 작업물은 사라진다.
     *
     * 예외 메시지에는 명령 전문을 넣지 않는다. 이 클래스는 자격 증명을 다루고, 그 명령줄이
     * 로그나 사용자 화면으로 흘러가면 안 된다 — 어떤 단계였는지와 git 이 남긴 출력만 남긴다.
     */
    /**
     * 자격이 필요한 git 명령. 실패하면 {@link #execOrThrow} 와 같은 방식으로 던진다.
     *
     * <p>{@code push} 는 인증 실패·보호 브랜치·머지 충돌로 실제로 던지는 자리다. 자격을 붙이는
     * 것과 실패를 전달하는 것이 둘 다 필요해서 별 메서드로 둔다.</p>
     */
    private void execAuthedOrThrow(String containerId, String username, String userToken,
                                   String command, String step) {
        throwIfFailed(gitCredentials.exec(containerId, username, userToken, command), step);
    }

    private void execOrThrow(String containerId, String command, String step) {
        throwIfFailed(dockerService.execWithExitCode(containerId, command), step);
    }

    private void throwIfFailed(DockerContainerService.ExecResult result, String step) {
        if (result.succeeded()) {
            return;
        }
        String output = result.output() == null ? "" : result.output().trim();
        String tail = output.length() > 500 ? output.substring(output.length() - 500) : output;
        throw new IllegalStateException(
                "preview 브랜치에 올리지 못했습니다(" + step + ", exitCode=" + result.exitCode() + "): " + tail);
    }

    /**
     * /workspace/app 이 없으면 여기서 끝낸다. 없으면 첫 {@code cd} 가
     * {@code sh: cd: can't cd to /workspace/app} 로 죽는데, 그 문구는 "git init 이 실패했다"로
     * 보고돼 원인이 코드 에이전트가 파일을 엉뚱한 곳에 썼다는 사실을 가린다.
     *
     * <p>실제로 그렇게 한 번 막혔다(2026-09-07 dev, project 45): 프레임워크 없는 vanilla 요청이라
     * 스캐폴더가 돌지 않았고 — {@code app} 디렉터리를 만들어 주는 것이 스캐폴더뿐이었다 —
     * 코드 에이전트가 {@code /workspace} 루트에 index.html 을 썼다. 프리뷰는 index.html 을 찾아
     * 다니는 폴백이 있어 멀쩡히 떴고, 그래서 push 단계에 와서야 드러났다.</p>
     *
     * <p>여기서 {@code /workspace} 로 폴백하지 않는 이유: 무엇을 올릴지 짐작해서 올리는 것보다
     * 멈추는 편이 낫다. 사용자의 저장소에 잘못된 트리가 올라가면 되돌리기가 훨씬 비싸다.</p>
     */
    private void requireAppDir(String containerId) {
        String exists = dockerService.exec(
                containerId, "[ -d " + ContainerPaths.APP_DIR + " ] && echo yes || echo no").trim();
        if (!"yes".equals(exists)) {
            String found = dockerService.exec(
                    containerId, "ls -A /workspace 2>/dev/null | head -20").trim();
            throw new IllegalStateException(
                    "작업물이 " + ContainerPaths.APP_DIR + " 에 없어 저장소에 올리지 못했습니다. "
                            + "코드 에이전트가 다른 경로에 파일을 만든 것으로 보입니다. "
                            + "/workspace 내용: " + (found.isEmpty() ? "(비어 있음)" : found));
        }
    }

    private void writeGitignore(String containerId) {
        writeDefaultGitignore(dockerService, containerId);
    }

    /** 새 저장소의 시작용 .gitignore. 서버 측 경로(ServerPreviewBranch)도 같은 내용을 쓴다. */
    static void writeDefaultGitignore(DockerContainerService dockerService, String containerId) {
        String content = "node_modules/\ndist/\nbuild/\nout/\n.env\n.env.local\n";
        String b64     = Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8));
        dockerService.exec(containerId,
                "node -e \"require('fs').writeFileSync('" + ContainerPaths.APP_DIR + "/.gitignore', Buffer.from('" + b64 + "', 'base64').toString('utf8'))\"");
    }
}
