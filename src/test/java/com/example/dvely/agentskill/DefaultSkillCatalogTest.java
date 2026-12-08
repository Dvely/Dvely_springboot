package com.example.dvely.agentskill;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import com.example.dvely.agentskill.application.DefaultSkillCatalog;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * 기본 스킬 파일이 클래스패스에 다 있고, 두 CLI 가 받아들이는 모양인지 본다(#725).
 */
class DefaultSkillCatalogTest {

    private static final Pattern FRONT_MATTER = Pattern.compile("\\A---\\n(.*?)\\n---\\n", Pattern.DOTALL);

    private final DefaultSkillCatalog catalog = new DefaultSkillCatalog();

    @Test
    void shipsTheTwoDefaultSkills() {
        assertThat(catalog.skills().names()).containsExactly("frontend-design", "qeploy-web-quality");
        assertThat(catalog.entries()).extracting(DefaultSkillCatalog.Entry::name)
                .containsExactlyElementsOf(catalog.skills().names());
    }

    @Test
    void everySkillFileStartsWithFrontMatterNamingItsOwnFolder() {
        // Both CLIs read name and description from the front matter; a name that differs from the
        // folder is how a skill silently goes missing from the listing.
        for (CodingAgentSkills.Skill skill : catalog.skills().skills()) {
            Matcher front = FRONT_MATTER.matcher(skill.files().get("SKILL.md"));
            assertThat(front.find()).as(skill.name()).isTrue();
            assertThat(front.group(1)).as(skill.name())
                    .contains("name: " + skill.name() + "\n")
                    .containsPattern("(?m)^description: \\S");
        }
    }

    @Test
    void frontDesignTravelsWithItsLicence() {
        CodingAgentSkills.Skill skill = catalog.skills().skills().getFirst();

        assertThat(skill.files().keySet()).containsExactly("LICENSE.txt", "SKILL.md");
        // The SKILL.md front matter points at this file, and Apache-2.0 §4(a) wants the licence alongside.
        assertThat(skill.files().get("SKILL.md")).contains("license: Complete terms in LICENSE.txt");
        assertThat(skill.files().get("LICENSE.txt")).contains("Apache License").contains("Version 2.0, January 2004");
    }

    @Test
    void theListingCarriesTheSourceOfEachSkill() {
        assertThat(catalog.entries()).satisfiesExactly(
                frontend -> {
                    assertThat(frontend.source()).isEqualTo("anthropics/skills");
                    assertThat(frontend.sourceUrl()).isEqualTo(
                            "https://github.com/anthropics/skills/tree/41bbe19d1a1a7eaab5e7bb9050a417e5c6cffc8f/skills/frontend-design");
                    assertThat(frontend.license()).isEqualTo("Apache-2.0");
                },
                quality -> {
                    assertThat(quality.source()).isEqualTo("Qeploy");
                    assertThat(quality.sourceUrl()).isNull();
                    assertThat(quality.license()).isEqualTo("Qeploy");
                });
    }
}
