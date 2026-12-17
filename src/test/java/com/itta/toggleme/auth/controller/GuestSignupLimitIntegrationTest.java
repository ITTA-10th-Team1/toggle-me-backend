package com.itta.toggleme.auth.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "auth.guest.hourly-limit=2")
@AutoConfigureMockMvc
@Transactional
class GuestSignupLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 한_시간에_만들_수_있는_게스트_수를_넘으면_429다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/guest")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/guest")).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/guest"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("GUEST_SIGNUP_TOO_MANY_REQUESTS"));
    }
}
