package com.itta.toggleme.auth.service;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanupScheduler {

    private final RefreshTokenCleanupService cleanupService;

    /** 매일 새벽 4시 30분(한국 시간). 실패해도 다음날 다시 돈다. */
    @Scheduled(cron = "${auth.refresh-token-cleanup.cron:0 30 4 * * *}", zone = "Asia/Seoul")
    public void cleanUp() {
        try {
            int deleted = cleanupService.deleteExpired(Instant.now());
            log.info("만료된 refresh token 정리 deleted={}", deleted);
        } catch (RuntimeException e) {
            log.warn("만료된 refresh token 정리 실패 cause={}", e.getClass().getSimpleName());
        }
    }
}
