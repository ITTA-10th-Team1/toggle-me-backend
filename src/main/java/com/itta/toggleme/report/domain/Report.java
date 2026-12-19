package com.itta.toggleme.report.domain;

import com.itta.toggleme.global.entity.BaseTimeEntity;
import com.itta.toggleme.member.domain.Member;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id", nullable = false)
    private Member reporter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportTargetType targetType;

    @Column(nullable = false)
    private Long targetId;

    // 신고당한 회원(기록 신고면 기록 주인). 탈퇴하면 ReportRepository.markTargetWithdrawn이 탈퇴 시각을 남긴다
    private Long targetMemberId;

    private Instant targetWithdrawnAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportReason reason;

    @Column(length = 200)
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportStatus status;

    private Report(
            Member reporter, ReportTargetType targetType, Long targetId, Long targetMemberId,
            ReportReason reason, String detail
    ) {
        this.reporter = reporter;
        this.targetType = targetType;
        this.targetId = targetId;
        this.targetMemberId = targetMemberId;
        this.reason = reason;
        this.detail = detail;
        this.status = ReportStatus.PENDING;
    }

    public static Report submit(
            Member reporter, ReportTargetType targetType, Long targetId, Long targetMemberId,
            ReportReason reason, String detail
    ) {
        return new Report(reporter, targetType, targetId, targetMemberId, reason, detail);
    }

    public void hide() {
        status = ReportStatus.HIDDEN;
    }

    public void dismiss() {
        status = ReportStatus.DISMISSED;
    }
}
