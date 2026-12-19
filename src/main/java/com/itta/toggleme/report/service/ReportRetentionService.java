package com.itta.toggleme.report.service;

import com.itta.toggleme.report.repository.ReportRepository;
import java.time.Instant;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 탈퇴한 회원을 대상으로 한 신고를 탈퇴 후 1년이 지나면 지운다(개인정보 처리방침의 보관 기간).
 * 대상 회원이 남아 있는 신고는 기록만 지워졌더라도 건드리지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ReportRetentionService {

    static final int RETENTION_YEARS = 1;
    static final int BATCH_SIZE = 1000;
    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    private final ReportRepository reportRepository;

    public int deleteExpired(Instant now) {
        return deleteExpired(now, BATCH_SIZE);
    }

    /** 한 번에 지우는 개수를 제한해 DB를 오래 붙잡지 않는다. 배치마다 따로 커밋한다. */
    int deleteExpired(Instant now, int batchSize) {
        Instant cutoff = now.atZone(SERVICE_ZONE).minusYears(RETENTION_YEARS).toInstant();
        int total = 0;
        int deleted;
        do {
            deleted = reportRepository.deleteTargetWithdrawnBefore(cutoff, batchSize);
            total += deleted;
        } while (deleted == batchSize);
        return total;
    }
}
