package com.example.dvely.agentskill.application;

import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 코딩 에이전트에 기본으로 붙이는 스킬 목록(#725). 파일은 {@code src/main/resources/coding-agent/skills/} 에 있고,
 * 출처·판·라이선스는 그 폴더의 {@code NOTICE.md} 에 적는다.
 *
 * <p>기동할 때 한 번 읽는다. 파일이 빠졌으면 기동이 실패한다 — 실행마다 읽다가 사용자 작업 도중에 깨지는 것보다 낫다.</p>
 */
@Component
public class DefaultSkillCatalog {

    static final String RESOURCE_ROOT = "coding-agent/skills/";

    /**
     * 화면에 보이는 설명과 출처. 파일 목록은 클래스패스에서 디렉터리를 훑을 수 없어(jar 안) 여기에 적는다.
     *
     * @param files 스킬 폴더 안에서 컨테이너로 함께 넣을 파일. {@code SKILL.md} 가 가리키는 파일은 빠지면 안 된다
     */
    public record Entry(String name, String summary, String source, String sourceUrl, String license,
                        List<String> files) {
    }

    static final List<Entry> ENTRIES = List.of(
            new Entry("frontend-design",
                    "주제에 맞는 색·글꼴·배치를 먼저 정하고, 흔한 AI 티 나는 디자인을 피하게 합니다",
                    "anthropics/skills",
                    "https://github.com/anthropics/skills/tree/41bbe19d1a1a7eaab5e7bb9050a417e5c6cffc8f/skills/frontend-design",
                    "Apache-2.0",
                    // SKILL.md 머리말이 "Complete terms in LICENSE.txt" 라 라이선스 전문을 옆에 둔다(Apache-2.0 §4(a))
                    List.of(CodingAgentSkills.Skill.ENTRY_FILE, "LICENSE.txt")),
            new Entry("qeploy-web-quality",
                    "한국어 줄바꿈, 카드 단추 줄맞춤, 360~1440px 화면, 실제로 동작하는 단추를 끝내기 전에 점검하게 합니다",
                    "Qeploy",
                    null,
                    "Qeploy",
                    List.of(CodingAgentSkills.Skill.ENTRY_FILE)));

    private final CodingAgentSkills skills;

    public DefaultSkillCatalog() {
        this.skills = new CodingAgentSkills(ENTRIES.stream().map(DefaultSkillCatalog::load).toList());
    }

    public List<Entry> entries() {
        return ENTRIES;
    }

    /** 컨테이너에 넣을 스킬 전부. 같은 객체를 매번 돌려준다. */
    public CodingAgentSkills skills() {
        return skills;
    }

    private static CodingAgentSkills.Skill load(Entry entry) {
        Map<String, String> files = new LinkedHashMap<>();
        for (String file : entry.files()) {
            files.put(file, read(RESOURCE_ROOT + entry.name() + "/" + file));
        }
        return new CodingAgentSkills.Skill(entry.name(), files);
    }

    private static String read(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("기본 스킬 파일을 읽지 못했습니다: " + path, e);
        }
    }
}
