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
    void 추가_링크를_저장한_적이_없으면_빈_목록을_돌려준다() {
        Item legacy = Item.recordLink(null, null, TODAY, FIRST_LINK, "기존 제목", null, ItemVisibility.PUBLIC);

        assertThat(legacy.getExtraLinks()).isEmpty();
        assertThat(record(null).getExtraLinks()).isEmpty();
    }

    @Test
    void 추가_링크를_교체하고_비워도_대표_링크를_유지한다() {
        Item item = Item.recordLink(null, null, TODAY, FIRST_LINK, "기존 제목", null, ItemVisibility.PUBLIC);
        ExtraLink first = new ExtraLink("https://www.youtube.com/watch?v=lmnopqrstuv", "메모");
        ExtraLink second = new ExtraLink("https://www.youtube.com/shorts/ZYXWVUTSRQP", null);

        item.replaceExtraLinks(List.of(first));
        item.replaceExtraLinks(List.of(second, first));
        assertThat(item.getExtraLinks()).containsExactly(second, first);

        item.replaceExtraLinks(List.of());
        assertThat(item.getExtraLinks()).isEmpty();
        assertThat(item.getLinkUrl()).isEqualTo(FIRST_LINK.url());
        assertThat(item.getLinkThumbnailUrl()).isEqualTo(FIRST_LINK.thumbnailUrl());
        assertThat(item.getLinkTitle()).isEqualTo("기존 제목");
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
