package com.itta.toggleme.item.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.itta.toggleme.global.validation.DisallowedWordFilter;
import com.itta.toggleme.item.client.YouTubeOEmbedClient.OEmbedResponse;
import com.itta.toggleme.item.dto.ItemLinkPreviewResponse;
import com.itta.toggleme.item.service.ItemLinkPreviewLimiter;
import com.itta.toggleme.item.service.ItemLinkPreviewService;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.SocketTimeoutException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class YouTubeDataClientTest {

    private static final String VIDEO_ID = "dQw4w9WgXcQ";
    private static final String SECOND_VIDEO_ID = "abcdefghijk";
    private static final String TEST_KEY = "synthetic-api-key-marker";
    private static final String CANONICAL_URL = "https://www.youtube.com/watch?v=" + VIDEO_ID;
    private static final String REQUEST_URL = "https://www.googleapis.com/youtube/v3/videos"
            + "?part=snippet,contentDetails&id=" + VIDEO_ID + "&key=" + TEST_KEY;

    private static final String AGE_CHECK_URL = "https://www.googleapis.com/youtube/v3/videos"
            + "?part=contentDetails&id=" + VIDEO_ID + "%2C" + SECOND_VIDEO_ID + "&key=" + TEST_KEY;

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    @Test
    void 영상_메타데이터를_가져오고_지표에는_고정된_태그만_기록한다() {
        server.expect(requestTo(REQUEST_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("key", TEST_KEY))
                .andRespond(withSuccess("""
                        {"items":[{"snippet":{"title":"???","channelTitle":"영상 채널",
                          "description":"#nctwish #리쿠 #kpop","tags":["NCT WISH","리쿠"],"categoryId":"24"}}]}
                        """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.findSnippet(VIDEO_ID)).isEqualTo(new YouTubeDataClient.VideoSnippet(
                "???", "영상 채널", "#nctwish #리쿠 #kpop", List.of("NCT WISH", "리쿠"), false));
        var counter = registry.get("external.api.calls").counter();
        assertThat(counter.getId().getTags()).containsExactlyInAnyOrder(
                Tag.of("provider", "youtube"), Tag.of("api", "videos.list"));
        assertThat(counter.count()).isEqualTo(1.0);
        server.verify();
    }

    @Test
    void ytRating이_ytAgeRestricted이면_연령_제한으로_파싱한다() {
        server.expect(requestTo(REQUEST_URL))
                .andRespond(withSuccess("""
                        {"items":[{"snippet":{"title":"연령 제한 영상","channelTitle":"채널"},
                          "contentDetails":{"contentRating":{"ytRating":"ytAgeRestricted"}}}]}
                        """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        YouTubeDataClient.VideoSnippet snippet = client.findSnippet(VIDEO_ID);
        assertThat(snippet).isEqualTo(new YouTubeDataClient.VideoSnippet(
                "연령 제한 영상", "채널", null, null, true));
        server.verify();
    }

    @Test
    void ytRating이_없으면_일반_영상으로_파싱한다() {
        server.expect(requestTo(REQUEST_URL))
                .andRespond(withSuccess("""
                        {"items":[{"snippet":{"title":"일반 영상","channelTitle":"채널"},
                          "contentDetails":{"contentRating":{"kmrbRating":"kmrbAll"}}}]}
                        """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.findSnippet(VIDEO_ID).ageRestricted()).isFalse();
        server.verify();
    }

    @Test
    void contentRating이_없어도_일반_영상으로_파싱한다() {
        server.expect(requestTo(REQUEST_URL))
                .andRespond(withSuccess("""
                        {"items":[{"snippet":{"title":"일반 영상","channelTitle":"채널"},
                          "contentDetails":{}}]}
                        """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.findSnippet(VIDEO_ID).ageRestricted()).isFalse();
        server.verify();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void 키가_비어_있으면_Data_API를_호출하지_않고_oEmbed를_쓴다(String apiKey) {
        YouTubeDataClient client = new YouTubeDataClient(apiKey, registry, builder);

        assertOEmbedFallback(client);
        assertThat(registry.find("external.api.calls").tag("provider", "youtube").counter()).isNull();
        server.verify();
    }

    @Test
    void 영상이_없으면_oEmbed를_쓴다() {
        server.expect(requestTo(REQUEST_URL)).andRespond(withSuccess("""
                {"items":[]}
                """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertOEmbedFallback(client);
        server.verify();
    }

    @Test
    void API가_오류를_반환하면_oEmbed를_쓴다(CapturedOutput output) {
        server.expect(requestTo(REQUEST_URL)).andRespond(withServerError().body(TEST_KEY));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertOEmbedFallback(client);
        assertThat(output).contains("YouTube videos.list failed").doesNotContain(TEST_KEY);
        server.verify();
    }

    @Test
    void 타임아웃_예외에_포함된_URL과_키를_기록하지_않는다(CapturedOutput output) {
        server.expect(requestTo(REQUEST_URL)).andRespond(withException(new SocketTimeoutException(REQUEST_URL)));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.findSnippet(VIDEO_ID)).isNull();
        assertThat(output).contains("YouTube videos.list failed: ResourceAccessException").doesNotContain(TEST_KEY);
        server.verify();
    }

    @Test
    void 영상_여러_개의_연령_제한을_한_번의_요청으로_확인한다() {
        server.expect(requestTo(AGE_CHECK_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"items":[{"id":"dQw4w9WgXcQ","contentDetails":{}},
                                  {"id":"abcdefghijk","contentDetails":{"contentRating":{}}}]}
                        """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID))).isFalse();
        server.verify();
    }

    @Test
    void 여러_영상_중_하나라도_연령_제한이면_감지한다() {
        server.expect(requestTo(AGE_CHECK_URL)).andRespond(withSuccess("""
                {"items":[{"id":"dQw4w9WgXcQ","contentDetails":{}},
                          {"id":"abcdefghijk","contentDetails":{"contentRating":{"ytRating":"ytAgeRestricted"}}}]}
                """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID))).isTrue();
        server.verify();
    }

    @Test
    void 응답에_누락된_영상은_허용한다() {
        server.expect(requestTo(AGE_CHECK_URL)).andRespond(withSuccess("""
                {"items":[{"id":"dQw4w9WgXcQ","contentDetails":{}}]}
                """, MediaType.APPLICATION_JSON));
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID))).isFalse();
        server.verify();
    }

    @Test
    void 연령_제한_조회가_실패하면_허용한다() {
        server.expect(requestTo(AGE_CHECK_URL)).andRespond(withServerError());
        YouTubeDataClient client = new YouTubeDataClient(TEST_KEY, registry, builder);

        assertThat(client.hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID))).isFalse();
        server.verify();
    }

    @Test
    void 연령_제한_조회_키가_없으면_요청_없이_허용한다() {
        YouTubeDataClient client = new YouTubeDataClient("", registry, builder);

        assertThat(client.hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID))).isFalse();
        server.verify();
    }

    private void assertOEmbedFallback(YouTubeDataClient client) {
        YouTubeOEmbedClient oEmbed = mock(YouTubeOEmbedClient.class);
        given(oEmbed.findMetadata(CANONICAL_URL)).willReturn(new OEmbedResponse("대체 제목", "대체 채널"));
        ChatModel model = mock(ChatModel.class);
        given(model.getOptions()).willReturn(ChatOptions.builder().build());
        given(model.call(any(Prompt.class))).willReturn(new ChatResponse(List.of()));
        ItemLinkPreviewService service = new ItemLinkPreviewService(client, oEmbed, new ItemLinkPreviewLimiter(),
                new DisallowedWordFilter(), ChatClient.builder(model), registry);

        ItemLinkPreviewResponse result = service.preview(1L, CANONICAL_URL);
        assertThat(result.title()).isEqualTo("대체 제목");
        assertThat(result.channel()).isEqualTo("대체 채널");
    }
}
