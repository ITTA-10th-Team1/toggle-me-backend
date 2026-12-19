package com.itta.toggleme.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.exception.KakaoApiException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class KakaoClientTest {

    private static final String TOKEN_INFO_URL = "https://kapi.kakao.com/v1/user/access_token_info";
    private static final String USER_INFO_URL = "https://kapi.kakao.com/v2/user/me";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final KakaoClient client = new KakaoClient(new KakaoProperties(1L, "rest-key", null), registry, builder);

    @Test
    void 토큰_확인과_사용자_정보_요청을_각각_집계한다() {
        server.expect(requestTo(TOKEN_INFO_URL))
                .andRespond(withSuccess("{\"id\":10,\"app_id\":1}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(USER_INFO_URL))
                .andRespond(withSuccess("{\"id\":10}", MediaType.APPLICATION_JSON));

        client.getUserInfo("token");

        server.verify();
        assertThat(registry.get("external.api.calls").tags("provider", "kakao", "api", "/v1/user/access_token_info")
                .counter().count()).isEqualTo(1);
        assertThat(registry.get("external.api.calls").tags("provider", "kakao", "api", "/v2/user/me")
                .counter().count()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"code":-2,"msg":"synthetic-access-token synthetic-auth-code rest-key"} | status=400 code=-2
            {"code":-2,"msg":"synthetic-access-token synthetic-auth-code rest-key"  | status=400
            """)
    void 사용자_정보_오류는_카카오_서버_오류로_보고_상태와_오류_코드만_기록한다(
            String body, String expectedLog, CapturedOutput output) {
        server.expect(requestTo(TOKEN_INFO_URL))
                .andRespond(withSuccess("{\"id\":10,\"app_id\":1}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(USER_INFO_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body(body));

        assertThatThrownBy(() -> client.getUserInfo("synthetic-access-token"))
                .isInstanceOf(KakaoApiException.class);
        assertThat(output).contains("Kakao user info failed " + expectedLog + System.lineSeparator())
                .doesNotContain("synthetic-access-token", "synthetic-auth-code", "rest-key");
    }

    @Test
    void 카카오_401은_유효하지_않은_토큰으로_본다(CapturedOutput output) {
        server.expect(requestTo(TOKEN_INFO_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.getUserInfo("synthetic-access-token"))
                .isInstanceOf(InvalidKakaoTokenException.class);
        assertThat(output).doesNotContain("Kakao user info failed");
    }
}
