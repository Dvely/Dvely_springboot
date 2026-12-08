package com.example.dvely.agent.application.port.out;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Skills a coding-agent CLI gets on one run (#725): instruction folders, each with a
 * {@code SKILL.md}, that the adapter places where its CLI looks for them before the CLI starts.
 *
 * <p>{@link #NONE} means "run exactly as before": nothing is staged and no flag is added. That is
 * what a user who switched default skills off gets, and what every caller that predates #725 still
 * passes.</p>
 *
 * <p>Not secret, but {@code toString} still prints only the names — a file body is several
 * kilobytes and would swamp any log line that formats a command.</p>
 */
public record CodingAgentSkills(List<Skill> skills) {

    public static final CodingAgentSkills NONE = new CodingAgentSkills(List.of());

    public CodingAgentSkills {
        skills = skills == null ? List.of() : List.copyOf(skills);
        long distinct = skills.stream().map(Skill::name).distinct().count();
        if (distinct != skills.size()) {
            throw new IllegalArgumentException("스킬 이름이 겹칩니다: " + skills.stream().map(Skill::name).toList());
        }
    }

    public boolean isEmpty() {
        return skills.isEmpty();
    }

    public List<String> names() {
        return skills.stream().map(Skill::name).toList();
    }

    @Override
    public String toString() {
        return "CodingAgentSkills" + names();
    }

    /**
     * One skill folder.
     *
     * @param name  the folder name, which is also the name in its {@code SKILL.md} front matter
     * @param files path inside the folder → UTF-8 text; always holds {@code SKILL.md}
     */
    public record Skill(String name, Map<String, String> files) {

        public static final String ENTRY_FILE = "SKILL.md";

        /** Lower-case words joined by hyphens: what both CLIs accept as a skill name, and safe as a path segment. */
        private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

        /** Relative path segments only — the files land on the agent container's filesystem. */
        private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9._-]*");

        public Skill {
            if (name == null || !NAME.matcher(name).matches()) {
                throw new IllegalArgumentException("스킬 이름이 올바르지 않습니다: " + name);
            }
            if (files == null || !files.containsKey(ENTRY_FILE)) {
                throw new IllegalArgumentException("스킬에 " + ENTRY_FILE + " 이 없습니다: " + name);
            }
            for (Map.Entry<String, String> file : files.entrySet()) {
                for (String segment : file.getKey().split("/", -1)) {
                    if (!SEGMENT.matcher(segment).matches()) {
                        throw new IllegalArgumentException(
                                "스킬 파일 경로가 올바르지 않습니다: " + name + "/" + file.getKey());
                    }
                }
                if (file.getValue() == null) {
                    throw new IllegalArgumentException("스킬 파일 내용이 없습니다: " + name + "/" + file.getKey());
                }
            }
            // Sorted so the staged archive is the same bytes on every run.
            files = Collections.unmodifiableMap(new TreeMap<>(files));
        }

        @Override
        public String toString() {
            return "Skill[" + name + ", files=" + files.keySet() + "]";
        }
    }
}
