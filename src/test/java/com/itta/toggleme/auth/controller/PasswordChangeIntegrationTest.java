package com.itta.toggleme.auth.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.VerifiedEmailTokens;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.itta.toggleme.auth.service.TokenService;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.service.MemberService;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordChangeIntegrationTest {

    private static final String URL = "/api/v1/auth/password";
    private static final String OLD_PASSWORD = "old-password1";
    private static final String NEW_PASSWORD = "new-password1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private MemberService memberService;

    @Autowired
    private TokenService tokenService;

    private record Tokens(String loginId, String access, String refresh) {
    }

    @Test
    void 현재_비밀번호가_맞으면_새_비밀번호로_바뀌고_새_토큰을_받는다() throws Exception {
        Tokens account = signUp();

        String body = change(account.access(), OLD_PASSWORD, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        login(account.loginId(), OLD_PASSWORD).andExpect(status().isUnauthorized());
        login(account.loginId(), NEW_PASSWORD).andExpect(status().isOk());
        refresh(JsonPath.read(body, "$.refreshToken")).andExpect(status().isOk());
    }

    @Test
    void 비밀번호를_바꾸면_다른_기기의_refresh_token은_쓸_수_없다() throws Exception {
        Tokens account = signUp();
        String other = JsonPath.read(login(account.loginId(), OLD_PASSWORD)
                .andReturn().getResponse().getContentAsString(), "$.refreshToken");

        change(account.access(), OLD_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

        refresh(other).andExpect(status().isUnauthorized());
        refresh(account.refresh()).andExpect(status().isUnauthorized());
    }

    @Test
    void 현재_비밀번호가_틀리면_400이고_바뀌지_않는다() throws Exception {
        Tokens account = signUp();

        change(account.access(), "wrong-password1", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_MISMATCH"));

        login(account.loginId(), OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void 자체_계정이_없는_회원은_400이다() throws Exception {
        Member social = memberService.register("카카오회원");
        String access = tokenService.issue(social).accessToken();

        change(access, OLD_PASSWORD, NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LOCAL_ACCOUNT_REQUIRED"));
    }

    @Test
    void 정지_회원은_비밀번호를_확인하기_전에_403이고_바뀌지_않는다() throws Exception {
        Tokens account = signUp();
        setStatus(account.loginId(), "SUSPENDED");

        // 현재 비밀번호가 틀려도 정지 확인이 먼저라서 403이다(잠금·BCrypt 비교 전에 거절)
        change(account.access(), "wrong-password1", NEW_PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"));

        setStatus(account.loginId(), "ACTIVE");
        login(account.loginId(), OLD_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void 새_비밀번호가_8자보다_짧으면_400이다() throws Exception {
        Tokens account = signUp();

        change(account.access(), OLD_PASSWORD, "short1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(json(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    /** 테스트가 하나의 트랜잭션이라 SQL로 바꾼 값을 JPA가 보도록 캐시를 비운다. */
    private void setStatus(String loginId, String status) {
        entityManager.flush();
        jdbcTemplate.update("update member set status = ? where id = "
                + "(select member_id from local_account where login_id = ?)", status, loginId);
        entityManager.clear();
    }

    private Tokens signUp() throws Exception {
        String loginId = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String email = "user-" + UUID.randomUUID() + "@example.com";
        String token = VerifiedEmailTokens.issue(emailVerificationRepository, email);
        String body = mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(("{\"loginId\":\"%s\",\"email\":\"%s\",\"emailVerificationToken\":\"%s\","
                                + "\"password\":\"%s\"}").formatted(loginId, email, token, OLD_PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Tokens(loginId, JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.refreshToken"));
    }

    private ResultActions change(String access, String current, String next) throws Exception {
        return mockMvc.perform(put(URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(current, next)));
    }

    private String json(String current, String next) {
        return "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next);
    }

    private ResultActions login(String loginId, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"%s\",\"password\":\"%s\"}".formatted(loginId, password)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }
}
