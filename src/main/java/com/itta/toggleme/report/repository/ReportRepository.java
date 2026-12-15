package com.itta.toggleme.report.repository;

import com.itta.toggleme.report.domain.Report;
import com.itta.toggleme.report.domain.ReportReason;
import com.itta.toggleme.report.domain.ReportStatus;
import com.itta.toggleme.report.domain.ReportTargetType;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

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

    interface Target {
        ReportTargetType getTargetType();
        Long getTargetId();
    }

    interface ReasonCount {
        ReportReason getReason();
        long getCount();
    }
}
