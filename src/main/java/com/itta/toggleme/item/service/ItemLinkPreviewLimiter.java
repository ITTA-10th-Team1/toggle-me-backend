package com.itta.toggleme.item.service;

import com.itta.toggleme.item.exception.ItemLinkPreviewLimitExceededException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

// 회원별 미리보기 횟수는 서버 메모리에서 서비스 기준 날짜로 센다.
@Component
public class ItemLinkPreviewLimiter {

    static final int DAILY_LIMIT = 30;
    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    private final ConcurrentHashMap<Long, Usage> usages = new ConcurrentHashMap<>();
    private final Clock clock;

    public ItemLinkPreviewLimiter() {
        this(Clock.system(SERVICE_ZONE));
    }

    ItemLinkPreviewLimiter(Clock clock) {
        this.clock = clock;
    }

    public void acquire(Long memberId) {
        usages.compute(memberId, (id, usage) -> {
            LocalDate today = LocalDate.now(clock);
            int used = usage == null || !usage.date().equals(today) ? 0 : usage.count();
            if (used >= DAILY_LIMIT) {
                throw new ItemLinkPreviewLimitExceededException();
            }
            return new Usage(today, used + 1);
        });
    }

    private record Usage(LocalDate date, int count) {
    }
}
