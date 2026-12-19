package com.itta.toggleme.report.repository;

import com.itta.toggleme.report.domain.Report;
import com.itta.toggleme.report.domain.ReportReason;
import com.itta.toggleme.report.domain.ReportStatus;
import com.itta.toggleme.report.domain.ReportTargetType;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ReportRepository extends JpaRepository<Report, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetId(Long reporterId, ReportTargetType targetType, Long targetId);

    long countByTargetTypeAndTargetIdAndStatus(ReportTargetType targetType, Long targetId, ReportStatus status);

    boolean existsByTargetTypeAndTargetIdAndStatusAndReason(
            ReportTargetType targetType, Long targetId, ReportStatus status, ReportReason reason
    );

    List<Report> findAllByTargetTypeAndTargetIdAndStatus(
            ReportTargetType targetType, Long targetId, ReportStatus status
    );

    Page<Report> findByStatus(ReportStatus status, Pageable pageable);

    Optional<Target> findTargetById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Report r where r.id = :id")
    Optional<Report> findByIdForUpdate(Long id);

    @Query("""
            select r.reason as reason, count(r) as count from Report r
            where r.targetType = :type and r.targetId = :targetId
            group by r.reason
            """)
    List<ReasonCount> countReasons(ReportTargetType type, Long targetId);

    // 회원 탈퇴. 그 회원을 대상으로 한 신고의 보관 기간을 시작한다
    @Modifying
    @Query("""
            update Report r set r.targetWithdrawnAt = :now
            where r.targetMemberId = :memberId and r.targetWithdrawnAt is null
            """)
    int markTargetWithdrawn(@Param("memberId") Long memberId, @Param("now") Instant now);

    /** 대상 회원이 기준보다 먼저 탈퇴한 신고를 최대 limit개 지우고 지운 개수를 돌려준다. */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "delete from report where target_withdrawn_at < :cutoff limit :limit", nativeQuery = true)
    int deleteTargetWithdrawnBefore(@Param("cutoff") Instant cutoff, @Param("limit") int limit);

    interface Target {
        ReportTargetType getTargetType();
        Long getTargetId();
    }

    interface ReasonCount {
        ReportReason getReason();
        long getCount();
    }
}
