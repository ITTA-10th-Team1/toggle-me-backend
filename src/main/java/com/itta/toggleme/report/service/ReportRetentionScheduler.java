package com.itta.toggleme.report.service;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReportRetentionScheduler {

    private final ReportRetentionService retentionService;

    /** 매일 새벽 4시 40분(한국 시간). 실패해도 다음날 다시 돈다. */
    @Scheduled(cron = "${report.retention-cleanup.cron:0 40 4 * * *}", zone = "Asia/Seoul")
    public void cleanUp() {
        try {
            int deleted = retentionService.deleteExpired(Instant.now());
            log.info("보관 기간이 지난 신고 정리 deleted={}", deleted);
        } catch (RuntimeException e) {
            log.warn("보관 기간이 지난 신고 정리 실패 cause={}", e.getClass().getSimpleName());
        }
    }
}
