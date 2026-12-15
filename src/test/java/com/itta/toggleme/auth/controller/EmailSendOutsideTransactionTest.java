package com.itta.toggleme.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.VerifiedEmailTokens;
import com.itta.toggleme.auth.client.EmailSender;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 메일 서버를 기다리는 동안 DB 연결을 잡지 않는지 확인한다. 실제 트랜잭션 경계를 보려고 테스트 트랜잭션을 쓰지 않는다. */
@SpringBootTest
@AutoConfigureMockMvc
class EmailSendOutsideTransactionTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EmailVerificationRepository emailVerificationRepository;

    @MockitoBean
    private EmailSender emailSender;

    private final List<String> createdEmails = new ArrayList<>();
    private final List<Boolean> transactionActiveWhileSending = new ArrayList<>();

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
    void 가입_인증_메일은_트랜잭션_밖에서_보낸다() throws Exception {
        String email = newEmail();
        doAnswer(recordTransaction()).when(emailSender).sendVerificationCode(eq(email), anyString());

        request("/api/v1/auth/email-verifications", email).andExpect(status().isNoContent());

        assertThat(transactionActiveWhileSending).containsExactly(false);
    }

    @Test
    void 비밀번호_재설정_메일은_트랜잭션_밖에서_보낸다() throws Exception {
        String email = signUp();
        doAnswer(recordTransaction()).when(emailSender).sendPasswordResetCode(eq(email), anyString());

        request("/api/v1/auth/password-reset/codes", email).andExpect(status().isNoContent());

        assertThat(transactionActiveWhileSending).containsExactly(false);
    }

    @Test
    void 아이디_안내_메일은_트랜잭션_밖에서_보낸다() throws Exception {
        String email = signUp();
        doAnswer(recordTransaction()).when(emailSender).sendLoginId(eq(email), anyString());

        request("/api/v1/auth/login-id-reminder", email).andExpect(status().isNoContent());

        assertThat(transactionActiveWhileSending).containsExactly(false);
    }

    private Answer<Void> recordTransaction() {
        return invocation -> {
            transactionActiveWhileSending.add(TransactionSynchronizationManager.isActualTransactionActive());
            return null;
        };
    }

    private ResultActions request(String url, String email) throws Exception {
        return mockMvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\"}".formatted(email)));
    }

    private String signUp() throws Exception {
        String email = newEmail();
        String loginId = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String token = VerifiedEmailTokens.issue(emailVerificationRepository, email);
        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(("{\"loginId\":\"%s\",\"email\":\"%s\",\"emailVerificationToken\":\"%s\","
                                + "\"password\":\"password123\"}").formatted(loginId, email, token)))
                .andExpect(status().isCreated());
        return email;
    }

    private String newEmail() {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        createdEmails.add(email);
        return email;
    }
}
