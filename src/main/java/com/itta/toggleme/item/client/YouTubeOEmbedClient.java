package com.itta.toggleme.item.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Slf4j
@Component
public class YouTubeOEmbedClient {

    private static final String BASE_URL = "https://www.youtube.com";
    private static final String OEMBED_PATH = "/oembed";
    private static final int MAX_TITLE_LENGTH = 200;

    private final RestClient restClient;

    @Autowired
    public YouTubeOEmbedClient(MeterRegistry registry) {
        this(registry, RestClient.builder().requestFactory(timeoutRequestFactory()));
    }

    // 테스트에서는 요청 팩토리를 가짜 서버로 바꾼 builder를 받는다
    YouTubeOEmbedClient(MeterRegistry registry, RestClient.Builder builder) {
        this.restClient = builder.baseUrl(BASE_URL)
                .requestInterceptor((request, body, execution) -> {
                    registry.counter("external.api.calls", "provider", "youtube", "api", request.getURI().getPath())
                            .increment();
                    return execution.execute(request, body);
                })
                .build();
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return requestFactory;
    }

    public String findTitle(String url) {
        OEmbedResponse response = findMetadata(url);
        if (response == null) {
            return null;
        }
        String title = response.title();
        int length = title.codePointCount(0, title.length());
        return length <= MAX_TITLE_LENGTH
                ? title
                : title.substring(0, title.offsetByCodePoints(0, MAX_TITLE_LENGTH));
    }

    public OEmbedResponse findMetadata(String url) {
        try {
            OEmbedResponse response = restClient.get()
                    .uri(uri -> uri.path(OEMBED_PATH)
                            .queryParam("url", "{url}")
                            .queryParam("format", "json")
                            .build(url))
                    .retrieve()
                    .body(OEmbedResponse.class);
            return response == null || response.title() == null || response.title().isBlank() ? null : response;
        } catch (RuntimeException e) {
            log.warn("YouTube oEmbed failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OEmbedResponse(String title, @JsonProperty("author_name") String channel) {
    }
}
