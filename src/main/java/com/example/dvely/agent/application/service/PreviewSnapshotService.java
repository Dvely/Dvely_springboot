package com.example.dvely.agent.application.service;

import com.example.dvely.agent.infrastructure.docker.ContainerPaths;
import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * CODE 가 프리뷰를 고치기 직전의 앱 파일을 떠 둔다 — 변경 전후를 비교한 사람이 "되돌리기" 를 고를 수 있게.
 *
 * <p>저장소가 없는 프로젝트에는 되돌아갈 커밋이 없다. 에이전트가 고친 파일은 프리뷰 컨테이너 안에만 있고,
 * 사람이 바뀐 화면을 보고 아니다 싶어도 돌아갈 곳이 없었다. 저장소가 있는 프로젝트는 결과 승인의 거절이
 * 프리뷰 브랜치를 되돌리므로 이것을 쓰지 않는다({@link PreviewRevertService}).</p>
 *
 * <p>무엇을: {@code /workspace/app} 에서 {@code node_modules}·{@code .git} 을 뺀 파일(코딩 에이전트 브리지가
 * 나르는 것과 같다). 어디에: 서버 디스크의 작업별 디렉터리(사용자 코드라 0700). 얼마나: {@link #KEEP} — 프리뷰가
 * 승인 대기로 붙들리는 시간과 비슷하게 잡는다. 빈 작업 공간(처음 만들기)은 되돌릴 것이 없어 뜨지 않는다.
 * 실패해도 작업은 계속한다 — 이것은 덤이다.</p>
 */
@Slf4j
@Component
public class PreviewSnapshotService {

    static final Duration KEEP = Duration.ofHours(6);
    /** 이보다 많으면 뜨지 않는다. 프리뷰 앱으로는 이미 비정상적으로 큰 트리다 */
    static final long MAX_FILES = 5000;
    private static final Set<String> NOT_KEPT = Set.of("node_modules", ".git");
    private static final String CONTAINER_FILE = ".container";
    private static final Pattern TASK_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final String APP_NAME = ContainerPaths.APP_DIR.substring(ContainerPaths.APP_DIR.lastIndexOf('/') + 1);
    private static final String APP_PARENT = ContainerPaths.APP_DIR.substring(0, ContainerPaths.APP_DIR.lastIndexOf('/'));

    private final DockerContainerService dockerService;
    private final Path root;
    private final Clock clock;

    @Autowired
    public PreviewSnapshotService(DockerContainerService dockerService,
                                  @Value("${qeploy.preview.snapshot-dir:}") String dir) {
        this(dockerService,
                dir == null || dir.isBlank()
                        ? Path.of(System.getProperty("java.io.tmpdir"), "qeploy-preview-snapshots")
                        : Path.of(dir),
                Clock.systemUTC());
    }

    PreviewSnapshotService(DockerContainerService dockerService, Path root, Clock clock) {
        this.dockerService = dockerService;
        this.root = root;
        this.clock = clock;
    }

    /**
     * 컨테이너의 지금 앱 파일을 이 작업의 "고치기 전" 으로 떠 둔다.
     *
     * @return 떠 뒀으면 true. 빈 작업 공간·너무 큰 트리·실패면 false
     */
    public boolean take(String taskId, String containerId) {
        Optional<Path> dir = dirOf(taskId);
        if (dir.isEmpty() || containerId == null || containerId.isBlank()) {
            return false;
        }
        try {
            sweep();
            deleteTree(dir.get());
            Files.createDirectories(dir.get());
            restrict(dir.get());
            long files = dockerService.copyDirectoryFromContainer(
                    containerId, ContainerPaths.APP_DIR, dir.get(), NOT_KEPT);
            if (files == 0 || files > MAX_FILES) {
                deleteTree(dir.get());
                log.info("[PreviewSnapshot] 뜨지 않음 | taskId={} files={}", taskId, files);
                return false;
            }
            Files.writeString(dir.get().resolve(CONTAINER_FILE), containerId, StandardCharsets.UTF_8);
            log.info("[PreviewSnapshot] 고치기 전 파일을 떠 둠 | taskId={} files={}", taskId, files);
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("[PreviewSnapshot] 뜨지 못함(작업은 계속) | taskId={} {}", taskId, e.toString());
            dir.ifPresent(PreviewSnapshotService::deleteQuietly);
            return false;
        }
    }

    /** 떠 둔 것을 뜬 컨테이너. 없거나 기한이 지났으면 빈 값 */
    public Optional<String> containerOf(String taskId) {
        return dirOf(taskId)
                .filter(dir -> Files.isRegularFile(dir.resolve(CONTAINER_FILE)) && Files.isDirectory(dir.resolve(APP_NAME)))
                .filter(dir -> !expired(dir))
                .flatMap(dir -> {
                    try {
                        return Optional.of(Files.readString(dir.resolve(CONTAINER_FILE), StandardCharsets.UTF_8).strip());
                    } catch (IOException e) {
                        return Optional.empty();
                    }
                });
    }

    /**
     * 떠 둔 파일로 컨테이너의 앱을 되돌린다. {@code node_modules}·{@code .git} 은 그대로 둔다 — 떠 두지 않았고,
     * 의존성은 부르는 쪽이 다시 맞춘다. 덮어쓰기가 아니라 비우고 넣는다: 에이전트가 새로 만든 파일이 남으면
     * 되돌린 앱이 그 파일과 함께 빌드된다.
     *
     * @throws IllegalStateException 떠 둔 것이 없거나 다른 컨테이너의 것일 때
     */
    public void restore(String taskId, String containerId) {
        String recorded = containerOf(taskId)
                .orElseThrow(() -> new IllegalStateException("되돌릴 수 있는 변경 전 파일이 없습니다(보관 기간이 지났을 수 있습니다)."));
        if (!recorded.equals(containerId)) {
            throw new IllegalStateException("그 뒤로 프리뷰가 새로 떠서 되돌릴 수 없습니다.");
        }
        Path dir = dirOf(taskId).orElseThrow();
        dockerService.exec(containerId,
                "find " + ContainerPaths.APP_DIR + " -mindepth 1 -maxdepth 1 "
                        + "-not -name node_modules -not -name .git -exec rm -rf {} +");
        dockerService.copyDirectoryToContainer(containerId, dir.resolve(APP_NAME), APP_PARENT);
        log.info("[PreviewSnapshot] 변경 전으로 되돌림 | taskId={}", taskId);
    }

    /** 기한이 지난 것을 지운다. 뜰 때마다 한 번 */
    void sweep() {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory).filter(this::expired).forEach(PreviewSnapshotService::deleteQuietly);
        } catch (IOException e) {
            log.debug("[PreviewSnapshot] 정리 실패 {}", e.toString());
        }
    }

    private boolean expired(Path dir) {
        try {
            Instant modified = Files.getLastModifiedTime(dir).toInstant();
            return modified.plus(KEEP).isBefore(clock.instant());
        } catch (IOException e) {
            return true;
        }
    }

    private Optional<Path> dirOf(String taskId) {
        if (taskId == null || !TASK_ID.matcher(taskId).matches()) {
            return Optional.empty();
        }
        return Optional.of(root.resolve(taskId));
    }

    private void restrict(Path dir) {
        // 사용자 코드다. 여러 계정이 쓰는 호스트에서 다른 계정이 읽지 못하게
        dir.toFile().setReadable(false, false);
        dir.toFile().setReadable(true, true);
        dir.toFile().setExecutable(false, false);
        dir.toFile().setExecutable(true, true);
        root.toFile().setReadable(false, false);
        root.toFile().setReadable(true, true);
        root.toFile().setExecutable(false, false);
        root.toFile().setExecutable(true, true);
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void deleteQuietly(Path dir) {
        try {
            deleteTree(dir);
        } catch (IOException e) {
            log.debug("[PreviewSnapshot] 지우지 못함 {} {}", dir, e.toString());
        }
    }
}
