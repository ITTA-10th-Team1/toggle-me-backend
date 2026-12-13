package com.itta.toggleme.image.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;
import tools.jackson.databind.json.JsonMapper;

class ImageAnalysisResultTest {

    @Test
    void 태그는_샵을_붙이고_빈값_중복_긴_태그를_빼서_최대_3개만_남긴다() {
        ImageAnalysisResult result = new ImageAnalysisResult(Arrays.asList(
                " 추리 ", "#추리", null, "", "#", "#스무자를훌쩍넘는아주아주아주아주긴태그입니다", "#외국소설", "#히가시노게이고", "#넷째"), null);

        assertThat(result.tags()).containsExactly("#추리", "#외국소설", "#히가시노게이고");
    }

    @Test
    void 태그가_없으면_빈_목록이다() {
        assertThat(new ImageAnalysisResult(null, null).tags()).isEqualTo(List.of());
    }

    @Test
    void 검색어는_빈값_중복_긴_검색어를_빼서_최대_3개만_남긴다() {
        ImageAnalysisResult result = new ImageAnalysisResult(List.of(), Arrays.asList(
                " 가을 베이지 오버핏 트렌치코트 ", "가을 베이지 오버핏 트렌치코트", null, " ",
                "가을 아주아주아주아주아주 긴 검색어 스물한 글자", "검정 와이드 슬랙스", "여름 흰색 린넨 셔츠", "넷째 검색어"));

        assertThat(result.searchQueries()).containsExactly("가을 베이지 오버핏 트렌치코트", "검정 와이드 슬랙스", "여름 흰색 린넨 셔츠");
    }

    @Test
    void 검색어가_없으면_빈_목록이다() {
        assertThat(new ImageAnalysisResult(List.of("#추리"), null).searchQueries()).isEmpty();
    }

    @Test
    void 검색어_형식이_틀려도_예외_없이_태그는_유지하고_검색어만_비운다() {
        JsonMapper mapper = JsonMapper.builder().build();

        for (String wrong : List.of("\"가을 코트\"", "{\"a\":\"가을 코트\"}", "123", "null")) {
            ImageAnalysisResult result = mapper.readValue(
                    "{\"tags\":[\"#데일리\"],\"searchQueries\":" + wrong + "}", ImageAnalysisResult.class);

            assertThat(result.tags()).containsExactly("#데일리");
            assertThat(result.searchQueries()).isEmpty();
        }
    }

    @Test
    void 검색어_목록에_문자열이_아닌_값이_섞이면_문자열만_남긴다() {
        ImageAnalysisResult result = JsonMapper.builder().build().readValue(
                "{\"tags\":[],\"searchQueries\":[\"가을 코트\", 1, {\"a\":1}, \"검정 슬랙스\"]}", ImageAnalysisResult.class);

        assertThat(result.searchQueries()).containsExactly("가을 코트", "검정 슬랙스");
    }

    @Test
    void 정상_형식과_예전_결과_검색어_없음은_그대로_읽는다() {
        JsonMapper mapper = JsonMapper.builder().build();

        assertThat(mapper.readValue("{\"tags\":[\"#a\"],\"searchQueries\":[\"가을 코트\"]}", ImageAnalysisResult.class)
                .searchQueries()).containsExactly("가을 코트");
        assertThat(mapper.readValue("{\"tags\":[\"#a\"]}", ImageAnalysisResult.class).searchQueries()).isEmpty();
    }

    @Test
    void 후보가_없는_예전_JSON은_빈_후보_목록으로_읽는다() {
        ImageAnalysisResult result = JsonMapper.builder().build()
                .readValue("{\"tags\":[\"#데일리\"],\"searchQueries\":[\"가을 코트\"]}", ImageAnalysisResult.class);

        assertThat(result.candidates()).isEmpty();
        assertThat(result.tags()).containsExactly("#데일리");
        assertThat(result.searchQueries()).containsExactly("가을 코트");
    }

    @Test
    void 가구_지정_모델에_보내는_스키마는_검색어_배열을_유지한다() {
        String schema = new BeanOutputConverter<>(ImageAnalysisModelResult.Tags.class).getJsonSchema();

        assertThat(schema).containsPattern("\"searchQueries\"\\s*:\\s*\\{\\s*\"type\"\\s*:\\s*\"array\"");
        assertThat(schema).doesNotContain("candidates");
    }

    @Test
    void 자동_모드_모델_스키마는_배열을_요구하되_형식이_틀린_값은_빼고_읽는다() {
        var converter = new BeanOutputConverter<>(ImageAnalysisModelResult.class);

        ImageAnalysisModelResult result = converter.convert("""
                {"candidates":[null, false, {"furniture":42}, {"furniture":"fridge","tags":"음식","searchQueries":{}},
                  {"furniture":"mirror","tags":["코트",2,null],"searchQueries":[false,"가을 코트"]}]}
                """);

        assertThat(converter.getJsonSchema())
                .containsPattern("\"candidates\"\\s*:\\s*\\{\\s*\"type\"\\s*:\\s*\"array\"")
                .containsPattern("\"tags\"\\s*:\\s*\\{\\s*\"type\"\\s*:\\s*\"array\"")
                .containsPattern("\"searchQueries\"\\s*:\\s*\\{\\s*\"type\"\\s*:\\s*\"array\"");
        assertThat(result.candidates()).containsExactly(
                new ImageAnalysisModelResult.Candidate("fridge", List.of(), List.of()),
                new ImageAnalysisModelResult.Candidate("mirror", List.of("코트"), List.of("가을 코트"))
        );
        assertThat(converter.convert("{\"candidates\":\"fridge\"}").candidates()).isEmpty();
    }
}
