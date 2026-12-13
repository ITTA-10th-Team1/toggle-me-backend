package com.itta.toggleme.item.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.itta.toggleme.item.exception.ItemLinkPreviewLimitExceededException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ItemLinkPreviewLimiterTest {

    @Test
    void 서울_자정이_지나면_미리보기_한도가_초기화된다() {
        Clock clock = mock(Clock.class);
        given(clock.getZone()).willReturn(ZoneId.of("Asia/Seoul"));
        given(clock.instant()).willReturn(Instant.parse("2026-12-14T14:59:59Z"));
        ItemLinkPreviewLimiter limiter = new ItemLinkPreviewLimiter(clock);

        for (int i = 0; i < ItemLinkPreviewLimiter.DAILY_LIMIT; i++) {
            limiter.acquire(7L);
        }
        assertThatThrownBy(() -> limiter.acquire(7L)).isInstanceOf(ItemLinkPreviewLimitExceededException.class);

        given(clock.instant()).willReturn(Instant.parse("2026-12-14T15:00:00Z"));
        assertThatCode(() -> limiter.acquire(7L)).doesNotThrowAnyException();
    }
}
