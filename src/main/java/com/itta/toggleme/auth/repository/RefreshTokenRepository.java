package com.itta.toggleme.auth.repository;

import com.itta.toggleme.auth.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select rt from RefreshToken rt where rt.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update RefreshToken rt
            set rt.revokedAt = :now, rt.updatedAt = :now
            where rt.sessionId = :sessionId and rt.revokedAt is null
            """)
    int revokeAllActiveInSession(String sessionId, Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update RefreshToken rt
            set rt.revokedAt = :now, rt.updatedAt = :now
            where rt.member.id = :memberId and rt.revokedAt is null
            """)
    int revokeAllActiveByMemberId(Long memberId, Instant now);

    // 회원 탈퇴
    @Modifying
    @Query("delete from RefreshToken rt where rt.member.id = :memberId")
    void deleteAllByMemberId(@Param("memberId") Long memberId);
}
