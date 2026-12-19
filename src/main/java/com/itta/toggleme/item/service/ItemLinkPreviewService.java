package com.itta.toggleme.item.service;

import com.itta.toggleme.global.validation.DisallowedWordFilter;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.item.client.YouTubeDataClient;
import com.itta.toggleme.item.client.YouTubeDataClient.VideoSnippet;
import com.itta.toggleme.item.client.YouTubeOEmbedClient;
import com.itta.toggleme.item.client.YouTubeOEmbedClient.OEmbedResponse;
import com.itta.toggleme.item.domain.YouTubeLink;
import com.itta.toggleme.item.dto.ItemLinkPreviewResponse;
import com.itta.toggleme.item.exception.ItemLinkAgeRestrictedException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class ItemLinkPreviewService {

    private static final int MAX_DESCRIPTION_LENGTH = 1000;
    private static final int MAX_UPLOADER_TAGS = 10;
    private static final String TAG_INSTRUCTIONS = """
            TV에 기록하는 유튜브 영상이다. 주제, 장르, 분위기, 채널명을 태그로 만든다.
            설명의 해시태그와 업로더 태그를 우선 참고한다.
            설명 속 링크, 광고·후원·협찬 문구, 타임스탬프, SNS 계정 안내는 무시한다.
            제목이 의미 없으면(예: ???) 설명과 태그로 판단한다. 근거가 없는 내용은 추측하지 않는다.
            태그는 최대 3개, 각 태그는 #으로 시작하고 15자 이내로 쓴다.
            """;

    private final YouTubeDataClient youTubeDataClient;
    private final YouTubeOEmbedClient youTubeOEmbedClient;
    private final ItemLinkPreviewLimiter limiter;
    private final DisallowedWordFilter disallowedWordFilter;
    private final ChatClient chatClient;
    private final Counter geminiCalls;

    public ItemLinkPreviewService(
            YouTubeDataClient youTubeDataClient,
            YouTubeOEmbedClient youTubeOEmbedClient,
            ItemLinkPreviewLimiter limiter,
            DisallowedWordFilter disallowedWordFilter,
            ChatClient.Builder chatClientBuilder,
            MeterRegistry registry
    ) {
        this.youTubeDataClient = youTubeDataClient;
        this.youTubeOEmbedClient = youTubeOEmbedClient;
        this.limiter = limiter;
        this.disallowedWordFilter = disallowedWordFilter;
        this.chatClient = chatClientBuilder.build();
        this.geminiCalls = registry.counter("external.api.calls", "provider", "gemini", "api", "generateContent");
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ItemLinkPreviewResponse preview(Long memberId, String url) {
        YouTubeLink link = YouTubeLink.parse(url);
        limiter.acquire(memberId);
        VideoSnippet metadata = findMetadata(link);
        if (metadata == null) {
            return new ItemLinkPreviewResponse(link.url(), null, null, link.thumbnailUrl(), List.of());
        }
        // Data API가 연령 제한으로 판단한 영상은 Gemini 태그 추천 전에 차단한다.
        if (metadata.ageRestricted()) {
            throw new ItemLinkAgeRestrictedException();
        }
        return new ItemLinkPreviewResponse(link.url(), metadata.title(), metadata.channelTitle(), link.thumbnailUrl(),
                recommendTags(metadata));
    }

    private VideoSnippet findMetadata(YouTubeLink link) {
        VideoSnippet snippet = youTubeDataClient.findSnippet(link.videoId());
        if (snippet != null) {
            return snippet;
        }
        OEmbedResponse metadata = youTubeOEmbedClient.findMetadata(link.url());
        return metadata == null
                ? null
                : new VideoSnippet(metadata.title(), metadata.channel(), null, List.of(), false);
    }

    private List<String> recommendTags(VideoSnippet metadata) {
        try {
            geminiCalls.increment();
            Tags result = chatClient.prompt()
                    .system(TAG_INSTRUCTIONS)
                    .user(tagInput(metadata))
                    .call()
                    .entity(Tags.class);
            if (result == null || result.tags() == null) {
                return List.of();
            }
            return ImageAnalysisResult.normalizeTags(result.tags().stream()
                    .filter(tag -> !disallowedWordFilter.containsDisallowedWord(tag))
                    .toList());
        } catch (RuntimeException e) {
            log.warn("YouTube tag recommendation failed: {}", e.getClass().getSimpleName());
            return List.of();
        }
    }

    private static String tagInput(VideoSnippet metadata) {
        String channel = metadata.channelTitle() == null ? "" : metadata.channelTitle();
        StringBuilder input = new StringBuilder("제목: %s%n채널명: %s".formatted(metadata.title(), channel));
        String description = metadata.description();
        if (description != null && !description.isBlank()) {
            int length = Math.min(description.codePointCount(0, description.length()), MAX_DESCRIPTION_LENGTH);
            input.append("\n설명: ").append(description, 0, description.offsetByCodePoints(0, length));
        }
        if (metadata.tags() != null && !metadata.tags().isEmpty()) {
            input.append("\n업로더 태그: ").append(String.join(", ",
                    metadata.tags().subList(0, Math.min(metadata.tags().size(), MAX_UPLOADER_TAGS))));
        }
        return input.toString();
    }

    private record Tags(List<String> tags) {
    }
}
