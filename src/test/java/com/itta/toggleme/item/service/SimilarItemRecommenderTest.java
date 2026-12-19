package com.itta.toggleme.item.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SimilarItemRecommenderTest {

    @Test
    void 모델_출력을_정리한다_공백_해시_중복_빈_값_길이_개수() {
        List<String> names = Arrays.asList(" #기생충 ", "기생충", null, "", "가".repeat(41), "a", "b", "c", "d", "e", "f");

        assertThat(SimilarItemRecommender.clean(SimilarItemRecommender.Kind.TV_CONTENT, names))
                .containsExactly("기생충", "a", "b", "c", "d");
    }

    @Test
    void 쇼핑_검색어는_20자_이내_3개까지다() {
        List<String> names = List.of("가".repeat(21), "하나", "둘", "셋", "넷");

        assertThat(SimilarItemRecommender.clean(SimilarItemRecommender.Kind.MIRROR_SHOPPING, names))
                .containsExactly("하나", "둘", "셋");
    }
}
