package com.itta.toggleme.image.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Objects;

// image_analysis.result(JSON)에 저장하고 API로도 그대로 내보낸다.
// searchQueries는 거울에서만 채워지는 쇼핑몰 검색어다(링크는 프론트가 만든다).
public record ImageAnalysisResult(
        List<String> tags,
        List<String> searchQueries,
        List<FurnitureCandidate> candidates
) {

    private static final int MAX_TAGS = 3;
    private static final int MAX_TAG_LENGTH = 20;
    private static final int MAX_SEARCH_QUERIES = 3;
    private static final int MAX_SEARCH_QUERY_LENGTH = 20;

    public ImageAnalysisResult {
        tags = normalizeTags(tags);
        searchQueries = normalizeSearchQueries(searchQueries);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }

    public ImageAnalysisResult(List<String> tags, List<String> searchQueries) {
        this(tags, searchQueries, List.of());
    }

    // 검색어 형식이 틀리면 빈 목록으로 두고 태그는 살린다. 예전 결과의 후보 목록도 비워 둔다
    @JsonCreator
    static ImageAnalysisResult fromJson(
            @JsonProperty("tags") List<String> tags,
            @JsonProperty("searchQueries") Object searchQueries,
            @JsonProperty("candidates") List<FurnitureCandidate> candidates
    ) {
        return new ImageAnalysisResult(tags, stringList(searchQueries), candidates);
    }

    static List<String> stringList(Object value) {
        return value instanceof List<?> list
                ? list.stream().filter(String.class::isInstance).map(String.class::cast).toList()
                : List.of();
    }

    // 모델 출력이 프롬프트 제한을 넘길 때가 있어 화면 규칙(최대 3개)에 맞춰 정리한다
    private static List<String> normalizeTags(List<String> tags) {
        return tags == null ? List.of() : tags.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(tag -> !tag.isEmpty() && !tag.equals("#"))
                .map(tag -> tag.startsWith("#") ? tag : "#" + tag)
                .filter(tag -> tag.length() <= MAX_TAG_LENGTH)
                .distinct()
                .limit(MAX_TAGS)
                .toList();
    }

    // 형식을 어긴 검색어는 고치지 않고 버린다. 전부 버려지면 빈 목록이다
    private static List<String> normalizeSearchQueries(List<String> searchQueries) {
        return searchQueries == null ? List.of() : searchQueries.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(query -> !query.isEmpty() && query.length() <= MAX_SEARCH_QUERY_LENGTH)
                .distinct()
                .limit(MAX_SEARCH_QUERIES)
                .toList();
    }

    public record FurnitureCandidate(
            Long furnitureTypeId,
            String furnitureCode,
            List<String> tags,
            List<String> searchQueries
    ) {

        public FurnitureCandidate {
            tags = normalizeTags(tags);
            searchQueries = normalizeSearchQueries(searchQueries);
        }
    }
}
