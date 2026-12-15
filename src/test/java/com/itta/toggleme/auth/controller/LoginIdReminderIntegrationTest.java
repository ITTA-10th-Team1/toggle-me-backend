package com.itta.toggleme.auth.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.VerifiedEmailTokens;
import com.itta.toggleme.auth.client.EmailSender;
import com.itta.toggleme.auth.domain.EmailVerificationPurpose;
import com.itta.toggleme.auth.exception.EmailSendFailedException;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.itta.toggleme.auth.service.EmailVerificationService;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 아이디 찾기를 실제 DB로 확인한다. 발송 실패 때 기록이 남지 않는지 보려고 테스트 트랜잭션을 쓰지 않는다. */
@SpringBootTest
@AutoConfigureMockMvc
class LoginIdReminderIntegrationTest {

    private static final String URL = "/api/v1/auth/login-id-reminder";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @Autowired
    private EmailVerificationService emailVerificationService;

    @MockitoBean
    private EmailSender emailSender;

    private final List<String> createdEmails = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String email : createdEmails) {
            List<Long> memberIds = jdbcTemplate.queryForList(
                    "select member_id from local_account where email = ?", Long.class, email);
            for (Long memberId : memberIds) {
                jdbcTemplate.update("delete from refresh_token where member_id = ?", memberId);
                jdbcTemplate.update("delete from local_account where member_id = ?", memberId);
                jdbcTemplate.update("delete from member where id = ?", memberId);
            }
            jdbcTemplate.update("delete from email_verification where email = ?", email);
        }
        createdEmails.clear();
    }

    @Test
    void 가입된_이메일이면_204이고_아이디를_메일로_보낸다() throws Exception {
        String email = newEmail();
        String loginId = signUp(email);

        request(email.toUpperCase()).andExpect(status().isNoContent());

        verify(emailSender).sendLoginId(email, loginId);
    }

    @Test
    void 가입되지_않은_이메일도_204이고_메일은_보내지_않는다() throws Exception {
        String email = newEmail();

        request(email).andExpect(status().isNoContent());
        request(email).andExpect(status().isNoContent());

        verify(emailSender, never()).sendLoginId(eq(email), anyString());
    }

    @Test
    void 탈퇴한_회원의_이메일에는_보내지_않는다() throws Exception {
        String email = newEmail();
        signUp(email);
        jdbcTemplate.update("update member set status = 'WITHDRAWN' where id = "
                + "(select member_id from local_account where email = ?)", email);

        request(email).andExpect(status().isNoContent());

        verify(emailSender, never()).sendLoginId(eq(email), anyString());
    }

    @Test
    void 연달아_60초_안에_다시_요청하면_429이고_메일은_한_번만_간다() throws Exception {
        String email = newEmail();
        String loginId = signUp(email);
        request(email).andExpect(status().isNoContent());

        request(email)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFICATION_TOO_MANY_REQUESTS"));

        verify(emailSender, times(1)).sendLoginId(email, loginId);
    }

    @Test
    void 메일_발송에_실패하면_502이고_바로_다시_요청할_수_있다() throws Exception {
        String email = newEmail();
        String loginId = signUp(email);
        doThrow(new EmailSendFailedException()).doNothing().when(emailSender).sendLoginId(email, loginId);

        request(email).andExpect(status().isBadGateway());
        request(email).andExpect(status().isNoContent());
    }

    @Test
    void 코드를_보내지_않는_용도로_코드_발송을_요청하면_어떤_메일도_보내지_않는다() {
        String email = newEmail();

        assertThatThrownBy(() -> emailVerificationService.issueCode(email, EmailVerificationPurpose.LOGIN_ID_REMINDER))
                .isInstanceOf(IllegalArgumentException.class);

        verify(emailSender, never()).sendVerificationCode(eq(email), anyString());
        verify(emailSender, never()).sendPasswordResetCode(eq(email), anyString());
    }

    @Test
    void 이메일_형식이_틀리면_400이다() throws Exception {
        request("not-an-email")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    private ResultActions request(String email) throws Exception {
        return mockMvc.perform(post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\"}".formatted(email)));
    }

    private String signUp(String email) throws Exception {
        String loginId = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String token = VerifiedEmailTokens.issue(emailVerificationRepository, email);
        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(("{\"loginId\":\"%s\",\"email\":\"%s\",\"emailVerificationToken\":\"%s\","
                                + "\"password\":\"password123\"}").formatted(loginId, email, token)))
                .andExpect(status().isCreated());
        return loginId;
    }

    private String newEmail() {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        createdEmails.add(email);
        return email;
    }
}
