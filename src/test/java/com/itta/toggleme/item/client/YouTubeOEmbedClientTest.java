package com.itta.toggleme.item.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class YouTubeOEmbedClientTest {

    private static final String VIDEO_URL = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";
    private static final String REQUEST_URL = "https://www.youtube.com/oembed"
            + "?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ&format=json";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final YouTubeOEmbedClient client = new YouTubeOEmbedClient(registry, builder);

    @Test
    void 정규_주소로_조회해_제목만_가져오고_호출을_센다() {
        server.expect(requestTo(REQUEST_URL))
                .andRespond(withSuccess("""
                        {"title":"영상 제목","thumbnail_url":"https://example.org/ignored","html":"ignored"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.findTitle(VIDEO_URL)).isEqualTo("영상 제목");
        assertThat(registry.get("external.api.calls").tags("provider", "youtube", "api", "/oembed").counter().count())
                .isEqualTo(1);
        server.verify();
    }

    @Test
    void oEmbed의_작성자명을_채널명으로_읽는다() {
        server.expect(requestTo(REQUEST_URL))
                .andRespond(withSuccess("""
                        {"title":"영상 제목","author_name":"채널 이름"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.findMetadata(VIDEO_URL))
                .isEqualTo(new YouTubeOEmbedClient.OEmbedResponse("영상 제목", "채널 이름"));
        server.verify();
    }

    @Test
    void 저장_길이를_넘는_제목은_문자_단위로_자른다() {
        String title = "가".repeat(199) + "😀";
        server.expect(requestTo(REQUEST_URL))
                .andRespond(withSuccess("""
                        {"title":"%s"}
                        """.formatted(title + "나"), MediaType.APPLICATION_JSON));

        assertThat(client.findTitle(VIDEO_URL)).isEqualTo(title);
    }

    @Test
    void 서버_오류가_나면_제목을_반환하지_않는다() {
        server.expect(requestTo(REQUEST_URL)).andRespond(withServerError());

        assertThat(client.findTitle(VIDEO_URL)).isNull();
        assertThat(registry.get("external.api.calls").tags("provider", "youtube", "api", "/oembed").counter().count())
                .isEqualTo(1);
        server.verify();
    }

    @Test
    void 시간이_초과되면_제목을_반환하지_않는다() {
        server.expect(requestTo(REQUEST_URL)).andRespond(withException(new SocketTimeoutException()));

        assertThat(client.findTitle(VIDEO_URL)).isNull();
        server.verify();
    }
}
