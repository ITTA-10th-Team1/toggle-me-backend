package com.itta.toggleme.image.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.image.domain.ImageAnalysisResult.FurnitureCandidate;
import com.itta.toggleme.image.service.ImageAnalysisWorker;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.jayway.jsonpath.JsonPath;
import java.util.Set;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ImageAnalysisFurnitureIntegrationTest {

    private static final String IMAGE_KEY = "images/1/a.jpg";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ConsentService consentService;

    @Autowired
    private FurnitureTypeRepository furnitureTypeRepository;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private ImageService imageService;

    // 실제 Gemini를 부르지 않는다
    @MockitoBean
    private ImageAnalysisWorker imageAnalysisWorker;

    private Long memberId;
    private Long fridgeId;
    private Long mirrorId;

    @BeforeEach
    void setUp() {
        given(imageService.isUploadedBy(anyLong(), anyString())).willReturn(true);
        memberId = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러")).getId();
        consentService.agree(memberId, Set.of(ConsentType.AI_PHOTO));
        fridgeId = furnitureTypeRepository.save(FurnitureType.create("fridge_" + suffix(), "냉장고", 1)).getId();
        mirrorId = furnitureTypeRepository.save(FurnitureType.create("mirror_" + suffix(), "거울", 2)).getId();
    }

    @Test
    void 가구를_보내면_분석을_요청할_수_있다() throws Exception {
        requestAnalysis(fridgeId)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void 가구_없이도_요청할_수_있다() throws Exception {
        requestAnalysis(null).andExpect(status().isAccepted());
    }

    @Test
    void 없는_가구면_404를_반환한다() throws Exception {
        requestAnalysis(999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FURNITURE_TYPE_NOT_FOUND"));
    }

    @Test
    void 박스를_분석하면_400을_반환한다() throws Exception {
        Long boxId = furnitureTypeRepository.findByCode(FurnitureType.BOX_CODE).orElseThrow().getId();

        requestAnalysis(boxId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_ANALYSIS_UNSUPPORTED"))
                .andExpect(jsonPath("$.message").value("이 가구는 AI 분석을 하지 않습니다."));
    }

    @Test
    void 같은_사진을_같은_가구로_다시_요청하면_기존_분석을_돌려준다() throws Exception {
        Number first = analysisId(requestAnalysis(fridgeId));
        Number second = analysisId(requestAnalysis(fridgeId));

        assertThat(second.longValue()).isEqualTo(first.longValue());
    }

    @Test
    void 같은_사진이라도_가구가_다르면_새로_분석한다() throws Exception {
        Number fridge = analysisId(requestAnalysis(fridgeId));

        requestAnalysis(mirrorId)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.analysisId").value(not(fridge.intValue())));
    }

    @Test
    void 자동_분석의_후보가_JSON에_저장되고_같은_사진의_요청에_재사용된다() throws Exception {
        Long id = saveCompletedAnalysis(new ImageAnalysisResult(List.of("#파스타"), List.of(),
                List.of(new FurnitureCandidate(fridgeId, "fridge", List.of("#파스타"), List.of()))));
        entityManager.clear();

        requestAnalysis(null)
                .andExpect(jsonPath("$.analysisId").value(id))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.result.tags[0]").value("#파스타"))
                .andExpect(jsonPath("$.result.candidates[0].furnitureTypeId").value(fridgeId))
                .andExpect(jsonPath("$.result.candidates[0].furnitureCode").value("fridge"))
                .andExpect(jsonPath("$.result.candidates[0].tags[0]").value("#파스타"))
                .andExpect(jsonPath("$.result.candidates[0].searchQueries").isEmpty());
    }

    @Test
    void 빈_후보로_완료한_자동_분석도_같은_사진의_요청에_재사용된다() throws Exception {
        Long id = saveCompletedAnalysis(new ImageAnalysisResult(List.of(), List.of(), List.of()));
        entityManager.clear();

        requestAnalysis(null)
                .andExpect(jsonPath("$.analysisId").value(id))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.result.tags").isEmpty())
                .andExpect(jsonPath("$.result.searchQueries").isEmpty())
                .andExpect(jsonPath("$.result.candidates").isEmpty());
    }

    @Test
    void 옛_분석은_조회할_수_있고_새_자동_요청에는_후보를_다시_분석한다() throws Exception {
        Long id = saveCompletedAnalysis(new ImageAnalysisResult(List.of("#파스타"), List.of()));
        entityManager.createNativeQuery("UPDATE image_analysis SET result = :result WHERE id = :id")
                .setParameter("result", "{\"tags\":[\"#파스타\"]}")
                .setParameter("id", id)
                .executeUpdate();
        entityManager.clear();

        mockMvc.perform(get("/api/v1/images/analysis/{analysisId}", id)
                        .header("Authorization", "Bearer " + jwtTokenProvider.createAccessToken(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tags[0]").value("#파스타"))
                .andExpect(jsonPath("$.result.candidates").isEmpty());

        requestAnalysis(null)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.analysisId").value(not(id.intValue())))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void 다른_회원의_분석_결과는_조회할_수_없다() throws Exception {
        Long id = saveCompletedAnalysis(new ImageAnalysisResult(List.of("#파스타"), List.of()));
        Long otherId = memberRepository.save(Member.create("user_" + suffix(), "다른 회원")).getId();

        mockMvc.perform(get("/api/v1/images/analysis/{analysisId}", id)
                        .header("Authorization", "Bearer " + jwtTokenProvider.createAccessToken(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tags[0]").value("#파스타"));
        mockMvc.perform(get("/api/v1/images/analysis/{analysisId}", id)
                        .header("Authorization", "Bearer " + jwtTokenProvider.createAccessToken(otherId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IMAGE_ANALYSIS_NOT_FOUND"))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    private Long saveCompletedAnalysis(ImageAnalysisResult result) {
        ImageAnalysis analysis = ImageAnalysis.request(entityManager.getReference(Member.class, memberId),
                IMAGE_KEY, null);
        analysis.complete(result);
        entityManager.persist(analysis);
        entityManager.flush();
        return analysis.getId();
    }

    private Number analysisId(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.analysisId");
    }

    private ResultActions requestAnalysis(Long furnitureTypeId) throws Exception {
        String furniture = furnitureTypeId == null ? "" : ",\"furnitureTypeId\":" + furnitureTypeId;
        return mockMvc.perform(post("/api/v1/images/analysis")
                .header("Authorization", "Bearer " + jwtTokenProvider.createAccessToken(memberId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"imageKey\":\"" + IMAGE_KEY + "\"" + furniture + "}"));
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 6);
    }
}
