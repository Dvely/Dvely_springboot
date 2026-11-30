package com.example.dvely.preview.application.service;

import com.example.dvely.agent.infrastructure.docker.ContainerPaths;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import com.example.dvely.preview.domain.value.PreviewRuntimeType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 클론된 프로젝트 내용을 컨테이너 안에서 들여다보고 런타임 타입 기본값을 추정한다. 어디까지나
 * "명시 설정이 없을 때의 기본값"이라, 사용자가 설정으로 언제든 덮어쓴다.
 *
 * <ul>
 *   <li>build.gradle / pom.xml 있음 → JAVA_FULLSTACK
 *   <li>package.json 에 start 스크립트가 있고, 서버라는 표시가 하나라도 있으면 → NODE_SERVER
 *       (표시는 {@link #looksLikeNodeServer(String)})
 *   <li>그 외 → STATIC (지금까지의 기본 동작)
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PreviewRuntimeDetector {

    /** 컨테이너 안 앱 경로. 값은 {@link ContainerPaths#APP_DIR} 하나에서 온다. */
    private static final String APP_DIR = ContainerPaths.APP_DIR;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 알려진 Node 서버 프레임워크. dependencies·devDependencies 어느 쪽에 있어도 서버로 본다. */
    private static final Set<String> SERVER_FRAMEWORKS = Set.of(
            "next", "express", "koa", "fastify", "@nestjs/core", "hapi", "@hapi/hapi");

    /**
     * 브라우저 번들에는 들어갈 수 없는 DB 드라이버·ORM. 앱이 실행 중에 쓰는 {@code dependencies} 에
     * 있을 때만 본다 — 정적 SPA 가 개발용 스크립트 때문에 devDependencies 에 둔 것까지 서버로 보지 않게.
     */
    private static final Set<String> SERVER_DATA_LIBRARIES = Set.of(
            "mysql2", "mysql", "pg", "postgres", "mongodb", "mongoose", "@prisma/client",
            "sequelize", "typeorm", "knex", "better-sqlite3", "sqlite3", "drizzle-orm");

    /**
     * start 가 Node 로 파일을 직접 실행한다: {@code node server.js}, {@code NODE_ENV=production node server.js},
     * {@code node -r dotenv/config src/index.js}, {@code tsc && node dist/index.js}, {@code tsx server.ts}.
     * 정적 SPA 의 start({@code vite}, {@code react-scripts start}, {@code serve -s dist})는 걸리지 않는다.
     * {@code node node_modules/...} 는 도구 실행이라 뺀다.
     */
    private static final Pattern RUNS_NODE_FILE = Pattern.compile(
            "(?:^|[\\s;&|(])(?:node|nodemon|tsx|ts-node|bun)\\s+"
                    + "(?:[^\\s;&|]+\\s+)*?"
                    + "(?!node_modules/)[^\\s;&|-][^\\s;&|]*\\.(?:c|m)?[jt]s(?=$|[\\s;&|)])");

    private final DockerContainerService dockerService;

    public PreviewRuntimeType detect(String containerId) {
        if (fileExists(containerId, APP_DIR + "/build.gradle")
                || fileExists(containerId, APP_DIR + "/build.gradle.kts")
                || fileExists(containerId, APP_DIR + "/pom.xml")) {
            return PreviewRuntimeType.JAVA_FULLSTACK;
        }
        String packageJson = dockerService.exec(containerId,
                "cat " + APP_DIR + "/package.json 2>/dev/null || true");
        if (looksLikeNodeServer(packageJson)) {
            return PreviewRuntimeType.NODE_SERVER;
        }
        return PreviewRuntimeType.STATIC;
    }

    private boolean fileExists(String containerId, String path) {
        return "yes".equals(dockerService.exec(containerId,
                "[ -f " + path + " ] && echo yes || echo no").trim());
    }

    /**
     * start 스크립트가 있고 다음 가운데 하나면 앱이 스스로 서버를 띄운다고 본다.
     *
     * <ul>
     *   <li>알려진 서버 프레임워크({@link #SERVER_FRAMEWORKS})
     *   <li>서버에서만 쓰는 DB 드라이버·ORM({@link #SERVER_DATA_LIBRARIES})
     *   <li>start 가 Node 로 파일을 직접 실행({@link #RUNS_NODE_FILE})
     * </ul>
     *
     * <p>예전에는 프레임워크만 봤다. 그래서 에이전트가 {@code node:http} + {@code mysql2} 로 쓴 주문 서버가
     * STATIC 으로 떠서, {@code npx serve -s dist} 가 {@code POST /api/orders} 에도 index.html 을 돌려줬다(#733).
     * JSON 을 문자열 grep 하지 않고 파싱해 주석·이름 부분일치 오탐을 피한다.</p>
     */
    static boolean looksLikeNodeServer(String packageJson) {
        if (packageJson == null || packageJson.isBlank()) {
            return false;
        }
        JsonNode root;
        try {
            root = JSON.readTree(packageJson);
        } catch (JsonProcessingException exception) {
            return false;
        }
        if (root == null || !root.isObject()) {
            return false;
        }
        JsonNode start = root.path("scripts").path("start");
        if (!start.isTextual() || start.asText().isBlank()) {
            return false;
        }
        Set<String> runtimeDeps = fieldNames(root.path("dependencies"));
        Set<String> allDeps = new HashSet<>(runtimeDeps);
        allDeps.addAll(fieldNames(root.path("devDependencies")));

        return SERVER_FRAMEWORKS.stream().anyMatch(allDeps::contains)
                || SERVER_DATA_LIBRARIES.stream().anyMatch(runtimeDeps::contains)
                || RUNS_NODE_FILE.matcher(start.asText()).find();
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new HashSet<>();
        if (node.isObject()) {
            node.fieldNames().forEachRemaining(names::add);
        }
        return names;
    }
}
