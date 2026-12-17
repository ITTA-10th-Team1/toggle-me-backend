package com.itta.toggleme.weather.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.exception.RecentErrors;
import com.itta.toggleme.global.security.ErrorResponseWriter;
import com.itta.toggleme.global.security.SecurityConfig;
import com.itta.toggleme.weather.client.KmaWeatherClient;
import com.itta.toggleme.weather.service.WeatherService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = WeatherController.class, properties = "kma.service-key=")
@Import({
        SecurityConfig.class,
        ErrorResponseWriter.class,
        WeatherService.class,
        KmaWeatherClient.class,
        RecentErrors.class
})
class WeatherControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void 서비스키가_없으면_네_필드가_null인_200을_반환한다() throws Exception {
        mockMvc.perform(get("/api/v1/weather").with(jwt()).param("lat", "37.5665").param("lon", "126.9780"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.condition").value(nullValue()))
                .andExpect(jsonPath("$.temperature").value(nullValue()))
                .andExpect(jsonPath("$.observedAt").value(nullValue()))
                .andExpect(jsonPath("$.sky").value(nullValue()));
    }

    @ParameterizedTest
    @CsvSource({"32.99,126", "39.01,126", "37,123.99", "37,132.01", "NaN,126", "37,Infinity"})
    void 범위를_벗어난_좌표는_400을_반환한다(String lat, String lon) throws Exception {
        mockMvc.perform(get("/api/v1/weather").with(jwt()).param("lat", lat).param("lon", lon))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @ParameterizedTest
    @CsvSource({"lat,37", "lon,126"})
    void 좌표가_하나라도_빠지면_400을_반환한다(String parameter, String value) throws Exception {
        mockMvc.perform(get("/api/v1/weather").with(jwt()).param(parameter, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 인증이_없으면_401을_반환한다() throws Exception {
        mockMvc.perform(get("/api/v1/weather").param("lat", "37.5665").param("lon", "126.9780"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
