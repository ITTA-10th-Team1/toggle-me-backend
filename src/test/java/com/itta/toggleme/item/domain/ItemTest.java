package com.itta.toggleme.item.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ItemTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 21);
    private static final YouTubeLink FIRST_LINK = YouTubeLink.parse("https://youtu.be/abcdefghijk");
    private static final YouTubeLink SECOND_LINK = YouTubeLink.parse("https://youtu.be/lmnopqrstuv");

    private static Item record(String memo) {
        return Item.record(null, null, TODAY, "images/test.jpg", memo, ItemVisibility.PRIVATE);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "   ", "\n\t"})
    void 메모가_없거나_공백뿐이면_null로_저장한다(String memo) {
        assertThat(record(memo).getMemo()).isNull();
    }

    @Test
    void 내용이_있는_메모는_공백을_포함해_그대로_저장한다() {
        assertThat(record("  흥미진진한 전개  ").getMemo()).isEqualTo("  흥미진진한 전개  ");
    }

    @Test
    void 옛_단일_주소를_목록으로_돌려주고_링크가_없으면_빈_목록을_돌려준다() {
        Item legacy = Item.recordLink(null, null, TODAY, FIRST_LINK, "기존 제목", null, ItemVisibility.PUBLIC);

        assertThat(legacy.getLinkUrls()).containsExactly(FIRST_LINK.url());
        assertThat(record(null).getLinkUrls()).isEmpty();
    }

    @Test
    void 첫_링크의_주소와_썸네일을_저장하고_같은_첫_링크의_제목은_유지한다() {
        Item item = Item.recordLink(null, null, TODAY, FIRST_LINK, "기존 제목", null, ItemVisibility.PUBLIC);

        item.replaceLinks(List.of(FIRST_LINK, SECOND_LINK));
        assertThat(item.getLinkTitle()).isEqualTo("기존 제목");

        item.replaceLinks(List.of(SECOND_LINK, FIRST_LINK));
        assertThat(item.getLinkUrls()).containsExactly(SECOND_LINK.url(), FIRST_LINK.url());
        assertThat(item.getLinkUrl()).isEqualTo(SECOND_LINK.url());
        assertThat(item.getLinkThumbnailUrl()).isEqualTo(SECOND_LINK.thumbnailUrl());
        assertThat(item.getLinkTitle()).isNull();
    }

    @Test
    void 목록을_비우면_링크_컬럼의_값을_모두_지운다() {
        Item item = Item.recordLink(null, null, TODAY, FIRST_LINK, "기존 제목", null, ItemVisibility.PUBLIC);
        item.replaceLinks(List.of(FIRST_LINK, SECOND_LINK));

        item.replaceLinks(List.of());

        assertThat(item.getLinkUrls()).isEmpty();
        assertThat(item.getLinkUrl()).isNull();
        assertThat(item.getLinkThumbnailUrl()).isNull();
        assertThat(item.getLinkTitle()).isNull();
    }

    @Test
    void 수정할_때_빈_메모를_보내면_지우고_보내지_않으면_유지한다() {
        Item item = record("원래 메모");

        item.update(null, null);
        assertThat(item.getMemo()).isEqualTo("원래 메모");

        item.update("새 메모", null);
        assertThat(item.getMemo()).isEqualTo("새 메모");

        item.update("  ", null);
        assertThat(item.getMemo()).isNull();
    }
}
