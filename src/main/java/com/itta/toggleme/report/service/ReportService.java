package com.itta.toggleme.report.service;

import com.itta.toggleme.follow.service.VisibleMemberService;
import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemHiddenReason;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.item.exception.ItemNotFoundException;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.MemberStatus;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.report.domain.Report;
import com.itta.toggleme.report.domain.ReportReason;
import com.itta.toggleme.report.domain.ReportStatus;
import com.itta.toggleme.report.domain.ReportTargetType;
import com.itta.toggleme.report.dto.ReportCreateRequest;
import com.itta.toggleme.report.exception.DuplicateReportException;
import com.itta.toggleme.report.exception.ReportSelfException;
import com.itta.toggleme.report.repository.ReportRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {

    private static final int AUTO_HIDE_THRESHOLD = 3;
    private static final String UNIQUE_REPORT = "uk_report_reporter_target";

    private final ReportRepository reportRepository;
    private final MemberRepository memberRepository;
    private final ItemRepository itemRepository;
    private final VisibleMemberService visibleMemberService;
    private final MeterRegistry meterRegistry;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void create(Long reporterId, ReportCreateRequest request) {
        if (request.targetType() == ReportTargetType.MEMBER) {
            Long targetId = memberRepository.findIdByHandle(request.handle().strip().toLowerCase(Locale.ROOT))
                    .orElseThrow(MemberNotFoundException::new);
            requireOtherMember(reporterId, targetId);
            // 신고자 외래 키가 잡는 잠금과 대상 잠금이 서로 교차하지 않게 같은 순서로 잠근다
            if (memberRepository.lockPair(reporterId, targetId).size() != 2) {
                throw new MemberNotFoundException();
            }
            Member target = memberRepository.findById(targetId).orElseThrow(MemberNotFoundException::new);
            if (!alreadyReported(reporterId, request, targetId)) {
                if (!isReportableMember(target)) {
                    throw new MemberNotFoundException();
                }
                save(reporterId, targetId, targetId, request);
            }
        } else {
            createItemReport(reporterId, request);
        }
    }

    private void createItemReport(Long reporterId, ReportCreateRequest request) {
        Long itemId = request.itemId();
        // 같은 기록의 신고·관리자 조치를 직렬화하고, 잠금을 얻은 뒤 먼저 커밋된 신고를 확인한다
        var candidate = itemRepository.findByIdForUpdate(itemId);
        if (alreadyReported(reporterId, request, itemId)) {
            return;
        }
        Item item = candidate.orElseThrow(ItemNotFoundException::new);
        requireOtherMember(reporterId, item.getMember().getId());
        // 다른 회원에게는 1층 기록만 보이므로 다른 층 기록은 신고할 수 없다
        if (item.getFloorNumber() != 1 || item.getVisibility() != ItemVisibility.PUBLIC
                || item.getHiddenReason() != null || !isReportableMember(item.getMember())) {
            throw new ItemNotFoundException();
        }

        save(reporterId, itemId, item.getMember().getId(), request);
        if (request.reason() == ReportReason.CHILD_SAFETY) {
            item.hide(ItemHiddenReason.CHILD_SAFETY);
        } else if (hasAutoHideThreshold(itemId)) {
            item.hide(ItemHiddenReason.AUTO);
        }
    }

    boolean hasAutoHideThreshold(Long itemId) {
        return reportRepository.countByTargetTypeAndTargetIdAndStatus(
                ReportTargetType.ITEM, itemId, ReportStatus.PENDING) >= AUTO_HIDE_THRESHOLD;
    }

    private boolean alreadyReported(Long reporterId, ReportCreateRequest request, Long targetId) {
        return reportRepository.existsByReporterIdAndTargetTypeAndTargetId(reporterId, request.targetType(), targetId);
    }

    private void requireOtherMember(Long reporterId, Long targetMemberId) {
        if (reporterId.equals(targetMemberId)) {
            throw new ReportSelfException();
        }
    }

    // 차단한 사이에서도 신고할 수 있게 차단 여부는 보지 않는다
    private boolean isReportableMember(Member target) {
        return target.getStatus() == MemberStatus.ACTIVE && visibleMemberService.isRoomPublic(target.getId());
    }

    private void save(Long reporterId, Long targetId, Long targetMemberId, ReportCreateRequest request) {
        Member reporter = memberRepository.getReferenceById(reporterId);
        try {
            reportRepository.saveAndFlush(
                    Report.submit(reporter, request.targetType(), targetId, targetMemberId,
                            request.reason(), request.detail()));
        } catch (DataIntegrityViolationException e) {
            String message = e.getMostSpecificCause().getMessage();
            if (message != null && message.contains(UNIQUE_REPORT)) {
                throw new DuplicateReportException(e);
            }
            throw e;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                meterRegistry.counter("report.created", "reason", request.reason().name()).increment();
            }
        });
    }
}
