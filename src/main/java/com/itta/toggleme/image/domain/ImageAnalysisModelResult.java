package com.itta.toggleme.image.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record ImageAnalysisModelResult(List<Candidate> candidates) {

    // 응답 스키마는 후보 배열을 요구하되, 모델이 형식을 어기면 읽을 수 있는 값만 남긴다
    @JsonCreator
    static ImageAnalysisModelResult fromJson(@JsonProperty("candidates") Object candidates) {
        if (!(candidates instanceof List<?> list)) {
            return new ImageAnalysisModelResult(List.of());
        }
        return new ImageAnalysisModelResult(list.stream()
                .map(Candidate::fromJson)
                .filter(Objects::nonNull)
                .toList());
    }

    public record Candidate(String furniture, List<String> tags, List<String> searchQueries) {

        private static Candidate fromJson(Object value) {
            if (!(value instanceof Map<?, ?> fields) || !(fields.get("furniture") instanceof String furniture)) {
                return null;
            }
            return new Candidate(furniture.strip(),
                    ImageAnalysisResult.stringList(fields.get("tags")),
                    ImageAnalysisResult.stringList(fields.get("searchQueries")));
        }
    }

    public record Tags(List<String> tags, List<String> searchQueries) {

        @JsonCreator
        static Tags fromJson(
                @JsonProperty("tags") List<String> tags,
                @JsonProperty("searchQueries") Object searchQueries
        ) {
            return new Tags(tags, ImageAnalysisResult.stringList(searchQueries));
        }
    }
}
