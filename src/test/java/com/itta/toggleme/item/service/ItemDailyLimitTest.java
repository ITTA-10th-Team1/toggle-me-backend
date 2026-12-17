package com.itta.toggleme.item.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ItemDailyLimitTest {

    @Test
    void 냉장고와_거울과_책장과_화장대는_하루_10장이다() {
        assertThat(ItemDailyLimit.of("fridge")).hasValue(10);
        assertThat(ItemDailyLimit.of("mirror")).hasValue(10);
        assertThat(ItemDailyLimit.of("bookshelf")).hasValue(10);
        assertThat(ItemDailyLimit.of("vanity")).hasValue(10);
    }

    @Test
    void 표에_없는_가구는_제한이_없다() {
        assertThat(ItemDailyLimit.of("desk")).isEmpty();
        assertThat(ItemDailyLimit.of(null)).isEmpty();
    }
}
