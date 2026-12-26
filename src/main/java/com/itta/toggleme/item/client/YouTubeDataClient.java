package com.itta.toggleme.item.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@Slf4j
@Component
public class YouTubeDataClient {

    private static final String BASE_URL = "https://www.googleapis.com";
    private static final String VIDEOS_PATH = "/youtube/v3/videos";
    private static final String YT_AGE_RESTRICTED = "ytAgeRestricted";

    private final String apiKey;
    private final RestClient restClient;

    @Autowired
    public YouTubeDataClient(@Value("${youtube.api-key:}") String apiKey, MeterRegistry registry) {
        this(apiKey, registry, RestClient.builder().requestFactory(timeoutRequestFactory()));
    }

    YouTubeDataClient(String apiKey, MeterRegistry registry, RestClient.Builder builder) {
        this.apiKey = apiKey;
        this.restClient = builder.baseUrl(BASE_URL)
                .requestInterceptor((request, body, execution) -> {
                    registry.counter("external.api.calls", "provider", "youtube", "api", "videos.list").increment();
                    // RestClient가 관측하는 URI에서 키가 빠지도록 전송 직전에만 쿼리에 넣는다.
                    URI uri = UriComponentsBuilder.fromUri(request.getURI())
                            .queryParam("key", UriUtils.encode(apiKey, StandardCharsets.UTF_8))
                            .build(true)
                            .toUri();
                    return execution.execute(new HttpRequestWrapper(request) {
                        @Override
                        public URI getURI() {
                            return uri;
                        }
                    }, body);
                })
                .build();
    }

    private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return requestFactory;
    }

    // snippet과 contentDetails를 함께 조회해 메타데이터와 연령 제한 여부를 읽는다.
    public VideoSnippet findSnippet(String videoId) {
        List<Video> videos = findVideos("snippet,contentDetails", videoId);
        if (videos.isEmpty() || videos.getFirst() == null) {
            return null;
        }
        Video video = videos.getFirst();
        boolean ageRestricted = video.isAgeRestricted();
        Snippet snippet = video.snippet();
        if (snippet == null && !ageRestricted) {
            return null;
        }
        return new VideoSnippet(
                snippet == null ? null : snippet.title(),
                snippet == null ? null : snippet.channelTitle(),
                snippet == null ? null : snippet.description(),
                snippet == null ? null : snippet.tags(),
                ageRestricted
        );
    }

    public boolean hasAgeRestrictedVideo(List<String> videoIds) {
        return !videoIds.isEmpty() && findVideos("contentDetails", String.join(",", videoIds)).stream()
                .filter(Objects::nonNull)
                .anyMatch(Video::isAgeRestricted);
    }

    // 키가 없거나 조회에 실패하면 빈 응답으로 처리한다.
    private List<Video> findVideos(String part, String videoIds) {
        if (!StringUtils.hasText(apiKey)) {
            return List.of();
        }
        try {
            VideoListResponse response = restClient.get()
                    .uri(uri -> uri.path(VIDEOS_PATH)
                            .queryParam("part", part)
                            .queryParam("id", "{videoIds}")
                            .build(videoIds))
                    .retrieve()
                    .body(VideoListResponse.class);
            return response == null || response.items() == null ? List.of() : response.items();
        } catch (RuntimeException e) {
            log.warn("YouTube videos.list failed: {}", e.getClass().getSimpleName());
            return List.of();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record VideoListResponse(List<Video> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Video(Snippet snippet, ContentDetails contentDetails) {
        boolean isAgeRestricted() {
            return contentDetails != null
                    && contentDetails.contentRating() != null
                    && YT_AGE_RESTRICTED.equals(contentDetails.contentRating().ytRating());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Snippet(String title, String channelTitle, String description, List<String> tags) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ContentDetails(ContentRating contentRating) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ContentRating(String ytRating) {
    }

    public record VideoSnippet(
            String title,
            String channelTitle,
            String description,
            List<String> tags,
            boolean ageRestricted
    ) {
    }
}
