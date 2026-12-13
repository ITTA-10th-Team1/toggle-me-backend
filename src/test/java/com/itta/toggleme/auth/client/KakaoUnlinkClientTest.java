package com.itta.toggleme.auth.client;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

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

    @Test
    void 카카오가_실패해도_예외를_던지지_않는다() {
        KakaoUnlinkClient client = new KakaoUnlinkClient("admin-key", builder);
        server.expect(requestTo(UNLINK_URL)).andRespond(withBadRequest());

        assertThatCode(() -> client.unlink("12345")).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void Admin_키가_없으면_호출하지_않는다() {
        new KakaoUnlinkClient("", builder).unlink("12345");

        server.verify();
    }
}
