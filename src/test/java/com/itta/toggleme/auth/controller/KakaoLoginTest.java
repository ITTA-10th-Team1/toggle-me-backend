package com.itta.toggleme.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoOAuthClient;
import com.itta.toggleme.auth.client.KakaoUserInfo;
import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.exception.KakaoApiException;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.repository.SocialAccountRepository;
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
class KakaoLoginTest {

    private static final String KAKAO_LOGIN_URL = "/api/v1/auth/oauth/kakao";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @MockitoBean
    private KakaoClient kakaoClient;

    @MockitoBean
    private KakaoOAuthClient kakaoOAuthClient;

    @Test
    void 처음_로그인하면_회원가입_후_토큰을_발급한다() throws Exception {
        String kakaoId = randomKakaoId();
        given(kakaoClient.getUserInfo(anyString())).willReturn(new KakaoUserInfo(kakaoId, "카카오닉네임"));

        mockMvc.perform(post(KAKAO_LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessToken\":\"kakao-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.onboardingRequired").value(true))
                .andExpect(jsonPath("$.onboardingStep").value("PROFILE"));

        assertThat(socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId))
                .hasValueSatisfying(account -> {
                    assertThat(account.getMember().getNickname()).isEqualTo("카카오닉네임");
                    assertThat(account.getMember().getHandle()).startsWith("user_");
                });
    }

    @Test
    void 카카오_닉네임에_금칙어가_있으면_기본_닉네임으로_가입한다() throws Exception {
        String kakaoId = randomKakaoId();
        given(kakaoClient.getUserInfo(anyString())).willReturn(new KakaoUserInfo(kakaoId, "별명 FuCk"));

        login().andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        assertThat(socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId))
                .hasValueSatisfying(account -> assertThat(account.getMember().getNickname()).isEqualTo("토글러"));
    }

    @Test
    void 온보딩을_마치지_않은_회원은_다시_로그인해도_온보딩이_필요하다() throws Exception {
        String kakaoId = randomKakaoId();
        given(kakaoClient.getUserInfo(anyString())).willReturn(new KakaoUserInfo(kakaoId, "카카오닉네임"));
        login().andExpect(status().isOk());
        Long memberId = findMemberId(kakaoId);

        login()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingRequired").value(true))
                .andExpect(jsonPath("$.onboardingStep").value("PROFILE"));

        assertThat(findMemberId(kakaoId)).isEqualTo(memberId);
    }

    @Test
    void 온보딩을_마친_회원은_온보딩이_필요하지_않다() throws Exception {
        String kakaoId = randomKakaoId();
        given(kakaoClient.getUserInfo(anyString())).willReturn(new KakaoUserInfo(kakaoId, "카카오닉네임"));
        login().andExpect(status().isOk());
        socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId)
                .orElseThrow()
                .getMember()
                .updateProfile("kakao_done", "카카오닉네임");
        socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId)
                .orElseThrow().getMember().completeOnboarding();

        login().andExpect(status().isOk()).andExpect(jsonPath("$.onboardingStep").value("DONE"));

        login()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingRequired").value(false));
    }

    @Test
    void 카카오_토큰이_유효하지_않으면_401을_반환한다() throws Exception {
        given(kakaoClient.getUserInfo(anyString())).willThrow(new InvalidKakaoTokenException());

        mockMvc.perform(post(KAKAO_LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessToken\":\"invalid\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_KAKAO_TOKEN"));
    }

    @Test
    void 카카오_토큰이_비어_있으면_400을_반환한다() throws Exception {
        mockMvc.perform(post(KAKAO_LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessToken\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("accessToken"));
    }

    @Test
    void 웹은_인가_코드로_로그인하고_앱_로그인과_같은_응답을_받는다() throws Exception {
        String kakaoId = randomKakaoId();
        String redirectUri = "https://www.toggleme.site/oauth/kakao";
        given(kakaoOAuthClient.exchangeCode("auth-code", redirectUri)).willReturn("kakao-token");
        given(kakaoClient.getUserInfo("kakao-token")).willReturn(new KakaoUserInfo(kakaoId, "카카오닉네임"));

        mockMvc.perform(post(KAKAO_LOGIN_URL + "/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"auth-code\",\"redirectUri\":\"%s\"}".formatted(redirectUri)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.onboardingStep").value("PROFILE"));

        assertThat(socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId)).isPresent();
    }

    @Test
    void 인가_코드가_유효하지_않으면_401을_반환한다() throws Exception {
        given(kakaoOAuthClient.exchangeCode(anyString(), anyString())).willThrow(new InvalidKakaoTokenException());

        mockMvc.perform(post(KAKAO_LOGIN_URL + "/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"used\",\"redirectUri\":\"https://www.toggleme.site/oauth/kakao\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_KAKAO_TOKEN"));
    }

    @Test
    void 카카오_서버_오류면_502를_반환한다() throws Exception {
        given(kakaoOAuthClient.exchangeCode(anyString(), anyString())).willThrow(new KakaoApiException());

        mockMvc.perform(post(KAKAO_LOGIN_URL + "/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"auth-code\",\"redirectUri\":\"https://www.toggleme.site/oauth/kakao\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("KAKAO_API_ERROR"));
    }

    @Test
    void 인가_코드나_redirectUri가_비어_있으면_카카오를_부르지_않고_400을_반환한다() throws Exception {
        mockMvc.perform(post(KAKAO_LOGIN_URL + "/code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\",\"redirectUri\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));

        verifyNoInteractions(kakaoOAuthClient);
    }

    private ResultActions login() throws Exception {
        return mockMvc.perform(post(KAKAO_LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accessToken\":\"kakao-token\"}"));
    }

    private Long findMemberId(String kakaoId) {
        return socialAccountRepository.findWithMember(SocialProvider.KAKAO, kakaoId)
                .orElseThrow()
                .getMember()
                .getId();
    }

    private String randomKakaoId() {
        return UUID.randomUUID().toString().substring(0, 18);
    }
}
