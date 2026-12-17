package com.itta.toggleme.weather.client;

import com.itta.toggleme.weather.dto.WeatherResponse;
import com.itta.toggleme.weather.dto.WeatherResponse.Condition;
import com.itta.toggleme.weather.dto.WeatherResponse.Sky;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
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

    private static final String API_URL = "https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0";
    private static final String OBSERVATION_URL = API_URL + "/getUltraSrtNcst";
    private static final String FORECAST_URL = API_URL + "/getUltraSrtFcst";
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
            JsonNode items = getItems(OBSERVATION_URL, 10, nx, ny, baseTime);
            return parseObservation(items, baseTime);
        } catch (RuntimeException e) {
            log.warn("{}", e.getClass().getSimpleName());
            return WeatherResponse.unavailable();
        }
    }

    public Sky getSkyForecast(int nx, int ny, OffsetDateTime baseTime) {
        if (serviceKey.isBlank()) {
            return null;
        }
        try {
            JsonNode items = getItems(FORECAST_URL, 60, nx, ny, baseTime);
            return items.valueStream()
                    .filter(item -> "SKY".equals(item.path("category").asString()))
                    .filter(item -> item.hasNonNull("fcstDate") && item.hasNonNull("fcstTime"))
                    .min(Comparator.comparing((JsonNode item) -> item.path("fcstDate").asString())
                            .thenComparing(item -> item.path("fcstTime").asString()))
                    .map(item -> switch (item.path("fcstValue").asString("")) {
                        case "1" -> Sky.CLEAR;
                        case "3" -> Sky.PARTLY_CLOUDY;
                        case "4" -> Sky.CLOUDY;
                        default -> null;
                    })
                    .orElse(null);
        } catch (RuntimeException e) {
            log.warn("{}", e.getClass().getSimpleName());
            return null;
        }
    }

    private URI requestUri(String url, int numOfRows, int nx, int ny, OffsetDateTime baseTime) {
        // 키를 복원한 뒤 URI 변수로 넣어 '+', '/', '='를 한 번만 인코딩한다.
        String decodedKey = UriUtils.decode(serviceKey, StandardCharsets.UTF_8);
        return UriComponentsBuilder.fromUriString(url)
                .queryParam("serviceKey", "{serviceKey}")
                .queryParam("numOfRows", numOfRows)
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

    private JsonNode getItems(String url, int numOfRows, int nx, int ny, OffsetDateTime baseTime) {
        JsonNode root = restClient.get()
                .uri(requestUri(url, numOfRows, nx, ny, baseTime))
                .retrieve()
                .body(JsonNode.class);
        if (root == null) {
            throw new IllegalStateException();
        }
        JsonNode response = root.path("response");
        JsonNode items = response.path("body").path("items").path("item");
        if (!"00".equals(response.path("header").path("resultCode").asString()) || !items.isArray()) {
            throw new IllegalStateException();
        }
        return items;
    }

    private WeatherResponse parseObservation(JsonNode items, OffsetDateTime baseTime) {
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
        return new WeatherResponse(condition, temperature, baseTime, null);
    }
}
