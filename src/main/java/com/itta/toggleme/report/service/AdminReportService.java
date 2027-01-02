package com.itta.toggleme.report.service;

import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemHiddenReason;
import com.itta.toggleme.item.domain.ItemTag;
import com.itta.toggleme.item.dto.ExtraLinkResponse;
import com.itta.toggleme.item.exception.ItemNotFoundException;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.item.repository.ItemTagRepository;
import com.itta.toggleme.item.service.ItemService;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.MemberStatus;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.report.domain.Report;
import com.itta.toggleme.report.domain.ReportReason;
import com.itta.toggleme.report.domain.ReportStatus;
import com.itta.toggleme.report.domain.ReportTargetType;
import com.itta.toggleme.report.dto.AdminReportResponse;
import com.itta.toggleme.report.dto.AdminReportResponse.ReasonSummary;
import com.itta.toggleme.report.dto.AdminReportResponse.Target;
import com.itta.toggleme.report.exception.PendingReportExistsException;
import com.itta.toggleme.report.exception.ReportNotFoundException;
import com.itta.toggleme.report.repository.ReportRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReportService {

    private final ReportRepository reportRepository;
    private final ReportService reportService;
    private final ItemRepository itemRepository;
    private final ItemTagRepository itemTagRepository;
    private final MemberRepository memberRepository;
    private final ItemService itemService;

    public Page<AdminReportResponse> getReports(ReportStatus status, Pageable page) {
        return reportRepository.findByStatus(status, page).map(this::toResponse);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void hide(Long reportId) {
        var target = findTarget(reportId);
        if (target.getTargetType() == ReportTargetType.ITEM) {
            Item item = itemRepository.findByIdForUpdate(target.getTargetId()).orElseThrow(ItemNotFoundException::new);
            if (hidePending(reportId, target)) {
                item.hide(item.isQuarantined() ? ItemHiddenReason.ADMIN_CHILD_SAFETY : ItemHiddenReason.ADMIN);
            }
        } else {
            Member member = memberRepository.findByIdForUpdate(target.getTargetId())
                    .filter(found -> found.getStatus() != MemberStatus.WITHDRAWN)
                    .orElseThrow(MemberNotFoundException::new);
            if (hidePending(reportId, target)) {
                member.suspend();
            }
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void dismiss(Long reportId) {
        var target = findTarget(reportId);
        if (target.getTargetType() == ReportTargetType.MEMBER) {
            memberRepository.findByIdForUpdate(target.getTargetId());
            Report report = findReportForUpdate(reportId);
            if (report.getStatus() == ReportStatus.PENDING) {
                report.dismiss();
            }
            return;
        }
        var item = itemRepository.findByIdForUpdate(target.getTargetId());
        Report report = findReportForUpdate(reportId);
        if (report.getStatus() != ReportStatus.PENDING) {
            return;
        }
        report.dismiss();
        item.ifPresent(this::updateAutomaticHide);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void unhide(Long itemId) {
        Item item = itemRepository.findByIdForUpdate(itemId).orElseThrow(ItemNotFoundException::new);
        if (reportRepository.countByTargetTypeAndTargetIdAndStatus(
                ReportTargetType.ITEM, itemId, ReportStatus.PENDING) > 0) {
            throw new PendingReportExistsException();
        }
        item.unhide();
    }

    @Transactional
    public void unsuspend(Long memberId) {
        memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new).unsuspend();
    }

    private boolean hidePending(Long reportId, ReportRepository.Target target) {
        if (findReportForUpdate(reportId).getStatus() != ReportStatus.PENDING) {
            return false;
        }
        reportRepository.findAllByTargetTypeAndTargetIdAndStatus(
                target.getTargetType(), target.getTargetId(), ReportStatus.PENDING).forEach(Report::hide);
        return true;
    }

    private void updateAutomaticHide(Item item) {
        ItemHiddenReason hiddenReason = item.getHiddenReason();
        if (hiddenReason != ItemHiddenReason.AUTO && hiddenReason != ItemHiddenReason.CHILD_SAFETY) {
            return;
        }
        if (reportRepository.existsByTargetTypeAndTargetIdAndStatusAndReason(
                ReportTargetType.ITEM, item.getId(), ReportStatus.PENDING, ReportReason.CHILD_SAFETY)) {
            item.hide(ItemHiddenReason.CHILD_SAFETY);
        } else if (reportService.hasAutoHideThreshold(item.getId())) {
            item.hide(ItemHiddenReason.AUTO);
        } else {
            item.unhide();
        }
    }

    private ReportRepository.Target findTarget(Long reportId) {
        return reportRepository.findTargetById(reportId).orElseThrow(ReportNotFoundException::new);
    }

    private Report findReportForUpdate(Long reportId) {
        return reportRepository.findByIdForUpdate(reportId).orElseThrow(ReportNotFoundException::new);
    }

    private AdminReportResponse toResponse(Report report) {
        Target target = report.getTargetType() == ReportTargetType.MEMBER
                ? memberRepository.findById(report.getTargetId())
                        .filter(member -> member.getStatus() != MemberStatus.WITHDRAWN)
                        .map(Target::fromMember)
                        .orElseGet(Target::deletedTarget)
                : itemRepository.findById(report.getTargetId())
                        .map(item -> summarizeItem(item, report.getStatus()))
                        .orElseGet(Target::deletedTarget);
        List<ReasonSummary> reasons = reportRepository.countReasons(report.getTargetType(), report.getTargetId())
                .stream()
                .map(row -> new ReasonSummary(row.getReason(), row.getCount()))
                .toList();
        return new AdminReportResponse(report.getId(), report.getTargetType(), report.getTargetId(), report.getReason(),
                report.getDetail(), report.getStatus(), report.getCreatedAt(), target,
                reasons.stream().mapToLong(ReasonSummary::count).sum(), reasons);
    }

    private Target summarizeItem(Item item, ReportStatus status) {
        List<String> tags = itemTagRepository.findAllByItemIdOrderByPosition(item.getId()).stream()
                .map(ItemTag::getName)
                .toList();
        // 처리가 끝난 신고에는 사진 보기 주소를 내려주지 않는다
        String imageUrl = status == ReportStatus.PENDING
                || (status == ReportStatus.HIDDEN && item.getHiddenReason() != null)
                ? itemService.resolveImageUrl(item)
                : null;
        return new Target(false, item.getHiddenReason() != null, item.getMember().getHandle(), null,
                imageUrl, item.getLinkUrl(),
                item.getExtraLinks().stream().map(ExtraLinkResponse::from).toList(), item.getMemo(), tags);
    }
}
