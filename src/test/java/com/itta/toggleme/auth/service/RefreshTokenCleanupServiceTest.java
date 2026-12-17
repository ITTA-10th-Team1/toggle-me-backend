package com.itta.toggleme.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.itta.toggleme.auth.domain.RefreshToken;
import com.itta.toggleme.auth.repository.RefreshTokenRepository;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.service.MemberService;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class RefreshTokenCleanupServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T00:00:00Z");

    @Autowired
    private RefreshTokenCleanupService cleanupService;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private MemberService memberService;

    @Test
    void 만료된_지_7일이_지난_토큰만_지운다() {
        Member member = memberService.register("정리테스트");
        String old = save(member, NOW.minus(Duration.ofDays(8)), null);
        String recentlyExpired = save(member, NOW.minus(Duration.ofDays(1)), null);
        String active = save(member, NOW.plus(Duration.ofDays(10)), null);

        int deleted = cleanupService.deleteExpired(NOW);

        assertThat(deleted).isEqualTo(1);
        assertThat(exists(old)).isFalse();
        assertThat(exists(recentlyExpired)).isTrue();
        assertThat(exists(active)).isTrue();
    }

    @Test
    void 폐기됐어도_아직_만료되지_않은_토큰은_지우지_않는다() {
        Member member = memberService.register("정리테스트");
        String revokedButValid = save(member, NOW.plus(Duration.ofDays(3)), NOW.minus(Duration.ofDays(30)));
        String revokedAndOld = save(member, NOW.minus(Duration.ofDays(9)), NOW.minus(Duration.ofDays(30)));

        cleanupService.deleteExpired(NOW);

        // 이미 쓴 토큰이 다시 들어오면 세션 전체를 끊는 판단에 쓰므로 만료 전까지 남긴다
        assertThat(exists(revokedButValid)).isTrue();
        assertThat(exists(revokedAndOld)).isFalse();
    }

    @Test
    void 한_번에_지우는_개수를_넘어도_전부_나눠서_지운다() {
        Member member = memberService.register("정리테스트");
        for (int i = 0; i < 5; i++) {
            save(member, NOW.minus(Duration.ofDays(10 + i)), null);
        }
        String active = save(member, NOW.plus(Duration.ofDays(1)), null);

        int deleted = cleanupService.deleteExpired(NOW, 2);

        assertThat(deleted).isEqualTo(5);
        assertThat(exists(active)).isTrue();
    }

    @Test
    void 지울_토큰이_없으면_0이다() {
        assertThat(cleanupService.deleteExpired(NOW.minus(Duration.ofDays(3650)))).isZero();
    }

    private String save(Member member, Instant expiresAt, Instant revokedAt) {
        String hash = UUID.randomUUID().toString().replace("-", "");
        RefreshToken token = RefreshToken.issue(member, UUID.randomUUID().toString(), hash, expiresAt);
        if (revokedAt != null) {
            token.revoke(revokedAt);
        }
        refreshTokenRepository.saveAndFlush(token);
        return hash;
    }

    private boolean exists(String tokenHash) {
        return refreshTokenRepository.findByTokenHash(tokenHash).isPresent();
    }
}
