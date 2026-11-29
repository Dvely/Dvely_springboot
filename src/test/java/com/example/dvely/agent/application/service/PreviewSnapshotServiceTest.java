package com.example.dvely.agent.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.dvely.agent.infrastructure.docker.DockerContainerService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/**
 * 변경 전 파일 떠 두기·되돌리기. 도커는 목이고, 디스크는 실제 임시 디렉터리다.
 */
class PreviewSnapshotServiceTest {

    private static final String TASK = "task-1";
    private static final String CONTAINER = "container-1";

    @TempDir
    Path root;

    private DockerContainerService docker;
    private Instant now;
    private PreviewSnapshotService service;

    @BeforeEach
    void setUp() {
        docker = mock(DockerContainerService.class);
        // 디렉터리 시각은 실제 시계로 찍히므로 기준도 지금이다
        now = Instant.now();
        service = new PreviewSnapshotService(docker, root, Clock.fixed(now, ZoneOffset.UTC));
    }

    /** 도커가 컨테이너의 /workspace/app 을 dest/app 아래로 꺼낸 것처럼 */
    private void containerHas(String... files) {
        when(docker.copyDirectoryFromContainer(eq(CONTAINER), eq("/workspace/app"), any(Path.class), anySet()))
                .thenAnswer(invocation -> {
                    Path dest = invocation.getArgument(2);
                    for (String file : files) {
                        Path target = dest.resolve("app").resolve(file);
                        Files.createDirectories(target.getParent());
                        Files.writeString(target, file);
                    }
                    return (long) files.length;
                });
    }

    @Test
    void 고치기_전_앱을_node_modules_와_git_없이_떠_두고_되돌릴_때_그대로_넣는다() {
        containerHas("index.html", "styles.css");

        assertThat(service.take(TASK, CONTAINER)).isTrue();
        assertThat(service.containerOf(TASK)).contains(CONTAINER);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<String>> skipped = ArgumentCaptor.forClass(Set.class);
        verify(docker).copyDirectoryFromContainer(eq(CONTAINER), eq("/workspace/app"), any(Path.class), skipped.capture());
        assertThat(skipped.getValue()).containsExactlyInAnyOrder("node_modules", ".git");

        service.restore(TASK, CONTAINER);

        // 덮어쓰기가 아니라 비우고 넣는다. 의존성과 저장소 정보는 남긴다
        ArgumentCaptor<String> clear = ArgumentCaptor.forClass(String.class);
        verify(docker).exec(eq(CONTAINER), clear.capture());
        assertThat(clear.getValue()).contains("/workspace/app -mindepth 1 -maxdepth 1")
                .contains("-not -name node_modules").contains("-not -name .git");
        verify(docker).copyDirectoryToContainer(CONTAINER, root.resolve(TASK).resolve("app"), "/workspace");
    }

    @Test
    void 빈_작업_공간은_되돌릴_것이_없어_뜨지_않는다() {
        containerHas();

        assertThat(service.take(TASK, CONTAINER)).isFalse();
        assertThat(service.containerOf(TASK)).isEmpty();
        assertThat(root.resolve(TASK)).doesNotExist();
    }

    @Test
    void 다른_컨테이너에는_되돌리지_않는다() {
        containerHas("index.html");
        service.take(TASK, CONTAINER);

        assertThatThrownBy(() -> service.restore(TASK, "container-2"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("프리뷰가 새로 떠서");
        verify(docker, never()).copyDirectoryToContainer(any(), any(), any());
    }

    @Test
    void 기한이_지난_것은_없는_것으로_보고_다음에_뜰_때_지운다() throws IOException {
        containerHas("index.html");
        service.take(TASK, CONTAINER);
        Files.setLastModifiedTime(root.resolve(TASK),
                FileTime.from(now.minus(PreviewSnapshotService.KEEP).minusSeconds(1)));

        assertThat(service.containerOf(TASK)).isEmpty();
        assertThatThrownBy(() -> service.restore(TASK, CONTAINER)).isInstanceOf(IllegalStateException.class);

        service.sweep();
        assertThat(root.resolve(TASK)).doesNotExist();
    }

    @Test
    void 이상한_작업_id_는_디스크에_닿지_않는다() {
        assertThat(service.take("../escape", CONTAINER)).isFalse();
        assertThat(service.containerOf("../escape")).isEmpty();
        verify(docker, never()).copyDirectoryFromContainer(any(), any(), any(), anySet());
    }

    @Test
    void 뜨다가_실패해도_던지지_않고_남긴_것을_치운다() {
        when(docker.copyDirectoryFromContainer(eq(CONTAINER), eq("/workspace/app"), any(Path.class), anySet()))
                .thenThrow(new IllegalStateException("tar 실패"));

        assertThat(service.take(TASK, CONTAINER)).isFalse();
        assertThat(root.resolve(TASK)).doesNotExist();
    }
}
