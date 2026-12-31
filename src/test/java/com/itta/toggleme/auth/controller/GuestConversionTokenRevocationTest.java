package com.itta.toggleme.auth.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.VerifiedEmailTokens;
import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoUserInfo;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.jayway.jsonpath.JsonPath;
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
class GuestConversionTokenRevocationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private EmailVerificationRepository emailVerificationRepository;
    @MockitoBean
    private KakaoClient kakaoClient;

    @Test
    void 아이디로_전환하면_게스트_때_refresh_token은_못_쓰고_새_토큰은_쓸_수_있다() throws Exception {
        String guest = startGuest();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = suffix + "@example.com";
        String token = VerifiedEmailTokens.issue(emailVerificationRepository, email);

        String converted = convert(guest, "/api/v1/auth/guest/convert/local",
                "{\"loginId\":\"g" + suffix + "\",\"email\":\"" + email + "\",\"emailVerificationToken\":\""
                        + token + "\",\"password\":\"password123\"}");

        refresh(guest).andExpect(status().isUnauthorized());
        refresh(converted).andExpect(status().isOk());
    }

    @Test
    void 카카오로_전환해도_게스트_때_refresh_token은_못_쓴다() throws Exception {
        String guest = startGuest();
        given(kakaoClient.getUserInfo("kakao-token"))
                .willReturn(new KakaoUserInfo(UUID.randomUUID().toString(), "카카오"));

        String converted = convert(guest, "/api/v1/auth/guest/convert/kakao", "{\"accessToken\":\"kakao-token\"}");

        refresh(guest).andExpect(status().isUnauthorized());
        refresh(converted).andExpect(status().isOk());
    }

    private String startGuest() throws Exception {
        return mockMvc.perform(post("/api/v1/auth/guest"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private String convert(String loginResponse, String url, String body) throws Exception {
        String accessToken = JsonPath.read(loginResponse, "$.accessToken");
        return mockMvc.perform(post(url).header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private ResultActions refresh(String loginResponse) throws Exception {
        String refreshToken = JsonPath.read(loginResponse, "$.refreshToken");
        return mockMvc.perform(post("/api/v1/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"));
    }
}
