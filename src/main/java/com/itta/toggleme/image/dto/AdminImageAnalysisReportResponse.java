package com.itta.toggleme.image.dto;

import com.itta.toggleme.image.domain.ImageAnalysisReportReason;
import com.itta.toggleme.image.domain.ImageAnalysisReportTarget;
import java.time.Instant;
import java.util.List;

public record AdminImageAnalysisReportResponse(
        Long id,
        Instant createdAt,
        ImageAnalysisReportReason reason,
        List<ImageAnalysisReportTarget> targets,
        String handle,
        String imageUrl,
        List<String> furnitureCodes,
        List<String> tags
) {
}
