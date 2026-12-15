package com.itta.toggleme.weather.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.weather.controller.WeatherController;
import com.itta.toggleme.weather.dto.WeatherResponse;
import com.itta.toggleme.weather.dto.WeatherResponse.Condition;
import com.itta.toggleme.weather.dto.WeatherResponse.Sky;
import com.itta.toggleme.weather.service.WeatherService;
import java.net.SocketTimeoutException;
import java.time.OffsetDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

class KmaWeatherClientTest {

    private static final String OBSERVATION_URL = "https://apis.data.go.kr"
            + "/1360000/VilageFcstInfoService_2.0/getUltraSrtNcst";
    private static final String FORECAST_URL = "https://apis.data.go.kr"
            + "/1360000/VilageFcstInfoService_2.0/getUltraSrtFcst";
    private static final OffsetDateTime BASE_TIME = OffsetDateTime.parse("2026-12-12T23:00:00+09:00");
    private static final OffsetDateTime FORECAST_BASE_TIME = BASE_TIME.minusMinutes(90);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    @ParameterizedTest
    @CsvSource({"0,CLEAR", "1,RAIN", "2,RAIN", "3,SNOW", "5,RAIN", "6,RAIN", "7,SNOW"})
    void 강수형태와_기온을_읽는다(String pty, Condition condition) {
        KmaWeatherClient client = new KmaWeatherClient("test-key", builder);
        server.expect(requestTo(startsWith(OBSERVATION_URL)))
                .andRespond(withSuccess(observation("00", pty), MediaType.APPLICATION_JSON));

        assertThat(client.getObservation(60, 127, BASE_TIME))
                .isEqualTo(new WeatherResponse(condition, 3.2, BASE_TIME, null));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test+key/=", "test%2Bkey%2F%3D"})
    void 원본_키와_인코딩된_키를_동일한_URI로_보낸다(String key) {
        KmaWeatherClient client = new KmaWeatherClient(key, builder);
        server.expect(requestTo(OBSERVATION_URL + "?serviceKey=test%2Bkey%2F%3D"
                        + "&numOfRows=10&pageNo=1&dataType=JSON&base_date=20261212&base_time=2300&nx=60&ny=127"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(observation("00", "0"), MediaType.APPLICATION_JSON));

        server.expect(requestTo(FORECAST_URL + "?serviceKey=test%2Bkey%2F%3D"
                        + "&numOfRows=60&pageNo=1&dataType=JSON&base_date=20261212&base_time=2130&nx=60&ny=127"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(forecast("1"), MediaType.APPLICATION_JSON));

        assertThat(client.getObservation(60, 127, BASE_TIME).condition()).isEqualTo(Condition.CLEAR);
        assertThat(client.getSkyForecast(60, 127, FORECAST_BASE_TIME)).isEqualTo(Sky.CLEAR);
        server.verify();
    }

    @ParameterizedTest
    @CsvSource({"1,CLEAR", "3,PARTLY_CLOUDY", "4,CLOUDY", "2,"})
    void 가장_이른_예보의_하늘_상태를_읽는다(String value, Sky sky) {
        KmaWeatherClient client = new KmaWeatherClient("test-key", builder);
        server.expect(requestTo(startsWith(FORECAST_URL)))
                .andRespond(withSuccess(forecast(value), MediaType.APPLICATION_JSON));

        assertThat(client.getSkyForecast(60, 127, FORECAST_BASE_TIME)).isEqualTo(sky);
        server.verify();
    }

    @Test
    void 예보가_비어있으면_하늘_상태가_null이다() {
        KmaWeatherClient client = new KmaWeatherClient("test-key", builder);
        server.expect(requestTo(startsWith(FORECAST_URL)))
                .andRespond(withSuccess("""
                        {"response":{"header":{"resultCode":"00"},"body":{"items":{"item":[]}}}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.getSkyForecast(60, 127, FORECAST_BASE_TIME)).isNull();
        server.verify();
    }

    @Test
    void 서비스키가_없으면_기상청을_호출하지_않는다() {
        KmaWeatherClient client = new KmaWeatherClient("", builder);

        assertThat(client.getObservation(60, 127, BASE_TIME)).isEqualTo(WeatherResponse.unavailable());
        assertThat(client.getSkyForecast(60, 127, FORECAST_BASE_TIME)).isNull();
        server.verify();
    }

    @ParameterizedTest
    @MethodSource("upstreamFailures")
    void 실황_실패는_네_필드가_null인_200을_반환한다(ResponseCreator failure) throws Exception {
        server.expect(requestTo(startsWith(OBSERVATION_URL))).andRespond(failure);
        MockMvc mockMvc = mockMvc(new KmaWeatherClient("test-key", builder));

        mockMvc.perform(get("/api/v1/weather").param("lat", "37.5665").param("lon", "126.9780"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.condition").value(nullValue()))
                .andExpect(jsonPath("$.temperature").value(nullValue()))
                .andExpect(jsonPath("$.observedAt").value(nullValue()))
                .andExpect(jsonPath("$.sky").value(nullValue()));
        server.verify();
    }

    @Test
    void 같은_격자의_동시_요청과_후속_요청은_실황과_예보를_한_번씩만_조회한다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        server.expect(ExpectedCount.once(), requestTo(startsWith(OBSERVATION_URL)))
                .andRespond(withSuccess(observation("00", "3"), MediaType.APPLICATION_JSON));
        server.expect(ExpectedCount.once(), requestTo(startsWith(FORECAST_URL)))
                .andRespond(withSuccess(forecast("4"), MediaType.APPLICATION_JSON));
        WeatherService service = new WeatherService(new KmaWeatherClient("test-key", builder));

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return service.getWeather(37.5665, 126.9780);
            });
            var second = executor.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return service.getWeather(37.5666, 126.9781);
            });
            start.countDown();
            WeatherResponse result = first.get(10, TimeUnit.SECONDS);

            assertThat(result.condition()).isEqualTo(Condition.SNOW);
            assertThat(result.sky()).isEqualTo(Sky.CLOUDY);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(result);
            assertThat(service.getWeather(37.5665, 126.9780)).isEqualTo(result);
        }
        server.verify();
    }

    @Test
    void 정상_응답에는_한국_표준시_관측_시각과_하늘_상태가_포함된다() throws Exception {
        server.expect(requestTo(startsWith(OBSERVATION_URL)))
                .andRespond(withSuccess(observation("00", "1"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith(FORECAST_URL)))
                .andRespond(withSuccess(forecast("3"), MediaType.APPLICATION_JSON));
        MockMvc mockMvc = mockMvc(new KmaWeatherClient("test-key", builder));

        mockMvc.perform(get("/api/v1/weather").param("lat", "37.5665").param("lon", "126.9780"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.condition").value("RAIN"))
                .andExpect(jsonPath("$.temperature").value(3.2))
                .andExpect(jsonPath("$.observedAt")
                        .value(matchesPattern("\\d{4}-\\d{2}-\\d{2}T\\d{2}:00:00\\+09:00")))
                .andExpect(jsonPath("$.sky").value("PARTLY_CLOUDY"));
        server.verify();
    }

    @Test
    void 예보_실패에도_실황은_정상_응답한다() throws Exception {
        server.expect(requestTo(startsWith(OBSERVATION_URL)))
                .andRespond(withSuccess(observation("00", "1"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith(FORECAST_URL))).andRespond(withServerError());
        MockMvc mockMvc = mockMvc(new KmaWeatherClient("test-key", builder));

        mockMvc.perform(get("/api/v1/weather").param("lat", "37.5665").param("lon", "126.9780"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.condition").value("RAIN"))
                .andExpect(jsonPath("$.temperature").value(3.2))
                .andExpect(jsonPath("$.observedAt")
                        .value(matchesPattern("\\d{4}-\\d{2}-\\d{2}T\\d{2}:00:00\\+09:00")))
                .andExpect(jsonPath("$.sky").value(nullValue()));
        server.verify();
    }

    private static Stream<ResponseCreator> upstreamFailures() {
        return Stream.of(
                withServerError(),
                withException(new SocketTimeoutException()),
                withSuccess(observation("03", "0"), MediaType.APPLICATION_JSON),
                withSuccess("{\"response\":{\"header\":{\"resultCode\":\"00\"}}}", MediaType.APPLICATION_JSON),
                withSuccess(observation("00", "9"), MediaType.APPLICATION_JSON),
                withSuccess(observation("00", "0").replace("3.2", "NaN"), MediaType.APPLICATION_JSON));
    }

    private static MockMvc mockMvc(KmaWeatherClient client) {
        return MockMvcBuilders.standaloneSetup(new WeatherController(new WeatherService(client))).build();
    }

    private static String forecast(String sky) {
        return """
                {"response":{"header":{"resultCode":"00"},"body":{"items":{"item":[
                  {"category":"SKY","fcstDate":"20261213","fcstTime":"0000","fcstValue":"4"},
                  {"category":"PTY","fcstDate":"20261212","fcstTime":"2200","fcstValue":"1"},
                  {"category":"SKY","fcstDate":"20261212","fcstTime":"2300","fcstValue":"3"},
                  {"category":"SKY","fcstDate":"20261212","fcstTime":"2200","fcstValue":"%s"}
                ]}}}}
                """.formatted(sky);
    }

    private static String observation(String resultCode, String pty) {
        return """
                {"response":{"header":{"resultCode":"%s"},"body":{"items":{"item":[
                  {"category":"REH","obsrValue":"61"},
                  {"category":"PTY","obsrValue":"%s"},
                  {"category":"T1H","obsrValue":"3.2"}
                ]}}}}
                """.formatted(resultCode, pty);
    }
}
