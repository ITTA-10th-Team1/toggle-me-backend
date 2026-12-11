package com.itta.toggleme.member.repository;

import com.itta.toggleme.member.domain.MemberConsent;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberConsentRepository extends JpaRepository<MemberConsent, Long> {

    List<MemberConsent> findAllByMemberIdAndWithdrawnAtIsNullAndVersionIn(Long memberId, Collection<String> versions);

    // 유니크 키가 충돌하면 철회된 경우에만 동의 시각을 갱신한다. 철회 시각은 마지막에 비운다.
    @Modifying
    @Query(value = """
            INSERT INTO member_consent (member_id, type, version, agreed_at, created_at, updated_at)
            VALUES (:memberId, :type, :version, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            ON DUPLICATE KEY UPDATE
                agreed_at = IF(withdrawn_at IS NULL, agreed_at, UTC_TIMESTAMP(6)),
                updated_at = IF(withdrawn_at IS NULL, updated_at, UTC_TIMESTAMP(6)),
                withdrawn_at = NULL
            """, nativeQuery = true)
    void agree(@Param("memberId") Long memberId, @Param("type") String type, @Param("version") String version);

    @Modifying
    @Query(value = """
            UPDATE member_consent
            SET withdrawn_at = UTC_TIMESTAMP(6), updated_at = UTC_TIMESTAMP(6)
            WHERE member_id = :memberId AND type = :type AND version = :version AND withdrawn_at IS NULL
            """, nativeQuery = true)
    void withdraw(@Param("memberId") Long memberId, @Param("type") String type, @Param("version") String version);
}
