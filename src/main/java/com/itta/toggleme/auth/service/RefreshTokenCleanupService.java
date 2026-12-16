package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.repository.RefreshTokenRepository;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 만료된 refresh token을 지운다. 쌓이면 조회와 인덱스가 느려진다.
 * 폐기됐더라도 아직 만료 전인 토큰은 남긴다. 이미 쓴 토큰이 다시 들어오면 그 세션 전체를 끊는 판단에 쓰기 때문이다.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenCleanupService {

    static final Duration EXPIRED_GRACE = Duration.ofDays(7);
    static final int BATCH_SIZE = 1000;

    private final RefreshTokenRepository refreshTokenRepository;

    public int deleteExpired(Instant now) {
        return deleteExpired(now, BATCH_SIZE);
    }

    /** 한 번에 지우는 개수를 제한해 DB를 오래 붙잡지 않는다. 배치마다 따로 커밋한다. */
    int deleteExpired(Instant now, int batchSize) {
        Instant cutoff = now.minus(EXPIRED_GRACE);
        int total = 0;
        int deleted;
        do {
            deleted = refreshTokenRepository.deleteExpiredBefore(cutoff, batchSize);
            total += deleted;
        } while (deleted == batchSize);
        return total;
    }
}
