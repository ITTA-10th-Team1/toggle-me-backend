package com.itta.toggleme.member.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@SpringBootTest(properties = "consent.versions.TERMS=2027-01")
@AutoConfigureMockMvc
@Transactional
class MemberConsentIntegrationTest {

    private static final String CONSENTS_PATH = "/api/v1/members/me/consents";
    private static final String REQUIRED_TYPES = "\"TERMS\",\"PRIVACY\",\"AGE_14\"";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private MemberRepository memberRepository;
    @Autowired private FurnitureTypeRepository furnitureTypeRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private S3Client s3Client;
    @MockitoBean private S3Presigner s3Presigner;

    private Long memberId;
    private String bearer;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Member member = Member.create("user_" + suffix, "회원");
        member.updateProfile("consent_" + suffix, "회원");
        memberId = memberRepository.save(member).getId();
        bearer = "Bearer " + jwtTokenProvider.createAccessToken(memberId);
    }

    @Test
    void 현재_버전으로_기록하고_반복해도_최초_동의_시각을_유지한다() throws Exception {
        getMe().andExpect(jsonPath("$.missingConsents").value(contains("TERMS", "PRIVACY", "AGE_14")))
                .andExpect(jsonPath("$.aiPhotoConsented").value(false));

        agree(REQUIRED_TYPES + ",\"TERMS\"").andExpect(status().isNoContent());
        ConsentRow original = consentRow("TERMS");

        agree(REQUIRED_TYPES).andExpect(status().isNoContent());
        assertThat(consentRow("TERMS")).isEqualTo(original);
        assertThat(original.version()).isEqualTo("2027-01");
        assertThat(original.agreedAt()).isNotNull();
        assertThat(consentCount()).isEqualTo(3);
        getMe().andExpect(jsonPath("$.missingConsents").isEmpty())
                .andExpect(jsonPath("$.aiPhotoConsented").value(false));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 같은_동의를_동시에_보내도_둘_다_204이고_한_행씩만_저장된다() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(() -> concurrentAgree(start, "\"TERMS\",\"PRIVACY\""));
            Future<Integer> second = executor.submit(() -> concurrentAgree(start, "\"PRIVACY\",\"TERMS\""));

            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))).containsOnly(204);
            assertThat(consentCount()).isEqualTo(2);
        } finally {
            memberRepository.deleteById(memberId);
        }
    }

    @Test
    void 이전_버전_동의는_필수_동의_목록에_다시_나오고_새_동의와_함께_남는다() throws Exception {
        insertPreviousTermsVersion();
        agree("\"PRIVACY\",\"AGE_14\"").andExpect(status().isNoContent());

        getMe().andExpect(jsonPath("$.missingConsents").value(contains("TERMS")));
        agree("\"TERMS\"").andExpect(status().isNoContent());
        getMe().andExpect(jsonPath("$.missingConsents").isEmpty());
        assertThat(consentCount()).isEqualTo(4);
    }

    @Test
    void 사진_AI_동의만_철회할_수_있고_재동의하면_같은_행을_갱신한다() throws Exception {
        withdraw("AI_PHOTO").andExpect(status().isNoContent());
        assertThat(consentCount()).isZero();

        agree(REQUIRED_TYPES + ",\"AI_PHOTO\"").andExpect(status().isNoContent());
        ConsentRow agreed = consentRow("AI_PHOTO");
        getMe().andExpect(jsonPath("$.aiPhotoConsented").value(true));

        for (String type : List.of("TERMS", "PRIVACY", "AGE_14")) {
            withdraw(type).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CONSENT_REQUIRED_TYPE"));
        }

        withdraw("AI_PHOTO").andExpect(status().isNoContent());
        ConsentRow withdrawn = consentRow("AI_PHOTO");
        assertThat(withdrawn.agreedAt()).isEqualTo(agreed.agreedAt());
        assertThat(withdrawn.withdrawnAt()).isAfter(agreed.agreedAt());
        withdraw("AI_PHOTO").andExpect(status().isNoContent());
        assertThat(consentRow("AI_PHOTO")).isEqualTo(withdrawn);
        getMe().andExpect(jsonPath("$.missingConsents").isEmpty())
                .andExpect(jsonPath("$.aiPhotoConsented").value(false));

        agree("\"AI_PHOTO\"").andExpect(status().isNoContent());
        ConsentRow renewed = consentRow("AI_PHOTO");
        assertThat(renewed.id()).isEqualTo(agreed.id());
        assertThat(renewed.createdAt()).isEqualTo(agreed.createdAt());
        assertThat(renewed.agreedAt()).isAfter(withdrawn.withdrawnAt());
        assertThat(renewed.withdrawnAt()).isNull();
        getMe().andExpect(jsonPath("$.aiPhotoConsented").value(true));
    }

    @Test
    void 필수_동의가_있어야_온보딩과_업로드_URL_발급과_기록_저장이_성공한다() throws Exception {
        Long furnitureTypeId = furnitureTypeRepository.findByCode("mirror").orElseThrow().getId();
        String item = """
                {"furnitureTypeId":%d,"imageKey":"images/%d/item.jpg","visibility":"PRIVATE"}
                """.formatted(furnitureTypeId, memberId);
        String upload = """
                {"contentType":"image/jpeg","contentLength":1024}
                """;

        for (MockHttpServletRequestBuilder request : List.of(
                post("/api/v1/members/onboarding"),
                jsonPost("/api/v1/images/upload-url", upload),
                jsonPost("/api/v1/items", item)
        )) {
            mockMvc.perform(request.header("Authorization", bearer))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"));
        }

        stubS3Urls();
        agree(REQUIRED_TYPES).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/members/onboarding").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.roomId").isNumber());
        mockMvc.perform(jsonPost("/api/v1/images/upload-url", upload).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.uploadUrl").exists());
        mockMvc.perform(jsonPost("/api/v1/items", item).header("Authorization", bearer))
                .andExpect(status().isCreated());
    }

    @Test
    void AI_분석은_동의_전과_철회_후에_차단되고_재동의하면_가능하다() throws Exception {
        analyze().andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AI_CONSENT_REQUIRED"));
        agree("\"AI_PHOTO\"").andExpect(status().isNoContent());
        analyze().andExpect(status().isAccepted());

        withdraw("AI_PHOTO").andExpect(status().isNoContent());
        analyze().andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AI_CONSENT_REQUIRED"));
        agree("\"AI_PHOTO\"").andExpect(status().isNoContent());
        analyze().andExpect(status().isAccepted());
    }

    @Test
    void 회원을_삭제하면_현재와_이전_동의_기록이_함께_삭제된다() throws Exception {
        insertPreviousTermsVersion();
        agree(REQUIRED_TYPES + ",\"AI_PHOTO\"").andExpect(status().isNoContent());
        withdraw("AI_PHOTO").andExpect(status().isNoContent());
        assertThat(consentCount()).isEqualTo(5);

        assertThat(jdbcTemplate.update("DELETE FROM member WHERE id = ?", memberId)).isEqualTo(1);
        assertThat(consentCount()).isZero();
    }

    private int concurrentAgree(CyclicBarrier start, String types) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return agree(types).andReturn().getResponse().getStatus();
    }

    private ResultActions agree(String types) throws Exception {
        return mockMvc.perform(jsonPost(CONSENTS_PATH, "{\"types\":[" + types + "]}")
                .header("Authorization", bearer));
    }

    private ResultActions withdraw(String type) throws Exception {
        return mockMvc.perform(delete(CONSENTS_PATH + "/" + type).header("Authorization", bearer));
    }

    private ResultActions getMe() throws Exception {
        return mockMvc.perform(get("/api/v1/members/me").header("Authorization", bearer))
                .andExpect(status().isOk());
    }

    private ResultActions analyze() throws Exception {
        return mockMvc.perform(jsonPost("/api/v1/images/analysis", "{\"imageKey\":\"images/" + memberId + "/ai.jpg\"}")
                .header("Authorization", bearer));
    }

    private MockHttpServletRequestBuilder jsonPost(String path, String body) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private long consentCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM member_consent WHERE member_id = ?",
                Long.class, memberId);
    }

    private void insertPreviousTermsVersion() {
        jdbcTemplate.update("""
                INSERT INTO member_consent (member_id, type, version, agreed_at, created_at, updated_at)
                VALUES (?, 'TERMS', '2026-12', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, memberId);
    }

    private ConsentRow consentRow(String type) {
        return jdbcTemplate.queryForObject("""
                SELECT id, version, agreed_at, withdrawn_at, created_at, updated_at
                FROM member_consent WHERE member_id = ? AND type = ?
                """, (row, index) -> new ConsentRow(
                row.getLong("id"),
                row.getString("version"),
                row.getTimestamp("agreed_at").toInstant(),
                row.getTimestamp("withdrawn_at") == null ? null : row.getTimestamp("withdrawn_at").toInstant(),
                row.getTimestamp("created_at").toInstant(),
                row.getTimestamp("updated_at").toInstant()
        ), memberId, type);
    }

    private void stubS3Urls() throws Exception {
        PresignedPutObjectRequest upload = mock(PresignedPutObjectRequest.class);
        given(upload.url()).willReturn(URI.create("https://images.example.test/upload").toURL());
        given(upload.expiration()).willReturn(Instant.now().plusSeconds(300));
        given(s3Presigner.presignPutObject(ArgumentMatchers.<Consumer<PutObjectPresignRequest.Builder>>any()))
                .willReturn(upload);
        PresignedGetObjectRequest view = mock(PresignedGetObjectRequest.class);
        given(view.url()).willReturn(URI.create("https://images.example.test/view").toURL());
        given(s3Presigner.presignGetObject(ArgumentMatchers.<Consumer<GetObjectPresignRequest.Builder>>any()))
                .willReturn(view);
    }

    private record ConsentRow(
            long id, String version, Instant agreedAt, Instant withdrawnAt, Instant createdAt, Instant updatedAt
    ) {
    }
}
