package com.itta.toggleme.auth.client;

import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 회원 탈퇴 때 카카오 앱 연결을 끊는다. 사용자 토큰 없이 Admin 키와 카카오 회원번호로 요청한다.
 * 실패해도 탈퇴는 진행한다(사용자가 카카오에서 먼저 연결을 끊은 경우도 실패로 온다). Admin 키·회원번호는 로그에 남기지 않는다.
 */
@Slf4j
@Component
public class KakaoUnlinkClient {

    private static final String BASE_URL = "https://kapi.kakao.com";

    private final RestClient restClient;
    private final String adminKey;

    @Autowired
    public KakaoUnlinkClient(@Value("${kakao.admin-key:}") String adminKey) {
        this(adminKey, RestClient.builder().requestFactory(timeoutRequestFactory()));
    }

    // 테스트에서 요청 팩토리가 가짜 서버로 바뀐 builder를 받는다
    KakaoUnlinkClient(String adminKey, RestClient.Builder builder) {
        this.restClient = builder.baseUrl(BASE_URL).build();
        this.adminKey = adminKey;
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return requestFactory;
    }

    public void unlink(String kakaoUserId) {
        // 키를 받기 전에도 배포할 수 있게 비어 있으면 건너뛴다
        if (!StringUtils.hasText(adminKey)) {
            log.warn("Kakao unlink skipped: KAKAO_ADMIN_KEY is not set");
            return;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("target_id_type", "user_id");
        form.add("target_id", kakaoUserId);
        try {
            restClient.post()
                    .uri("/v1/user/unlink")
                    .header(HttpHeaders.AUTHORIZATION, "KakaoAK " + adminKey)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, response) ->
                            KakaoErrorResponse.logFailure(log, "unlink", response.getStatusCode().value(), response))
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Kakao unlink failed exception={}", e.getClass().getSimpleName());
        }
    }
}
