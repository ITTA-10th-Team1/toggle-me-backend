package com.itta.toggleme.dashboard.controller;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.dashboard.dto.DashboardResponse;
import com.itta.toggleme.dashboard.service.DashboardService;
import com.itta.toggleme.global.exception.RecentErrors;
import com.itta.toggleme.global.security.DashboardSecurityConfig;
import com.itta.toggleme.global.security.PasswordEncoderConfig;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DashboardController.class)
@Import({DashboardSecurityConfig.class, PasswordEncoderConfig.class, RecentErrors.class})
@TestPropertySource(properties = {
        "admin.dashboard.username=dashboard",
        "admin.dashboard.password=secret"
})
class DashboardControllerTest {

    private static final String RECENT_ERRORS_PATH = "/api/v1/admin/dashboard/recent-errors";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardService dashboardService;

    @BeforeEach
    void setUp() {
        when(dashboardService.getDashboard(anyInt())).thenReturn(new DashboardResponse(
                Instant.parse("2026-11-14T00:00:00Z"),
                14,
                new DashboardResponse.Summary(10, 8, 30, 4),
                new DashboardResponse.Funnel(5, 4, 3, 1),
                new DashboardResponse.Analysis(10, 8, 1, 0, 1, 11.5, 24.5),
                List.of(new DashboardResponse.FurnitureItems("fridge", "냉장고", 3)),
                List.of(new DashboardResponse.Daily(LocalDate.of(2026, 11, 14), 2, 5))
        ));
    }

    @Test
    void 관리자_계정으로_대시보드_API와_화면에_접근한다() throws Exception {
        mockMvc.perform(get("/api/v1/admin/dashboard").with(httpBasic("dashboard", "secret")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.members").value(10))
                .andExpect(jsonPath("$.daily[0].items").value(5));

        mockMvc.perform(get("/admin.html").with(httpBasic("dashboard", "secret")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"members\"")))
                .andExpect(content().string(containsString("href=\"#overview\"")))
                .andExpect(content().string(containsString("href=\"#users\"")))
                .andExpect(content().string(containsString("href=\"#reports\"")))
                .andExpect(content().string(containsString("href=\"#ai\"")))
                .andExpect(content().string(containsString("href=\"#errors\"")));
    }

    @Test
    void 로고는_관리자_인증이_있어야_접근할_수_있다() throws Exception {
        mockMvc.perform(get("/admin-logo.png"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin-logo.png").with(httpBasic("dashboard", "wrong")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin-logo.png").with(httpBasic("dashboard", "secret")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
    }

    @Test
    void 인증이_없거나_틀리면_대시보드_접근을_거부한다() throws Exception {
        mockMvc.perform(get("/api/v1/admin/dashboard"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin.html").with(httpBasic("dashboard", "wrong")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 최근_서버_오류는_관리자만_조회하고_500_응답에는_내부_정보가_없다() throws Exception {
        when(dashboardService.getDashboard(anyInt())).thenThrow(new IllegalStateException("dashboard test failure"));

        mockMvc.perform(get("/api/v1/admin/dashboard").param("secret", "비공개")
                        .with(httpBasic("dashboard", "secret")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(content().string(not(containsString("dashboard test failure"))));

        mockMvc.perform(get(RECENT_ERRORS_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(RECENT_ERRORS_PATH).with(httpBasic("dashboard", "wrong")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(RECENT_ERRORS_PATH).with(httpBasic("dashboard", "secret")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$[0].occurredAt").isString())
                .andExpect(jsonPath("$[0].method").value("GET"))
                .andExpect(jsonPath("$[0].path").value("/api/v1/admin/dashboard"))
                .andExpect(jsonPath("$[0].type").value("java.lang.IllegalStateException"))
                .andExpect(jsonPath("$[0].message").value("dashboard test failure"));
    }

    @Test
    void 조회_기간은_1일부터_90일까지다() throws Exception {
        mockMvc.perform(get("/api/v1/admin/dashboard")
                        .param("days", "91")
                        .with(httpBasic("dashboard", "secret")))
                .andExpect(status().isBadRequest());
    }
}
