package com.itta.toggleme.dashboard.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.dashboard.domain.AdminNotice;
import com.itta.toggleme.dashboard.repository.AdminNoticeRepository;
import com.itta.toggleme.global.security.JwtTokenProvider;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
        "admin.dashboard.username=notice-admin",
        "admin.dashboard.password=notice-admin-password",
        "admin.metrics.username=notice-metrics",
        "admin.metrics.password=notice-metrics-password"
})
@AutoConfigureMockMvc
@Transactional
class AdminNoticeIntegrationTest {

    private static final String NOTICES_URL = "/api/v1/admin/notices";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminNoticeRepository adminNoticeRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 공지를_작성하고_최신순으로_조회한_뒤_삭제하면_목록에서_사라진다() throws Exception {
        long firstId = createNotice("지인", "첫 번째 공지");
        long secondId = createNotice("민수", "두 번째 공지");
        long thirdId = createNotice("수진", "세 번째 공지");

        // created_at 내림차순과 같은 시각일 때 id 내림차순을 모두 검증한다
        Instant older = Instant.parse("2026-12-20T00:00:00Z");
        Instant newer = Instant.parse("2026-12-22T00:00:00Z");
        updateCreatedAt(firstId, older);
        updateCreatedAt(secondId, newer);
        updateCreatedAt(thirdId, newer);
        entityManager.clear();

        admin(get(NOTICES_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].id").value(thirdId))
                .andExpect(jsonPath("$.content[0].author").value("수진"))
                .andExpect(jsonPath("$.content[0].content").value("세 번째 공지"))
                .andExpect(jsonPath("$.content[0].createdAt").isString())
                .andExpect(jsonPath("$.content[1].id").value(secondId))
                .andExpect(jsonPath("$.content[2].id").value(firstId));

        admin(delete(NOTICES_URL + "/" + secondId))
                .andExpect(status().isNoContent());

        admin(get(NOTICES_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value(thirdId))
                .andExpect(jsonPath("$.content[1].id").value(firstId));
    }

    @Test
    void 공지_목록은_기본_10개씩_페이지를_나눈다() throws Exception {
        List<Long> ids = new ArrayList<>();
        Instant base = Instant.parse("2026-12-01T00:00:00Z");
        for (int i = 1; i <= 12; i++) {
            long id = createNotice("관리자" + i, "공지 내용 " + i);
            updateCreatedAt(id, base.plusSeconds(i * 60L));
            ids.add(id);
        }
        entityManager.clear();

        admin(get(NOTICES_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.content[0].id").value(ids.get(11)))
                .andExpect(jsonPath("$.content[9].id").value(ids.get(2)))
                .andExpect(jsonPath("$.page.size").value(10))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(12))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        admin(get(NOTICES_URL).param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value(ids.get(1)))
                .andExpect(jsonPath("$.content[1].id").value(ids.get(0)))
                .andExpect(jsonPath("$.page.number").value(1));
    }

    @Test
    void 작성자_20자와_내용_500자는_저장되고_앞뒤_공백은_제거한다() throws Exception {
        String author20 = "가".repeat(20);
        String content500 = "나".repeat(500);

        String responseBody = admin(post(NOTICES_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"author":"  %s  ","content":"  %s  "}
                        """.formatted(author20, content500)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.author").value(author20))
                .andExpect(jsonPath("$.content").value(content500))
                .andExpect(jsonPath("$.createdAt").isString())
                .andReturn().getResponse().getContentAsString();

        long id = ((Number) JsonPath.read(responseBody, "$.id")).longValue();
        entityManager.flush();
        entityManager.clear();

        AdminNotice saved = adminNoticeRepository.findById(id).orElseThrow();
        assertThat(saved.getAuthor()).isEqualTo(author20);
        assertThat(saved.getContent()).isEqualTo(content500);
    }

    @Test
    void 일반_입력의_앞뒤_공백도_제거해서_저장한다() throws Exception {
        String responseBody = admin(post(NOTICES_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"author":"  지인  ","content":"  1/12 출시 전 점검 공지\\n둘째 줄  "}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author").value("지인"))
                .andExpect(jsonPath("$.content").value("1/12 출시 전 점검 공지\n둘째 줄"))
                .andReturn().getResponse().getContentAsString();

        long id = ((Number) JsonPath.read(responseBody, "$.id")).longValue();
        entityManager.flush();
        entityManager.clear();

        AdminNotice saved = adminNoticeRepository.findById(id).orElseThrow();
        assertThat(saved.getAuthor()).isEqualTo("지인");
        assertThat(saved.getContent()).isEqualTo("1/12 출시 전 점검 공지\n둘째 줄");
    }

    @Test
    void 작성자_21자와_내용_501자는_400이다() throws Exception {
        String author21 = "가".repeat(21);
        String content501 = "나".repeat(501);

        admin(post(NOTICES_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"author":"%s","content":"정상 내용"}
                        """.formatted(author21)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));

        admin(post(NOTICES_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"author":"지인","content":"%s"}
                        """.formatted(content501)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"author\":\"\",\"content\":\"공지\"}",
            "{\"author\":\"   \",\"content\":\"공지\"}",
            "{\"content\":\"공지\"}",
            "{\"author\":\"지인\",\"content\":\"\"}",
            "{\"author\":\"지인\",\"content\":\"   \\n\\t  \"}",
            "{\"author\":\"지인\"}"
    })
    void 빈_값이나_공백만_있는_요청은_400이다(String body) throws Exception {
        admin(post(NOTICES_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 인증_없음은_401이고_METRICS_계정은_403이고_일반_회원_토큰은_접근할_수_없다() throws Exception {
        long id = createNotice("지인", "권한 테스트 공지");
        String memberBearer = "Bearer " + jwtTokenProvider.createAccessToken(1L);
        String createBody = """
                {"author":"지인","content":"권한 테스트"}
                """;

        // 인증 없음 -> 401
        mockMvc.perform(get(NOTICES_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(NOTICES_URL).contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(NOTICES_URL + "/" + id)).andExpect(status().isUnauthorized());

        // METRICS 계정 -> 403
        mockMvc.perform(get(NOTICES_URL).with(httpBasic("notice-metrics", "notice-metrics-password")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(NOTICES_URL)
                        .with(httpBasic("notice-metrics", "notice-metrics-password"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(NOTICES_URL + "/" + id).with(httpBasic("notice-metrics", "notice-metrics-password")))
                .andExpect(status().isForbidden());

        // 일반 회원 JWT 토큰 -> 접근 불가 (401)
        mockMvc.perform(get(NOTICES_URL).header("Authorization", memberBearer))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(NOTICES_URL)
                        .header("Authorization", memberBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(NOTICES_URL + "/" + id).header("Authorization", memberBearer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 다른_Origin의_POST와_DELETE는_거부하고_같은_Origin은_허용한다() throws Exception {
        String body = """
                {"author":"지인","content":"CORS 테스트"}
                """;

        admin(post(NOTICES_URL)
                .header("Origin", "https://other.example")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isForbidden());

        String created = admin(post(NOTICES_URL)
                .header("Origin", "http://localhost")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();

        admin(delete(NOTICES_URL + "/" + id)
                .header("Origin", "https://other.example"))
                .andExpect(status().isForbidden());

        admin(delete(NOTICES_URL + "/" + id)
                .header("Origin", "http://localhost"))
                .andExpect(status().isNoContent());
    }

    @Test
    void 없는_공지를_삭제하면_404를_반환한다() throws Exception {
        admin(delete(NOTICES_URL + "/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ADMIN_NOTICE_NOT_FOUND"));
    }

    @Test
    void 관리자_대시보드_개요_화면에서_공지_영역이_할_일_목록보다_위에_있다() throws Exception {
        String html = admin(get("/admin.html"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int overviewIndex = html.indexOf("id=\"section-overview\"");
        int noticesIndex = html.indexOf("id=\"notices-box\"");
        int todoIndex = html.indexOf("class=\"box todo\"");

        assertThat(overviewIndex).isGreaterThan(-1);
        assertThat(noticesIndex).isGreaterThan(overviewIndex);
        assertThat(todoIndex).isGreaterThan(noticesIndex);
        assertThat(html)
                .contains("id=\"notice-form\"")
                .contains("maxlength=\"20\"")
                .contains("maxlength=\"500\"");
    }

    private long createNotice(String author, String content) throws Exception {
        String body = admin(post(NOTICES_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"author":"%s","content":"%s"}
                        """.formatted(author, content)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void updateCreatedAt(long id, Instant createdAt) {
        entityManager.flush();
        jdbcTemplate.update("update admin_notice set created_at = ?, updated_at = ? where id = ?",
                Timestamp.from(createdAt), Timestamp.from(createdAt), id);
    }

    private ResultActions admin(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(httpBasic("notice-admin", "notice-admin-password")));
    }
}
