package com.example.dvely.agentskill;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.dvely.agent.application.port.out.CodingAgentSkills;
import com.example.dvely.agentskill.application.AgentSkillService;
import com.example.dvely.auth.infrastructure.config.security.JwtProvider;
import com.example.dvely.support.JdbcRows;
import jakarta.servlet.Filter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * {@code GET·PUT /api/v1/agent/skills}(#725)를 보안 필터부터 실 MySQL 까지 본다. 공유 컨텍스트를 쓴다(빈 대체 없음).
 */
@SpringBootTest
class AgentSkillEndpointTest {

    private static final String MARK = "skills725-";
    private static final String PATH = "/api/v1/agent/skills";

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private JwtProvider jwtProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AgentSkillService agentSkillService;

    private MockMvc mvc;
    private long userId;
    private String token;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(springSecurityFilterChain).build();
        cleanUp();
        userId = JdbcRows.insert(jdbc, "insert into users (github_user_id, user_name) values (?, ?)",
                MARK + System.nanoTime(), MARK + "u");
        token = "Bearer " + jwtProvider.createToken(userId);
    }

    @AfterEach
    void cleanUp() {
        // 설정 행은 users 의 ON DELETE CASCADE 로 함께 지워진다(탈퇴와 같은 경로)
        jdbc.update("delete from users where github_user_id like ?", MARK + "%");
    }

    @Test
    void aUserWhoNeverChoseHasThemOnAndSeesTheContractAsIs() throws Exception {
        mvc.perform(get(PATH).header("Authorization", token))
                .andExpect(status().isOk())
                // 다른 API 와 같은 공통 envelope 다(ai-providers 와 같은 방식)
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.appliesTo").value(org.hamcrest.Matchers.contains("CLAUDE_CODE", "CODEX")))
                .andExpect(jsonPath("$.data.skills.length()").value(2))
                .andExpect(jsonPath("$.data.skills[0].name").value("frontend-design"))
                .andExpect(jsonPath("$.data.skills[0].summary").value("주제에 맞는 색·글꼴·배치를 먼저 정하고, 흔한 AI 티 나는 디자인을 피하게 합니다"))
                .andExpect(jsonPath("$.data.skills[0].source").value("anthropics/skills"))
                .andExpect(jsonPath("$.data.skills[0].sourceUrl").value(
                        "https://github.com/anthropics/skills/tree/41bbe19d1a1a7eaab5e7bb9050a417e5c6cffc8f/skills/frontend-design"))
                .andExpect(jsonPath("$.data.skills[0].license").value("Apache-2.0"))
                .andExpect(jsonPath("$.data.skills[1].name").value("qeploy-web-quality"))
                .andExpect(jsonPath("$.data.skills[1].summary").value("한국어 줄바꿈, 카드 단추 줄맞춤, 360~1440px 화면, 실제로 동작하는 단추를 끝내기 전에 점검하게 합니다"))
                .andExpect(jsonPath("$.data.skills[1].source").value("Qeploy"))
                // null 도 키는 있다 — FE 가 "링크 없음" 으로 그린다
                .andExpect(jsonPath("$.data.skills[1]").value(org.hamcrest.Matchers.hasKey("sourceUrl")))
                .andExpect(jsonPath("$.data.skills[1].sourceUrl").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.skills[1].license").value("Qeploy"))
                // 스킬 본문은 싣지 않는다
                .andExpect(jsonPath("$.data.skills[0].files").doesNotExist());

        assertThat(rows()).as("읽기만 해서는 행이 생기지 않는다").isZero();
        assertThat(agentSkillService.skillsFor(userId).names()).containsExactly("frontend-design", "qeploy-web-quality");
    }

    @Test
    void turningThemOffSticksAndTheNextRunGetsNothing() throws Exception {
        mvc.perform(put(PATH).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.skills.length()").value(2));

        assertThat(jdbc.queryForObject("select default_skills_enabled from coding_agent_preferences where user_id = ?",
                Boolean.class, userId)).isFalse();
        mvc.perform(get(PATH).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        assertThat(agentSkillService.skillsFor(userId)).isSameAs(CodingAgentSkills.NONE);

        // 다시 켜면 같은 행을 고친다(두 번째 PUT 이 기본키 충돌로 실패하지 않는다)
        mvc.perform(put(PATH).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
        assertThat(rows()).isOne();
        assertThat(agentSkillService.skillsFor(userId).isEmpty()).isFalse();
    }

    @Test
    void anotherUsersChoiceDoesNotLeakAcross() throws Exception {
        long other = JdbcRows.insert(jdbc, "insert into users (github_user_id, user_name) values (?, ?)",
                MARK + "o" + System.nanoTime(), MARK + "o");
        mvc.perform(put(PATH).header("Authorization", "Bearer " + jwtProvider.createToken(other))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": false}"))
                .andExpect(status().isOk());

        mvc.perform(get(PATH).header("Authorization", token))
                .andExpect(jsonPath("$.data.enabled").value(true));
    }

    @Test
    void aMissingOrNullEnabledIs400AndChangesNothing() throws Exception {
        for (String body : List.of("{}", "{\"enabled\": null}")) {
            mvc.perform(put(PATH).header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(put(PATH).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": \"maybe\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(PATH).header("Authorization", token).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        assertThat(rows()).isZero();
    }

    @Test
    void withoutALoginItIs401() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(put(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": false}"))
                .andExpect(status().isUnauthorized());
    }

    private long rows() {
        Long count = jdbc.queryForObject("select count(*) from coding_agent_preferences where user_id = ?", Long.class, userId);
        return count == null ? 0 : count;
    }
}
