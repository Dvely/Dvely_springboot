package com.example.dvely.preview.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.preview.domain.value.PreviewRuntimeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 저장된 설정이 없을 때 프리뷰를 서버로 띄울지 정적으로 띄울지 가르는 규칙(#733).
 * 실제 컨테이너 파일로 읽는 것은 {@code PreviewBackendRuntimeIntegrationTest}(Docker)가 본다.
 */
class PreviewRuntimeDetectorTest {

    @Test
    void plainNodeHttpServerWithMysqlIsNodeServer() {
        // #733 의 실제 앱(에이전트가 쓴 "오늘의 커피") 그대로
        String cafe = """
                {
                  "name": "today-coffee",
                  "type": "module",
                  "scripts": {
                    "dev": "node server.js",
                    "build": "vite build",
                    "start": "NODE_ENV=production node server.js",
                    "preview": "npm run build && NODE_ENV=production node server.js"
                  },
                  "dependencies": { "mysql2": "^3.11.0" },
                  "devDependencies": { "vite": "^5.4.0" }
                }
                """;
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(cafe)).isTrue();
    }

    @Test
    void knownFrameworkIsNodeServerEvenInDevDependencies() {
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"start\":\"next start\"},\"dependencies\":{\"next\":\"15\"}}")).isTrue();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"start\":\"ts-node-dev src/main\"},\"devDependencies\":{\"express\":\"^4\"}}"))
                .isTrue();
    }

    @Test
    void serverOnlyDataLibraryCountsOnlyAsRuntimeDependency() {
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"start\":\"npm run serve\"},\"dependencies\":{\"pg\":\"^8\"}}")).isTrue();
        // 정적 SPA 가 개발용 스크립트 때문에 devDependencies 에 둔 드라이버는 서버 표시가 아니다
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"start\":\"vite\"},\"devDependencies\":{\"vite\":\"5\",\"pg\":\"^8\"}}")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "node server.js",
            "NODE_ENV=production node server.js",
            "cross-env NODE_ENV=production node ./server/index.mjs",
            "node --watch server.js",
            "node -r dotenv/config src/index.js",
            "tsc && node dist/index.js",
            "tsx server.ts",
            "nodemon app.cjs",
            "bun src/server.ts"
    })
    void startThatRunsAFileWithNodeIsNodeServer(String start) {
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(pkg(start))).as(start).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "vite",
            "vite preview",
            "react-scripts start",
            "serve -s dist",
            "http-server dist -p 3000",
            "node node_modules/vite/bin/vite.js",
            "bun run dev",
            "node --version",
            "node config.json"
    })
    void staticSpaStartStaysStatic(String start) {
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(pkg(start))).as(start).isFalse();
    }

    @Test
    void noStartScriptOrBrokenPackageJsonStaysStatic() {
        // start 가 없으면 서버를 띄울 명령이 없다 — 드라이버가 있어도 정적
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"build\":\"vite build\"},\"dependencies\":{\"mysql2\":\"^3\"}}")).isFalse();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"start\":\"\"},\"dependencies\":{\"express\":\"^4\"}}")).isFalse();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(
                "{\"scripts\":{\"start\":42},\"dependencies\":{\"express\":\"^4\"}}")).isFalse();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer("{ not json")).isFalse();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer("[]")).isFalse();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer("")).isFalse();
        assertThat(PreviewRuntimeDetector.looksLikeNodeServer(null)).isFalse();
    }

    @Test
    void detectReadsPackageJsonFromTheContainer() {
        DockerContainerService docker = mock(DockerContainerService.class);
        when(docker.exec(eq("c1"), anyString())).thenAnswer(inv -> {
            String command = inv.getArgument(1);
            if (command.startsWith("[ -f ")) {
                return "no\n";
            }
            if (command.startsWith("cat ") && command.contains("/package.json")) {
                return pkg("NODE_ENV=production node server.js") + "\n";
            }
            return "";
        });

        assertThat(new PreviewRuntimeDetector(docker).detect("c1")).isEqualTo(PreviewRuntimeType.NODE_SERVER);
    }

    @Test
    void detectWithoutPackageJsonIsStatic() {
        DockerContainerService docker = mock(DockerContainerService.class);
        when(docker.exec(eq("c1"), anyString())).thenAnswer(inv ->
                ((String) inv.getArgument(1)).startsWith("[ -f ") ? "no\n" : "");

        assertThat(new PreviewRuntimeDetector(docker).detect("c1")).isEqualTo(PreviewRuntimeType.STATIC);
    }

    private static String pkg(String start) {
        return "{\"scripts\":{\"start\":\"" + start + "\",\"build\":\"vite build\"},"
                + "\"devDependencies\":{\"vite\":\"^5\"}}";
    }
}
