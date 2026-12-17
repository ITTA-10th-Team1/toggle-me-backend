package com.itta.toggleme.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.client.GoogleIdTokenVerifier;
import com.itta.toggleme.auth.client.GoogleUserInfo;
import com.itta.toggleme.auth.exception.GoogleApiException;
import com.itta.toggleme.auth.exception.InvalidGoogleTokenException;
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
class GoogleLoginTest {

    private static final String URL = "/api/v1/auth/oauth/google";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @MockitoBean
    private GoogleIdTokenVerifier googleIdTokenVerifier;

    @Test
    void 처음_로그인하면_회원가입_후_토큰을_발급한다() throws Exception {
        String googleId = randomGoogleId();
        given(googleIdTokenVerifier.verify("id-token")).willReturn(new GoogleUserInfo(googleId, "구글닉네임"));

        login("id-token")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.onboardingRequired").value(true));

        assertThat(socialAccountRepository.findWithMember(SocialProvider.GOOGLE, googleId))
                .hasValueSatisfying(account -> assertThat(account.getMember().getNickname())
                        .isEqualTo("구글닉네임"));
    }

    @Test
    void 두_번째_로그인은_같은_회원으로_들어간다() throws Exception {
        String googleId = randomGoogleId();
        given(googleIdTokenVerifier.verify("id-token")).willReturn(new GoogleUserInfo(googleId, "구글닉네임"));

        login("id-token").andExpect(status().isOk());
        Long firstMemberId = socialAccountRepository.findWithMember(SocialProvider.GOOGLE, googleId)
                .orElseThrow().getMember().getId();
        login("id-token").andExpect(status().isOk());

        assertThat(socialAccountRepository.findWithMember(SocialProvider.GOOGLE, googleId)
                .orElseThrow().getMember().getId()).isEqualTo(firstMemberId);
    }

    @Test
    void 구글_회원번호가_같아도_카카오_계정과는_다른_회원이다() throws Exception {
        String sameId = randomGoogleId();
        given(googleIdTokenVerifier.verify("id-token")).willReturn(new GoogleUserInfo(sameId, "구글닉네임"));

        login("id-token").andExpect(status().isOk());

        assertThat(socialAccountRepository.findWithMember(SocialProvider.KAKAO, sameId)).isEmpty();
    }

    @Test
    void 토큰이_올바르지_않으면_401이다() throws Exception {
        given(googleIdTokenVerifier.verify("bad")).willThrow(new InvalidGoogleTokenException());

        login("bad")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"));
    }

    @Test
    void 구글_공개키를_못_가져오면_502이다() throws Exception {
        given(googleIdTokenVerifier.verify("any")).willThrow(new GoogleApiException());

        login("any")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("GOOGLE_API_ERROR"));
    }

    @Test
    void 토큰이_비어_있으면_400이다() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    private ResultActions login(String idToken) throws Exception {
        return mockMvc.perform(post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idToken\":\"" + idToken + "\"}"));
    }

    private String randomGoogleId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 21);
    }
}
