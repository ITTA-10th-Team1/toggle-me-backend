package com.itta.toggleme.member.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.client.GoogleIdTokenVerifier;
import com.itta.toggleme.auth.client.GoogleUserInfo;
import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoOAuthClient;
import com.itta.toggleme.auth.client.KakaoUnlinkClient;
import com.itta.toggleme.auth.client.KakaoUserInfo;
import com.itta.toggleme.auth.domain.EmailVerification;
import com.itta.toggleme.auth.domain.EmailVerificationPurpose;
import com.itta.toggleme.auth.domain.RefreshToken;
import com.itta.toggleme.auth.exception.GoogleApiException;
import com.itta.toggleme.auth.exception.InvalidGoogleTokenException;
import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.exception.KakaoApiException;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.itta.toggleme.auth.repository.RefreshTokenRepository;
import com.itta.toggleme.follow.repository.FollowRepository;
import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemTag;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.item.repository.ItemTagRepository;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.ConsentFixtures;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.member.domain.SocialAccount;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.repository.SocialAccountRepository;
import com.itta.toggleme.member.service.MemberService;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberWithdrawalIntegrationTest {

    private static final String URL = "/api/v1/members/me";
    private static final String PASSWORD = "password123!";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ConsentService consentService;

    @Autowired
    private MemberService memberService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private LocalAccountRepository localAccountRepository;
    @Autowired
    private SocialAccountRepository socialAccountRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private FurnitureTypeRepository furnitureTypeRepository;
    @Autowired
    private ItemRepository itemRepository;
    @Autowired
    private ItemTagRepository itemTagRepository;
    @Autowired
    private ImageAnalysisRepository imageAnalysisRepository;
    @Autowired
    private FollowRepository followRepository;
    @Autowired
    private RefreshTokenRepository refreshTokenRepository;
    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @MockitoBean
    private KakaoClient kakaoClient;
    @MockitoBean
    private KakaoOAuthClient kakaoOAuthClient;
    @MockitoBean
    private KakaoUnlinkClient kakaoUnlinkClient;
    @MockitoBean
    private GoogleIdTokenVerifier googleIdTokenVerifier;
    @MockitoBean
    private ImageService imageService;

    private final List<Long> fixtureMemberIds = new ArrayList<>();
    private String fixtureEmail;

    @AfterEach
    void deleteCommittedFixtures() {
        // 요청 전 픽스처 생성이 실패했다면 테스트 트랜잭션이 롤백된다
        if (TestTransaction.isActive()) {
            return;
        }
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (Long id : fixtureMemberIds) {
                jdbcTemplate.update("delete from item where member_id = ?", id);
                jdbcTemplate.update("delete from image_analysis where member_id = ?", id);
                jdbcTemplate.update("""
                        delete rf from room_furniture rf
                        join room_floor f on f.id = rf.floor_id
                        join room r on r.id = f.room_id
                        where r.owner_id = ?
                        """, id);
                jdbcTemplate.update("""
                        delete f from room_floor f join room r on r.id = f.room_id where r.owner_id = ?
                        """, id);
                jdbcTemplate.update("delete from room where owner_id = ?", id);
                jdbcTemplate.update("delete from follow where follower_id = ? or followee_id = ?", id, id);
                jdbcTemplate.update("delete from refresh_token where member_id = ?", id);
                jdbcTemplate.update("delete from social_account where member_id = ?", id);
                jdbcTemplate.update("delete from local_account where member_id = ?", id);
                jdbcTemplate.update("delete from member where id = ?", id);
            }
            if (fixtureEmail != null) {
                jdbcTemplate.update("delete from email_verification where email = ?", fixtureEmail);
            }
        });
    }

    @Test
    void 비밀번호가_맞으면_회원과_회원이_만든_데이터를_모두_지운다() throws Exception {
        Member other = createMember("다른 회원");
        Member member = localMember();
        String email = localAccountRepository.findByMemberId(member.getId()).orElseThrow().getEmail();
        member.updateProfile("member_" + randomSuffix(), "토글러");
        ConsentFixtures.agreeRequired(consentService, member.getId());
        memberService.completeOnboarding(member.getId());
        Item item = Item.record(member, furnitureTypeRepository.findByCode("fridge").orElseThrow(),
                LocalDate.now(), "images/" + member.getId() + "/a.jpg", "메모", ItemVisibility.PUBLIC);
        item.recordOnFloor(2);
        itemRepository.save(item);
        itemTagRepository.save(ItemTag.of(item, "비빔밥", 0));
        imageAnalysisRepository.save(ImageAnalysis.request(member, "images/" + member.getId() + "/a.jpg", null));
        followRepository.insertIfAbsent(member.getId(), other.getId());
        followRepository.insertIfAbsent(other.getId(), member.getId());
        refreshTokenRepository.save(RefreshToken.issue(member, "session", "hash-" + randomSuffix(),
                Instant.now().plusSeconds(60)));
        emailVerificationRepository.save(EmailVerification.issue(email, EmailVerificationPurpose.SIGNUP, "code",
                Instant.now().plusSeconds(60)));
        Long roomId = jdbcTemplate.queryForObject("select id from room where owner_id = ?", Long.class,
                member.getId());
        List<Long> floorIds = jdbcTemplate.queryForList(
                "select id from room_floor where room_id = ? order by floor_number", Long.class, roomId);
        assertThat(floorIds).hasSize(2);
        assertThat(jdbcTemplate.update("""
                update room_furniture set floor_id = ? where floor_id = ? and variant_id in (
                    select variant.id from furniture_variant variant
                    join furniture_type type on type.id = variant.furniture_type_id where type.code = 'fridge'
                )
                """, floorIds.getLast(), floorIds.getFirst())).isOne();
        assertThat(count("select count(*) from room_furniture where floor_id = ?", floorIds.getFirst())).isPositive();
        assertThat(count("select count(*) from room_furniture where floor_id = ?", floorIds.getLast())).isOne();

        commitFixtures();
        mockMvc.perform(withdraw(member, "{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());

        Long id = member.getId();
        assertThat(count("select count(*) from member where id = ?", id)).isZero();
        assertThat(count("select count(*) from local_account where member_id = ?", id)).isZero();
        assertThat(count("select count(*) from member_consent where member_id = ?", id)).isZero();
        assertThat(count("select count(*) from email_verification where email = ?", email)).isZero();
        assertThat(count("select count(*) from refresh_token where member_id = ?", id)).isZero();
        assertThat(count("select count(*) from item where member_id = ?", id)).isZero();
        assertThat(count("select count(*) from item_tag where item_id = ?", item.getId())).isZero();
        assertThat(count("select count(*) from image_analysis where member_id = ?", id)).isZero();
        assertThat(count("select count(*) from follow where follower_id = ? or followee_id = ?", id, id)).isZero();
        assertThat(count("select count(*) from room where owner_id = ?", id)).isZero();
        assertThat(count("select count(*) from room_floor where room_id = ?", roomId)).isZero();
        for (Long floorId : floorIds) {
            assertThat(count("select count(*) from room_furniture where floor_id = ?", floorId)).isZero();
        }
        assertThat(count("select count(*) from member where id = ?", other.getId())).isOne();
    }

    @Test
    void 신고와_차단_행이_있는_회원도_탈퇴할_수_있다() throws Exception {
        Member member = localMember();
        Member other = createMember("다른 회원");
        Long id = member.getId();
        Long otherId = other.getId();

        jdbcTemplate.update("""
                insert into member_block (blocker_id, blocked_id, created_at, updated_at)
                values (?, ?, utc_timestamp(6), utc_timestamp(6)), (?, ?, utc_timestamp(6), utc_timestamp(6))
                """, id, otherId, otherId, id);
        jdbcTemplate.update("""
                insert into report (reporter_id, target_type, target_id, reason, status, created_at, updated_at)
                values (?, 'MEMBER', ?, 'OTHER', 'PENDING', utc_timestamp(6), utc_timestamp(6)),
                       (?, 'MEMBER', ?, 'OTHER', 'PENDING', utc_timestamp(6), utc_timestamp(6))
                """, id, otherId, otherId, id);

        commitFixtures();
        mockMvc.perform(withdraw(member, "{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(count("select count(*) from member where id = ?", id)).isZero();
        assertThat(count("select count(*) from member_block where blocker_id = ? or blocked_id = ?", id, id)).isZero();
        assertThat(count("select count(*) from report where reporter_id = ?", id)).isZero();
        assertThat(count("select count(*) from report where reporter_id = ? and target_id = ?", otherId, id)).isOne();
    }

    @Test
    void 탈퇴하면_그_회원을_대상으로_한_신고에만_탈퇴_시각을_남긴다() throws Exception {
        Member member = localMember();
        Member reporter = createMember("신고자");
        Member bystander = createMember("상관없는 회원");
        Long id = member.getId();
        Long reporterId = reporter.getId();
        // 기록 신고의 기록 번호는 이미 지워진 기록이어도 된다. 대상 회원 번호로 찾는다
        jdbcTemplate.update("""
                insert into report (reporter_id, target_type, target_id, target_member_id, reason, status,
                                    created_at, updated_at)
                values (?, 'MEMBER', ?, ?, 'OTHER', 'PENDING', utc_timestamp(6), utc_timestamp(6)),
                       (?, 'ITEM', 999999999, ?, 'SPAM', 'HIDDEN', utc_timestamp(6), utc_timestamp(6)),
                       (?, 'MEMBER', ?, ?, 'OTHER', 'PENDING', utc_timestamp(6), utc_timestamp(6))
                """, reporterId, id, id, reporterId, id, reporterId, bystander.getId(), bystander.getId());

        commitFixtures();
        mockMvc.perform(withdraw(member, "{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(count("select count(*) from report where target_member_id = ? and target_withdrawn_at is not null",
                id)).isEqualTo(2);
        assertThat(count("select count(*) from report where target_member_id = ? and target_withdrawn_at is null",
                bystander.getId())).isOne();
    }

    @Test
    void 비밀번호가_틀리거나_없으면_400이고_아무것도_지우지_않는다() throws Exception {
        Member member = localMember();
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"password\":\"wrong-password\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_REAUTH_FAILED"));
        mockMvc.perform(delete(URL).header("Authorization", bearer(member)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withdraw(member, "{\"password\":\"" + "a".repeat(101) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));

        assertThat(count("select count(*) from member where id = ?", member.getId())).isOne();
    }

    @Test
    void 카카오_계정은_다시_로그인한_카카오_회원번호가_같으면_지운다() throws Exception {
        String kakaoId = randomSuffix();
        Member member = kakaoMember(kakaoId);
        given(kakaoClient.getUserInfo("fresh-token")).willReturn(new KakaoUserInfo(kakaoId, "닉네임"));
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"kakaoAccessToken\":\"fresh-token\"}"))
                .andExpect(status().isNoContent());

        assertThat(count("select count(*) from member where id = ?", member.getId())).isZero();
        assertThat(count("select count(*) from social_account where member_id = ?", member.getId())).isZero();
    }

    @Test
    void 웹은_인가_코드로_다시_로그인해서_지운다() throws Exception {
        String kakaoId = randomSuffix();
        Member member = kakaoMember(kakaoId);
        given(kakaoOAuthClient.exchangeCode("code", "https://www.toggleme.site/oauth/kakao")).willReturn("web-token");
        given(kakaoClient.getUserInfo("web-token")).willReturn(new KakaoUserInfo(kakaoId, "닉네임"));
        commitFixtures();

        mockMvc.perform(withdraw(member,
                        "{\"kakaoCode\":\"code\",\"redirectUri\":\"https://www.toggleme.site/oauth/kakao\"}"))
                .andExpect(status().isNoContent());

        assertThat(count("select count(*) from member where id = ?", member.getId())).isZero();
    }

    @Test
    void 다른_카카오_계정이거나_토큰이_틀리거나_없으면_400이다() throws Exception {
        Member member = kakaoMember(randomSuffix());
        given(kakaoClient.getUserInfo("someone-else")).willReturn(new KakaoUserInfo("other-id", "닉네임"));
        given(kakaoClient.getUserInfo("expired")).willThrow(new InvalidKakaoTokenException());
        given(kakaoClient.getUserInfo("api-error")).willThrow(new KakaoApiException());
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"kakaoAccessToken\":\"someone-else\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_REAUTH_FAILED"));
        mockMvc.perform(withdraw(member, "{\"kakaoAccessToken\":\"expired\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withdraw(member, "{\"password\":\"카카오 회원은 비밀번호가 없다\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withdraw(member, "{\"kakaoAccessToken\":\"api-error\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("KAKAO_API_ERROR"));

        assertThat(count("select count(*) from member where id = ?", member.getId())).isOne();
    }

    @Test
    void 커밋한_뒤에만_사진과_카카오_연결을_정리한다() throws Exception {
        String kakaoId = randomSuffix();
        Member member = kakaoMember(kakaoId);
        String profileKey = "images/" + member.getId() + "/profile.jpg";
        member.changeProfileImage(profileKey);
        given(kakaoClient.getUserInfo(anyString())).willAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbcTemplate.queryForObject("select profile_object_key from member where id = ?",
                    String.class, member.getId())).isEqualTo(profileKey);
            return new KakaoUserInfo(kakaoId, "닉네임");
        });
        doAnswer(invocation -> {
            // 콜백의 영속성 컨텍스트와 독립된 트랜잭션에서 커밋 결과를 확인한다
            TransactionTemplate observer = new TransactionTemplate(transactionManager);
            observer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            observer.setReadOnly(true);
            Long remaining = observer.execute(status ->
                    count("select count(*) from member where id = ?", member.getId()));
            assertThat(remaining).isZero();
            return null;
        }).when(imageService).deleteAllUploadedBy(member.getId());
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"kakaoAccessToken\":\"fresh-token\"}"))
                .andExpect(status().isNoContent());

        verify(imageService).deleteAllUploadedBy(member.getId());
        verify(imageService, never()).delete(profileKey);
        verify(kakaoUnlinkClient).unlink(kakaoId);
    }

    private Member localMember() {
        Member member = createMember("토글러");
        String suffix = randomSuffix();
        fixtureEmail = suffix + "@example.com";
        localAccountRepository.save(LocalAccount.create(member, "login" + suffix, fixtureEmail,
                Instant.now(), passwordEncoder.encode(PASSWORD)));
        return member;
    }

    @Test
    void 구글_계정은_다시_로그인한_구글_회원번호가_같으면_지운다() throws Exception {
        String googleId = randomSuffix();
        Member member = googleMember(googleId);
        given(googleIdTokenVerifier.verify("fresh-id-token")).willReturn(new GoogleUserInfo(googleId, "닉네임"));
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"googleIdToken\":\"fresh-id-token\"}"))
                .andExpect(status().isNoContent());

        assertThat(count("select count(*) from member where id = ?", member.getId())).isZero();
        assertThat(count("select count(*) from social_account where member_id = ?", member.getId())).isZero();
        verify(kakaoUnlinkClient, never()).unlink(anyString());
    }

    @Test
    void 구글_계정은_다른_구글_계정이거나_토큰이_틀리거나_없으면_400이다() throws Exception {
        Member member = googleMember(randomSuffix());
        given(googleIdTokenVerifier.verify("someone-else")).willReturn(new GoogleUserInfo("other-id", "닉네임"));
        given(googleIdTokenVerifier.verify("expired")).willThrow(new InvalidGoogleTokenException());
        given(googleIdTokenVerifier.verify("api-error")).willThrow(new GoogleApiException());
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"googleIdToken\":\"someone-else\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_REAUTH_FAILED"));
        mockMvc.perform(withdraw(member, "{\"googleIdToken\":\"expired\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withdraw(member, "{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withdraw(member, "{\"googleIdToken\":\"api-error\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("GOOGLE_API_ERROR"));

        assertThat(count("select count(*) from member where id = ?", member.getId())).isOne();
    }

    @Test
    void 카카오_계정은_구글_토큰으로_지울_수_없다() throws Exception {
        String kakaoId = randomSuffix();
        Member member = kakaoMember(kakaoId);
        given(googleIdTokenVerifier.verify("id-token")).willReturn(new GoogleUserInfo(kakaoId, "닉네임"));
        commitFixtures();

        mockMvc.perform(withdraw(member, "{\"googleIdToken\":\"id-token\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_REAUTH_FAILED"));

        assertThat(count("select count(*) from member where id = ?", member.getId())).isOne();
    }

    @Test
    void 게스트는_본인_확인_없이_지울_수_있다() throws Exception {
        Member member = createMember("게스트");
        jdbcTemplate.update("update member set guest = true where id = ?", member.getId());
        commitFixtures();

        mockMvc.perform(delete(URL).header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());

        assertThat(count("select count(*) from member where id = ?", member.getId())).isZero();
    }

    @Test
    void 게스트가_아닌_계정이_없는_회원은_본인_확인_없이_지울_수_없다() throws Exception {
        Member member = createMember("계정없음");
        commitFixtures();

        mockMvc.perform(delete(URL).header("Authorization", bearer(member)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_REAUTH_FAILED"));

        assertThat(count("select count(*) from member where id = ?", member.getId())).isOne();
    }

    private Member googleMember(String googleId) {
        Member member = createMember("토글러");
        socialAccountRepository.save(SocialAccount.connect(member, SocialProvider.GOOGLE, googleId));
        return member;
    }

    private Member kakaoMember(String kakaoId) {
        Member member = createMember("토글러");
        socialAccountRepository.save(SocialAccount.connect(member, SocialProvider.KAKAO, kakaoId));
        return member;
    }

    private Member createMember(String nickname) {
        Member member = memberRepository.save(Member.create("user_" + randomSuffix(), nickname));
        fixtureMemberIds.add(member.getId());
        return member;
    }

    private void commitFixtures() {
        TestTransaction.flagForCommit();
        TestTransaction.end();
    }

    private MockHttpServletRequestBuilder withdraw(Member member, String body) {
        return delete(URL).header("Authorization", bearer(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String bearer(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    private long count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Long.class, args);
    }

    private String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
