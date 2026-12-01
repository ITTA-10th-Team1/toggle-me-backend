package com.itta.toggleme.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class KakaoClientTest {

    @Test
    void 토큰_확인과_사용자_정보_요청을_각각_집계한다() {
        var registry = new SimpleMeterRegistry();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        var client = new KakaoClient(new KakaoProperties(1L, "rest-key", null), registry, builder);
        server.expect(requestTo("https://kapi.kakao.com/v1/user/access_token_info"))
                .andRespond(withSuccess("{\"id\":10,\"app_id\":1}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://kapi.kakao.com/v2/user/me"))
                .andRespond(withSuccess("{\"id\":10}", MediaType.APPLICATION_JSON));

        client.getUserInfo("token");

        server.verify();
        assertThat(registry.get("external.api.calls").tags("provider", "kakao", "api", "/v1/user/access_token_info")
                .counter().count()).isEqualTo(1);
        assertThat(registry.get("external.api.calls").tags("provider", "kakao", "api", "/v2/user/me")
                .counter().count()).isEqualTo(1);
    }
}
