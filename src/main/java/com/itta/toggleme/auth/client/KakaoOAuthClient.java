package com.itta.toggleme.auth.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.exception.KakaoApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClient;

/**
 * 웹 카카오 로그인. 카카오 SDK가 웹에서는 인가 코드만 주므로 서버가 코드를 카카오 access token으로 바꾼다.
 * 인가 코드·토큰은 로그에 남기지 않는다.
 */
@Component
@EnableConfigurationProperties(KakaoProperties.class)
public class KakaoOAuthClient {

    private static final String BASE_URL = "https://kauth.kakao.com";

    private final RestClient restClient;
    private final KakaoProperties properties;

    @Autowired
    public KakaoOAuthClient(KakaoProperties properties, MeterRegistry registry) {
        this(properties, registry, RestClient.builder().requestFactory(timeoutRequestFactory()));
    }

    // 테스트에서 요청 팩토리가 가짜 서버로 바뀐 builder를 받는다
    KakaoOAuthClient(KakaoProperties properties, MeterRegistry registry, RestClient.Builder builder) {
        this.restClient = builder
                .baseUrl(BASE_URL)
                .requestInterceptor((request, body, execution) -> {
                    registry.counter("external.api.calls", "provider", "kakao", "api", request.getURI().getPath())
                            .increment();
                    return execution.execute(request, body);
                })
                .build();
        this.properties = properties;
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return requestFactory;
    }

    // 코드가 틀렸거나 이미 썼으면(invalid_grant) 401, 키 설정 오류·카카오 장애·시간 초과는 502
    public String exchangeCode(String code, String redirectUri) {
        if (!StringUtils.hasText(properties.restApiKey())) {
            throw new KakaoApiException();
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", properties.restApiKey());
        form.add("redirect_uri", redirectUri);
        form.add("code", code);
        if (StringUtils.hasText(properties.clientSecret())) {
            form.add("client_secret", properties.clientSecret());
        }
        try {
            TokenResponse body = restClient.post()
                    .uri("/oauth/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        String error = new String(response.getBody().readAllBytes());
                        if (error.contains("\"invalid_grant\"")) {
                            throw new InvalidKakaoTokenException();
                        }
                        throw new KakaoApiException();
                    })
                    .onStatus(HttpStatusCode::isError, (request, response) -> {
                        throw new KakaoApiException();
                    })
                    .body(TokenResponse.class);
            if (body == null || !StringUtils.hasText(body.accessToken())) {
                throw new KakaoApiException();
            }
            return body.accessToken();
        } catch (RestClientException e) {
            // 시간 초과·연결 실패, 2xx인데 응답 JSON이 깨진 경우
            throw new KakaoApiException();
        }
    }

    private record TokenResponse(@JsonProperty("access_token") String accessToken) {
    }
}
