package com.itta.toggleme.auth.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.exception.KakaoApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Slf4j
@Component
@EnableConfigurationProperties(KakaoProperties.class)
public class KakaoClient {

    private static final String KAKAO_API_BASE_URL = "https://kapi.kakao.com";

    private final RestClient restClient;
    private final KakaoProperties kakaoProperties;

    @Autowired
    public KakaoClient(KakaoProperties kakaoProperties, MeterRegistry registry) {
        this(kakaoProperties, registry, RestClient.builder().requestFactory(timeoutRequestFactory()));
    }

    KakaoClient(KakaoProperties kakaoProperties, MeterRegistry registry, RestClient.Builder builder) {
        this.restClient = builder
                .baseUrl(KAKAO_API_BASE_URL)
                .requestInterceptor((request, body, execution) -> {
                    registry.counter("external.api.calls", "provider", "kakao", "api", request.getURI().getPath())
                            .increment();
                    return execution.execute(request, body);
                })
                .build();
        this.kakaoProperties = kakaoProperties;
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return requestFactory;
    }

    public KakaoUserInfo getUserInfo(String kakaoAccessToken) {
        verifyIssuedForThisApp(kakaoAccessToken);
        KakaoUserResponse response = get("/v2/user/me", kakaoAccessToken, KakaoUserResponse.class);
        return new KakaoUserInfo(String.valueOf(response.id()), response.nickname());
    }

    private void verifyIssuedForThisApp(String kakaoAccessToken) {
        KakaoTokenInfoResponse tokenInfo = get("/v1/user/access_token_info", kakaoAccessToken,
                KakaoTokenInfoResponse.class);
        if (!Objects.equals(tokenInfo.appId(), kakaoProperties.appId())) {
            throw new InvalidKakaoTokenException();
        }
    }

    private <T> T get(String uri, String kakaoAccessToken, Class<T> responseType) {
        try {
            ResponseEntity<T> result = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + kakaoAccessToken)
                    .retrieve()
                    .onStatus(status -> status.isSameCodeAs(HttpStatus.UNAUTHORIZED), (request, response) -> {
                        throw new InvalidKakaoTokenException();
                    })
                    .onStatus(HttpStatusCode::isError, (request, response) -> {
                        KakaoErrorResponse.logFailure(log, "user info", response.getStatusCode().value(), response);
                        throw new KakaoApiException();
                    })
                    .toEntity(responseType);
            T body = result.getBody();
            if (body == null) {
                log.warn("Kakao user info failed status={}", result.getStatusCode().value());
                throw new KakaoApiException();
            }
            return body;
        } catch (RestClientException e) {
            log.warn("Kakao user info failed exception={}", e.getClass().getSimpleName());
            throw new KakaoApiException();
        }
    }

    private record KakaoTokenInfoResponse(
            Long id,
            @JsonProperty("app_id") Long appId
    ) {
    }

    private record KakaoUserResponse(
            Long id,
            @JsonProperty("kakao_account") KakaoAccount kakaoAccount
    ) {

        String nickname() {
            if (kakaoAccount == null || kakaoAccount.profile() == null) {
                return null;
            }
            return kakaoAccount.profile().nickname();
        }
    }

    private record KakaoAccount(
            Profile profile
    ) {
    }

    private record Profile(
            String nickname
    ) {
    }
}
