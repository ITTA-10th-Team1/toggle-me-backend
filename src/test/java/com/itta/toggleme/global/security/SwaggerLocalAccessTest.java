package com.itta.toggleme.global.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

// 관리자 계정을 설정하지 않은 로컬 개발 환경. 로컬 .env 값에 흔들리지 않게 비워 둔다
@SpringBootTest(properties = {
        "admin.dashboard.username=",
        "admin.dashboard.password="
})
@AutoConfigureMockMvc
class SwaggerLocalAccessTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 관리자_계정이_없으면_swagger는_로그인_없이_열린다() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }
}
