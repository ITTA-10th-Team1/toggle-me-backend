package com.itta.toggleme.image.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.image.domain.ImageAnalysisResult.FurnitureCandidate;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
        "admin.dashboard.username=test-admin",
        "admin.dashboard.password=test-admin-password"
})
@AutoConfigureMockMvc
@Transactional
class ImageAnalysisReportIntegrationTest {

    private static final String ADMIN_URL = "/api/v1/admin/ai-reports";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ImageAnalysisRepository imageAnalysisRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ImageService imageService;

    private Member member;
    private Long analysisId;

    @BeforeEach
    void setUp() {
        given(imageService.createViewUrl(anyString())).willReturn("https://view.example/photo.jpg");
        member = saveMember();
        analysisId = saveAnalysis(true);
    }

    @Test
    void 완료된_내_분석을_신고할_수_있다() throws Exception {
        report(member, analysisId, """
                {"targets":["CATEGORY","TAG"],"reason":"INAPPROPRIATE"}
                """).andExpect(status().isNoContent());

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("""
                select concat(category_reported, tag_reported, reason)
                from image_analysis_report where image_analysis_id = ?
                """, String.class, analysisId)).isEqualTo("11INAPPROPRIATE");
    }

    @Test
    void 다시_신고해도_204이고_처음_신고만_남는다() throws Exception {
        report(member, analysisId, """
                {"targets":["TAG"],"reason":"MISMATCH"}
                """).andExpect(status().isNoContent());
        report(member, analysisId, """
                {"targets":["CATEGORY"],"reason":"PRIVACY"}
                """).andExpect(status().isNoContent());

        entityManager.flush();
        assertThat(jdbcTemplate.queryForList(
                "select reason from image_analysis_report where image_analysis_id = ?", String.class, analysisId))
                .containsExactly("MISMATCH");
    }

    @Test
    void 다른_회원의_분석은_404다() throws Exception {
        report(saveMember(), analysisId, """
                {"targets":["TAG"],"reason":"OTHER"}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IMAGE_ANALYSIS_NOT_FOUND"));
    }

    @Test
    void 완료되지_않은_분석은_409다() throws Exception {
        report(member, saveAnalysis(false), """
                {"targets":["TAG"],"reason":"OTHER"}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IMAGE_ANALYSIS_NOT_COMPLETED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"targets\":[],\"reason\":\"OTHER\"}",
            "{\"reason\":\"OTHER\"}",
            "{\"targets\":[null],\"reason\":\"OTHER\"}",
            "{\"targets\":[\"TAG\"]}",
            "{\"targets\":[\"TAG\"],\"reason\":\"UNKNOWN\"}"
    })
    void 항목이나_이유가_없거나_잘못되면_400이다(String body) throws Exception {
        report(member, analysisId, body).andExpect(status().isBadRequest());
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(post("/api/v1/images/analysis/{id}/reports", analysisId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targets\":[\"TAG\"],\"reason\":\"OTHER\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 분석이_지워지면_신고도_같이_지워진다() throws Exception {
        report(member, analysisId, """
                {"targets":["TAG"],"reason":"OTHER"}
                """).andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();

        imageAnalysisRepository.deleteAllByMemberId(member.getId());

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from image_analysis_report where image_analysis_id = ?", Long.class, analysisId))
                .isZero();
    }

    @Test
    void 관리자는_신고_내용과_AI_추천_결과를_본다() throws Exception {
        report(member, analysisId, """
                {"targets":["CATEGORY","TAG"],"reason":"MISMATCH"}
                """).andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get(ADMIN_URL).with(httpBasic("test-admin", "test-admin-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].reason").value("MISMATCH"))
                .andExpect(jsonPath("$.content[0].targets[0]").value("CATEGORY"))
                .andExpect(jsonPath("$.content[0].targets[1]").value("TAG"))
                .andExpect(jsonPath("$.content[0].handle").value(member.getHandle()))
                .andExpect(jsonPath("$.content[0].imageUrl").value("https://view.example/photo.jpg"))
                .andExpect(jsonPath("$.content[0].furnitureCodes[0]").value("fridge"))
                .andExpect(jsonPath("$.content[0].tags[0]").value("#파스타"));
    }

    @Test
    void 관리자_목록은_일반_회원_토큰이나_인증_없이_볼_수_없다() throws Exception {
        mockMvc.perform(get(ADMIN_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ADMIN_URL).header("Authorization", bearer(member)))
                .andExpect(status().isUnauthorized());
    }

    private Member saveMember() {
        return memberRepository.save(Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러"));
    }

    private Long saveAnalysis(boolean completed) {
        ImageAnalysis analysis = ImageAnalysis.request(member, "images/" + member.getId() + "/a.jpg", null);
        if (completed) {
            analysis.complete(new ImageAnalysisResult(List.of("#파스타"), List.of(),
                    List.of(new FurnitureCandidate(1L, "fridge", List.of("#파스타"), List.of()))));
        }
        entityManager.persist(analysis);
        entityManager.flush();
        return analysis.getId();
    }

    private ResultActions report(Member reporter, Long id, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/images/analysis/{id}/reports", id)
                .header("Authorization", bearer(reporter))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String bearer(Member who) {
        return "Bearer " + jwtTokenProvider.createAccessToken(who.getId());
    }
}
