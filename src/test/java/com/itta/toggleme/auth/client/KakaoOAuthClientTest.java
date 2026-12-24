package com.itta.toggleme.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.exception.KakaoApiException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class KakaoOAuthClientTest {

    private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    private static final String REDIRECT_URI = "https://www.toggleme.site/oauth/kakao";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private KakaoOAuthClient client(String clientSecret) {
        return new KakaoOAuthClient(new KakaoProperties(1L, "rest-key", clientSecret), registry, builder);
    }

    @Test
    void 인가_코드를_카카오_access_token으로_바꾼다() {
        KakaoOAuthClient client = client("secret");
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().formDataContains(java.util.Map.of(
                        "grant_type", "authorization_code",
                        "client_id", "rest-key",
                        "redirect_uri", REDIRECT_URI,
                        "code", "auth-code",
                        "client_secret", "secret")))
                .andRespond(withSuccess("{\"access_token\":\"kakao-token\",\"token_type\":\"bearer\"}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.exchangeCode("auth-code", REDIRECT_URI)).isEqualTo("kakao-token");
        assertThat(registry.get("external.api.calls").tags("provider", "kakao", "api", "/oauth/token")
                .counter().count()).isEqualTo(1);
    }

    @Test
    void Client_Secret이_비어_있으면_보내지_않는다() {
        KakaoOAuthClient client = client(" ");
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content().string(not(containsString("client_secret"))))
                .andRespond(withSuccess("{\"access_token\":\"kakao-token\"}", MediaType.APPLICATION_JSON));

        assertThat(client.exchangeCode("auth-code", REDIRECT_URI)).isEqualTo("kakao-token");
    }

    @Test
    void 틀리거나_이미_쓴_코드는_유효하지_않은_토큰으로_보고_오류_식별자만_기록한다(CapturedOutput output) {
        KakaoOAuthClient client = client(null);
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"error":"invalid_grant","error_code":"KOE320",
                                 "error_description":"authorization code not found for used-code"}
                                """));

        assertThatThrownBy(() -> client.exchangeCode("used-code", REDIRECT_URI))
                .isInstanceOf(InvalidKakaoTokenException.class);
        assertThat(output).contains("Kakao token exchange failed status=400 error=invalid_grant errorCode=KOE320")
                .doesNotContain("used-code", REDIRECT_URI, "rest-key");
    }

    @Test
    void 키_설정_오류는_카카오_서버_오류로_보고_오류_식별자만_기록한다(CapturedOutput output) {
        KakaoOAuthClient client = client("synthetic-client-secret");
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"error":"invalid_client","error_code":"KOE004","error_description":"invalid_grant",
                                 "request":"synthetic-client-secret synthetic-auth-code rest-key %s"}
                                """.formatted(REDIRECT_URI)));

        assertThatThrownBy(() -> client.exchangeCode("synthetic-auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);
        assertThat(output).contains("Kakao token exchange failed status=401 error=invalid_client errorCode=KOE004")
                .doesNotContain("invalid_grant", REDIRECT_URI, "synthetic-client-secret", "synthetic-auth-code",
                        "rest-key");
    }

    @Test
    void 깨진_오류_본문은_카카오_서버_오류로_보고_상태만_기록한다(CapturedOutput output) {
        KakaoOAuthClient client = client(null);
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\",\"error_description\":\"synthetic-body-marker\""));

        assertThatThrownBy(() -> client.exchangeCode("auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);
        assertThat(output).contains("Kakao token exchange failed status=400 error=null errorCode=null")
                .doesNotContain("synthetic-body-marker", "invalid_grant");
    }

    @Test
    void 오류_필드의_임의_문자열은_기록하지_않는다(CapturedOutput output) {
        KakaoOAuthClient client = client("synthetic-client-secret");
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"synthetic-auth-code\",\"error_code\":\"synthetic-client-secret\"}"));

        assertThatThrownBy(() -> client.exchangeCode("synthetic-auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);
        assertThat(output).contains("Kakao token exchange failed status=400 error=null errorCode=null")
                .doesNotContain("synthetic-auth-code", "synthetic-client-secret");
    }

    @Test
    void 카카오_장애나_시간_초과나_깨진_응답은_카카오_서버_오류로_본다(CapturedOutput output) {
        KakaoOAuthClient client = client(null);
        server.expect(requestTo(TOKEN_URL)).andRespond(withServerError());
        assertThatThrownBy(() -> client.exchangeCode("auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);

        server.reset();
        server.expect(requestTo(TOKEN_URL)).andRespond(request -> {
            throw new SocketTimeoutException("synthetic-exception-detail");
        });
        assertThatThrownBy(() -> client.exchangeCode("auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);
        assertThat(output).contains("Kakao token exchange failed exception=ResourceAccessException")
                .doesNotContain("synthetic-exception-detail");

        server.reset();
        server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("not-json", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.exchangeCode("auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);
    }

    @Test
    void REST_API_키가_없으면_카카오를_부르지_않고_서버_오류로_본다() {
        KakaoOAuthClient client = new KakaoOAuthClient(new KakaoProperties(1L, "", null), registry, builder);

        assertThatThrownBy(() -> client.exchangeCode("auth-code", REDIRECT_URI))
                .isInstanceOf(KakaoApiException.class);
        server.verify();
    }
}
