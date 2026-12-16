package com.itta.toggleme.image.service;

import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisReport;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.image.domain.ImageAnalysisResult.FurnitureCandidate;
import com.itta.toggleme.image.domain.ImageAnalysisStatus;
import com.itta.toggleme.image.dto.AdminImageAnalysisReportResponse;
import com.itta.toggleme.image.dto.ImageAnalysisReportCreateRequest;
import com.itta.toggleme.image.exception.ImageAnalysisNotCompletedException;
import com.itta.toggleme.image.exception.ImageAnalysisNotFoundException;
import com.itta.toggleme.image.repository.ImageAnalysisReportRepository;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ImageAnalysisReportService {

    private final ImageAnalysisRepository imageAnalysisRepository;
    private final ImageAnalysisReportRepository reportRepository;
    private final ImageService imageService;

    // 분석 1건당 1건만 남긴다. 다시 누르거나 재시도한 요청은 처음 신고를 그대로 두고 성공으로 끝낸다
    @Transactional
    public void report(Long memberId, Long analysisId, ImageAnalysisReportCreateRequest request) {
        // 분석 행을 먼저 잠가 동시 요청이 둘 다 '신고 없음'을 보고 저장하지 않게 한다
        ImageAnalysis analysis = imageAnalysisRepository.findByIdAndMemberIdForUpdate(analysisId, memberId)
                .orElseThrow(ImageAnalysisNotFoundException::new);
        if (analysis.currentStatus(Instant.now()) != ImageAnalysisStatus.COMPLETED) {
            throw new ImageAnalysisNotCompletedException();
        }
        if (reportRepository.existsByImageAnalysisId(analysisId)) {
            return;
        }
        reportRepository.save(ImageAnalysisReport.submit(analysis, request.targets(), request.reason()));
    }

    public Page<AdminImageAnalysisReportResponse> getReports(Pageable pageable) {
        return reportRepository.findAllBy(pageable).map(this::toResponse);
    }

    private AdminImageAnalysisReportResponse toResponse(ImageAnalysisReport report) {
        ImageAnalysis analysis = report.getImageAnalysis();
        ImageAnalysisResult result = analysis.getResult();
        Set<String> furnitureCodes = new LinkedHashSet<>();
        Set<String> tags = new LinkedHashSet<>();
        if (analysis.getFurnitureType() != null) {
            furnitureCodes.add(analysis.getFurnitureType().getCode());
        }
        if (result != null) {
            if (result.tags() != null) {
                tags.addAll(result.tags());
            }
            if (result.candidates() != null) {
                for (FurnitureCandidate candidate : result.candidates()) {
                    furnitureCodes.add(candidate.furnitureCode());
                    if (candidate.tags() != null) {
                        tags.addAll(candidate.tags());
                    }
                }
            }
        }
        return new AdminImageAnalysisReportResponse(report.getId(), report.getCreatedAt(), report.getReason(),
                report.getTargets(), analysis.getMember().getHandle(),
                imageService.createViewUrl(analysis.getImageKey()),
                List.copyOf(furnitureCodes), List.copyOf(tags));
    }
}
