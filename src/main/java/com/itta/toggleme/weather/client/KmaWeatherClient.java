package com.itta.toggleme.weather.client;

import com.itta.toggleme.weather.dto.WeatherResponse;
import com.itta.toggleme.weather.dto.WeatherResponse.Condition;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;

@Component
@Slf4j
public class KmaWeatherClient {

    private static final String OBSERVATION_URL = "https://apis.data.go.kr"
            + "/1360000/VilageFcstInfoService_2.0/getUltraSrtNcst";
    private static final DateTimeFormatter BASE_TIME_FORMAT = DateTimeFormatter.ofPattern("HHmm");

    private final String serviceKey;
    private final RestClient restClient;

    @Autowired
    public KmaWeatherClient(@Value("${kma.service-key:}") String serviceKey) {
        this(serviceKey, RestClient.builder().requestFactory(timeoutRequestFactory()));
    }

    KmaWeatherClient(String serviceKey, RestClient.Builder builder) {
        this.serviceKey = serviceKey;
        this.restClient = builder.build();
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return requestFactory;
    }

    public WeatherResponse getObservation(int nx, int ny, OffsetDateTime baseTime) {
        if (serviceKey.isBlank()) {
            return WeatherResponse.unavailable();
        }
        try {
            JsonNode response = restClient.get()
                    .uri(observationUri(nx, ny, baseTime))
                    .retrieve()
                    .body(JsonNode.class);
            return parseObservation(response, baseTime);
        } catch (RuntimeException e) {
            log.warn("{}", e.getClass().getSimpleName());
            return WeatherResponse.unavailable();
        }
    }

    private URI observationUri(int nx, int ny, OffsetDateTime baseTime) {
        // 키를 복원한 뒤 URI 변수로 넣어 '+', '/', '='를 한 번만 인코딩한다.
        String decodedKey = UriUtils.decode(serviceKey, StandardCharsets.UTF_8);
        return UriComponentsBuilder.fromUriString(OBSERVATION_URL)
                .queryParam("serviceKey", "{serviceKey}")
                .queryParam("numOfRows", 10)
                .queryParam("pageNo", 1)
                .queryParam("dataType", "JSON")
                .queryParam("base_date", baseTime.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE))
                .queryParam("base_time", baseTime.format(BASE_TIME_FORMAT))
                .queryParam("nx", nx)
                .queryParam("ny", ny)
                .encode()
                .buildAndExpand(decodedKey)
                .toUri();
    }

    private WeatherResponse parseObservation(JsonNode root, OffsetDateTime baseTime) {
        if (root == null) {
            throw new IllegalStateException();
        }
        JsonNode response = root.path("response");
        JsonNode items = response.path("body").path("items").path("item");
        if (!"00".equals(response.path("header").path("resultCode").asString()) || !items.isArray()) {
            throw new IllegalStateException();
        }

        Condition condition = null;
        Double temperature = null;
        for (JsonNode item : items) {
            String value = item.path("obsrValue").asString();
            switch (item.path("category").asString()) {
                case "PTY" -> condition = switch (value) {
                    case "0" -> Condition.CLEAR;
                    case "1", "2", "5", "6" -> Condition.RAIN;
                    case "3", "7" -> Condition.SNOW;
                    default -> throw new IllegalArgumentException();
                };
                case "T1H" -> temperature = Double.valueOf(value);
                default -> { }
            }
        }
        if (condition == null || temperature == null || !Double.isFinite(temperature)) {
            throw new IllegalStateException();
        }
        return new WeatherResponse(condition, temperature, baseTime);
    }
}
