package com.itta.toggleme.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.itta.toggleme.auth.VerifiedEmailTokens;
import com.itta.toggleme.auth.client.GoogleIdTokenVerifier;
import com.itta.toggleme.auth.client.GoogleUserInfo;
import com.itta.toggleme.auth.client.KakaoOAuthClient;
import com.itta.toggleme.auth.exception.InvalidGoogleTokenException;
import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoUserInfo;
import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.SocialAccount;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.repository.SocialAccountRepository;
import java.util.Map;
import java.util.UUID;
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
class GuestLoginIntegrationTest {

    private static final String GUEST_URL = "/api/v1/auth/guest";
    private static final String CONVERT_LOCAL_URL = "/api/v1/auth/guest/convert/local";
    private static final String CONVERT_KAKAO_URL = "/api/v1/auth/guest/convert/kakao";
    private static final String CONVERT_KAKAO_CODE_URL = "/api/v1/auth/guest/convert/kakao/code";
    private static final String CONVERT_GOOGLE_URL = "/api/v1/auth/guest/convert/google";
    private static final String KAKAO_CODE_BODY =
            "{\"code\":\"auth-code\",\"redirectUri\":\"http://localhost:3000/oauth/kakao\"}";
    private static final String PASSWORD = "password123";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private LocalAccountRepository localAccountRepository;
    @Autowired
    private SocialAccountRepository socialAccountRepository;
    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @MockitoBean
    private KakaoClient kakaoClient;
    @MockitoBean
    private KakaoOAuthClient kakaoOAuthClient;
    @MockitoBean
    private GoogleIdTokenVerifier googleIdTokenVerifier;

    @Test
    void 게스트로_시작하면_계정_없는_임시_회원과_토큰을_받는다() throws Exception {
        Map<String, Object> body = startGuest();

        assertThat((String) body.get("accessToken")).isNotBlank();
        assertThat((String) body.get("refreshToken")).isNotBlank();
        assertThat((Boolean) body.get("guest")).isTrue();
        assertThat((Boolean) body.get("onboardingRequired")).isTrue();
        assertThat((String) body.get("onboardingStep")).isEqualTo("PROFILE");

        mockMvc.perform(get("/api/v1/members/me").header("Authorization", bearer(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guest").value(true))
                .andExpect(jsonPath("$.nickname").value("게스트"));
    }

    @Test
    void 게스트는_누를_때마다_새_회원이다() throws Exception {
        Map<String, Object> first = startGuest();
        Map<String, Object> second = startGuest();

        assertThat(memberIdOf(first)).isNotEqualTo(memberIdOf(second));
    }

    @Test
    void 일반_회원은_guest가_false로_내려간다() throws Exception {
        Member member = memberRepository.save(Member.create("user_" + randomSuffix(), "닉네임"));

        assertThat(member.isGuest()).isFalse();
    }

    @Test
    void 아이디로_가입_전환하면_같은_회원에_계정이_붙고_더_이상_게스트가_아니다() throws Exception {
        Map<String, Object> guest = startGuest();
        Long memberId = memberIdOf(guest);
        String loginId = randomLoginId();

        convertLocal(guest, loginId, randomEmail(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guest").value(false))
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        assertThat(localAccountRepository.findWithMemberByLoginId(loginId).orElseThrow().getMember().getId())
                .isEqualTo(memberId);
        assertThat(memberRepository.findById(memberId).orElseThrow().isGuest()).isFalse();
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void 이미_전환한_계정이나_일반_회원은_다시_전환할_수_없다() throws Exception {
        Map<String, Object> guest = startGuest();
        convertLocal(guest, randomLoginId(), randomEmail(), PASSWORD).andExpect(status().isOk());

        convertLocal(guest, randomLoginId(), randomEmail(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GUEST_ONLY"));
    }

    @Test
    void 이미_쓰는_아이디나_이메일로는_전환할_수_없고_게스트로_남는다() throws Exception {
        Map<String, Object> taken = startGuest();
        String takenLoginId = randomLoginId();
        String takenEmail = randomEmail();
        convertLocal(taken, takenLoginId, takenEmail, PASSWORD).andExpect(status().isOk());
        Map<String, Object> guest = startGuest();

        convertLocal(guest, takenLoginId, randomEmail(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOGIN_ID_ALREADY_EXISTS"));
        convertLocal(guest, randomLoginId(), takenEmail, PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        assertThat(memberRepository.findById(memberIdOf(guest)).orElseThrow().isGuest()).isTrue();
    }

    @Test
    void 이메일_인증_없이는_전환할_수_없다() throws Exception {
        Map<String, Object> guest = startGuest();

        mockMvc.perform(post(CONVERT_LOCAL_URL).header("Authorization", bearer(guest))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(localBody(randomLoginId(), randomEmail(), "no-such-token", PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFICATION_REQUIRED"));
    }

    @Test
    void 로그인하지_않으면_전환할_수_없다() throws Exception {
        mockMvc.perform(post(CONVERT_LOCAL_URL).contentType(MediaType.APPLICATION_JSON)
                        .content(localBody(randomLoginId(), randomEmail(), "token", PASSWORD)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(CONVERT_KAKAO_URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessToken\":\"kakao-token\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(CONVERT_KAKAO_CODE_URL).contentType(MediaType.APPLICATION_JSON)
                        .content(KAKAO_CODE_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(CONVERT_GOOGLE_URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"google-token\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 카카오로_전환하면_같은_회원에_카카오_계정이_붙는다() throws Exception {
        Map<String, Object> guest = startGuest();
        String kakaoId = randomSuffix();
        given(kakaoClient.getUserInfo("kakao-token")).willReturn(new KakaoUserInfo(kakaoId, "카카오"));

        convertKakao(guest, "kakao-token")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guest").value(false));

        assertThat(socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId).orElseThrow()
                .getMember().getId()).isEqualTo(memberIdOf(guest));
        assertThat(memberRepository.findById(memberIdOf(guest)).orElseThrow().isGuest()).isFalse();
    }

    @Test
    void 이미_다른_회원이_쓰는_카카오_계정으로는_전환할_수_없다() throws Exception {
        String kakaoId = randomSuffix();
        Member other = memberRepository.save(Member.create("user_" + randomSuffix(), "기존회원"));
        socialAccountRepository.save(SocialAccount.connect(other, SocialProvider.KAKAO, kakaoId));
        Map<String, Object> guest = startGuest();
        given(kakaoClient.getUserInfo("kakao-token")).willReturn(new KakaoUserInfo(kakaoId, "카카오"));

        convertKakao(guest, "kakao-token")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOCIAL_ACCOUNT_ALREADY_LINKED"));

        assertThat(memberRepository.findById(memberIdOf(guest)).orElseThrow().isGuest()).isTrue();
    }

    @Test
    void 카카오_토큰이_틀리면_401이고_게스트로_남는다() throws Exception {
        Map<String, Object> guest = startGuest();
        given(kakaoClient.getUserInfo(anyString())).willThrow(new InvalidKakaoTokenException());

        convertKakao(guest, "bad")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_KAKAO_TOKEN"));

        assertThat(memberRepository.findById(memberIdOf(guest)).orElseThrow().isGuest()).isTrue();
    }

    @Test
    void 일반_회원이_전환_API를_부르면_GUEST_ONLY다() throws Exception {
        Map<String, Object> guest = startGuest();
        convertLocal(guest, randomLoginId(), randomEmail(), PASSWORD).andExpect(status().isOk());
        given(kakaoClient.getUserInfo("kakao-token")).willReturn(new KakaoUserInfo(randomSuffix(), "카카오"));

        convertKakao(guest, "kakao-token")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GUEST_ONLY"));
    }

    @Test
    void 웹_인가_코드로도_같은_회원에_카카오_계정이_붙는다() throws Exception {
        Map<String, Object> guest = startGuest();
        String kakaoId = randomSuffix();
        given(kakaoOAuthClient.exchangeCode("auth-code", "http://localhost:3000/oauth/kakao"))
                .willReturn("web-token");
        given(kakaoClient.getUserInfo("web-token")).willReturn(new KakaoUserInfo(kakaoId, "카카오"));

        convert(guest, CONVERT_KAKAO_CODE_URL, KAKAO_CODE_BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guest").value(false));

        assertThat(socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId).orElseThrow()
                .getMember().getId()).isEqualTo(memberIdOf(guest));
    }

    @Test
    void 구글로_전환하면_같은_회원에_구글_계정이_붙고_로그인_방식이_GOOGLE이다() throws Exception {
        Map<String, Object> guest = startGuest();
        Long memberId = memberIdOf(guest);
        String googleId = randomSuffix();
        given(googleIdTokenVerifier.verify("google-token")).willReturn(new GoogleUserInfo(googleId, "구글"));

        convert(guest, CONVERT_GOOGLE_URL, "{\"idToken\":\"google-token\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guest").value(false));

        assertThat(socialAccountRepository.findWithMember(SocialProvider.GOOGLE, googleId).orElseThrow()
                .getMember().getId()).isEqualTo(memberId);
        mockMvc.perform(get("/api/v1/members/me").header("Authorization", bearer(guest)))
                .andExpect(jsonPath("$.loginType").value("GOOGLE"));
    }

    @Test
    void 이미_다른_회원이_쓰는_구글_계정으로는_전환할_수_없다() throws Exception {
        String googleId = randomSuffix();
        Member other = memberRepository.save(Member.create("user_" + randomSuffix(), "기존회원"));
        socialAccountRepository.save(SocialAccount.connect(other, SocialProvider.GOOGLE, googleId));
        Map<String, Object> guest = startGuest();
        given(googleIdTokenVerifier.verify("google-token")).willReturn(new GoogleUserInfo(googleId, "구글"));

        convert(guest, CONVERT_GOOGLE_URL, "{\"idToken\":\"google-token\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOCIAL_ACCOUNT_ALREADY_LINKED"));

        assertThat(memberRepository.findById(memberIdOf(guest)).orElseThrow().isGuest()).isTrue();
    }

    @Test
    void 구글_토큰이_틀리면_401이고_게스트로_남는다() throws Exception {
        Map<String, Object> guest = startGuest();
        given(googleIdTokenVerifier.verify("bad")).willThrow(new InvalidGoogleTokenException());

        convert(guest, CONVERT_GOOGLE_URL, "{\"idToken\":\"bad\"}")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"));

        assertThat(memberRepository.findById(memberIdOf(guest)).orElseThrow().isGuest()).isTrue();
    }

    private ResultActions convert(Map<String, Object> guest, String url, String body) throws Exception {
        return mockMvc.perform(post(url).header("Authorization", bearer(guest))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Map<String, Object> startGuest() throws Exception {
        String json = mockMvc.perform(post(GUEST_URL))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.parse(json).read("$");
    }

    private ResultActions convertLocal(Map<String, Object> guest, String loginId, String email, String password)
            throws Exception {
        String token = VerifiedEmailTokens.issue(emailVerificationRepository, email);
        return mockMvc.perform(post(CONVERT_LOCAL_URL).header("Authorization", bearer(guest))
                .contentType(MediaType.APPLICATION_JSON)
                .content(localBody(loginId, email, token, password)));
    }

    private ResultActions convertKakao(Map<String, Object> guest, String kakaoToken) throws Exception {
        return mockMvc.perform(post(CONVERT_KAKAO_URL).header("Authorization", bearer(guest))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accessToken\":\"" + kakaoToken + "\"}"));
    }

    private String localBody(String loginId, String email, String token, String password) {
        return "{\"loginId\":\"" + loginId + "\",\"email\":\"" + email + "\",\"emailVerificationToken\":\""
                + token + "\",\"password\":\"" + password + "\"}";
    }

    private String bearer(Map<String, Object> loginResponse) {
        return "Bearer " + (String) loginResponse.get("accessToken");
    }

    private Long memberIdOf(Map<String, Object> loginResponse) throws Exception {
        String json = mockMvc.perform(get("/api/v1/members/me").header("Authorization", bearer(loginResponse)))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.memberId")).longValue();
    }

    private String randomSuffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private String randomLoginId() {
        return "g" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private String randomEmail() {
        return randomSuffix() + "@example.com";
    }
}
