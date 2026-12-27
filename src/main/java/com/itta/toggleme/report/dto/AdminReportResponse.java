package com.itta.toggleme.report.dto;

import com.itta.toggleme.item.dto.ExtraLinkResponse;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.MemberStatus;
import com.itta.toggleme.report.domain.ReportReason;
import com.itta.toggleme.report.domain.ReportStatus;
import com.itta.toggleme.report.domain.ReportTargetType;
import java.time.Instant;
import java.util.List;

public record AdminReportResponse(
        Long id,
        ReportTargetType targetType,
        Long targetId,
        ReportReason reason,
        String detail,
        ReportStatus status,
        Instant createdAt,
        Target target,
        long reportCount,
        List<ReasonSummary> reasons
) {

    public record Target(
            boolean deleted,
            boolean restricted,
            String handle,
            String nickname,
            String imageUrl,
            String linkUrl,
            List<ExtraLinkResponse> extraLinks,
            String memo,
            List<String> tags
    ) {

        public static Target fromMember(Member member) {
            return new Target(false, member.getStatus() == MemberStatus.SUSPENDED,
                    member.getHandle(), member.getNickname(), null, null, List.of(), null, List.of());
        }

        public static Target deletedTarget() {
            return new Target(true, false, null, "삭제됨", null, null, List.of(), null, List.of());
        }
    }

    public record ReasonSummary(ReportReason reason, long count) {
    }
}
