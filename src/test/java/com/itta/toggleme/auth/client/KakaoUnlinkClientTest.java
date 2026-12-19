package com.itta.toggleme.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class KakaoUnlinkClientTest {

    private static final String UNLINK_URL = "https://kapi.kakao.com/v1/user/unlink";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    @Test
    void Admin_키와_카카오_회원번호로_연결을_끊는다() {
        KakaoUnlinkClient client = new KakaoUnlinkClient("admin-key", builder);
        server.expect(requestTo(UNLINK_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "KakaoAK admin-key"))
                .andExpect(content().formDataContains(Map.of("target_id_type", "user_id",
                        "target_id", "12345")))
                .andRespond(withSuccess("{\"id\":12345}", MediaType.APPLICATION_JSON));

        client.unlink("12345");

        server.verify();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"code":-2,"msg":"synthetic-admin-key synthetic-auth-code 12345"} | status=400 code=-2
            {"code":-2,"msg":"synthetic-admin-key synthetic-auth-code 12345"  | status=400
            """)
    void 연결_해제_오류는_상태와_오류_코드만_기록한다(
            String body, String expectedLog, CapturedOutput output) {
        KakaoUnlinkClient client = new KakaoUnlinkClient("synthetic-admin-key", builder);
        server.expect(requestTo(UNLINK_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body(body));

        client.unlink("12345");
        server.verify();
        assertThat(output).contains("Kakao unlink failed " + expectedLog + System.lineSeparator())
                .doesNotContain("synthetic-admin-key", "synthetic-auth-code", "12345");
    }

    @Test
    void 카카오_401은_예외를_던지지_않는다(CapturedOutput output) {
        KakaoUnlinkClient client = new KakaoUnlinkClient("admin-key", builder);
        server.expect(requestTo(UNLINK_URL))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":-401}"));

        client.unlink("12345");
        server.verify();
        assertThat(output).contains("Kakao unlink failed status=401 code=-401");
    }

    @Test
    void 시간_초과는_예외_클래스명만_기록한다(CapturedOutput output) {
        KakaoUnlinkClient client = new KakaoUnlinkClient("admin-key", builder);
        server.expect(requestTo(UNLINK_URL)).andRespond(request -> {
            throw new SocketTimeoutException("synthetic-exception-detail");
        });

        client.unlink("12345");
        server.verify();
        assertThat(output).contains("Kakao unlink failed exception=ResourceAccessException")
                .doesNotContain("synthetic-exception-detail");
    }

    @Test
    void Admin_키가_없으면_호출하지_않는다() {
        new KakaoUnlinkClient("", builder).unlink("12345");

        server.verify();
    }
}
