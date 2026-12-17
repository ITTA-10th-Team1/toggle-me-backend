package com.itta.toggleme.image.dto;

import com.itta.toggleme.image.domain.ImageAnalysisReportReason;
import com.itta.toggleme.image.domain.ImageAnalysisReportTarget;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

public record ImageAnalysisReportCreateRequest(
        @NotEmpty(message = "신고할 항목을 골라 주세요.")
        Set<@NotNull ImageAnalysisReportTarget> targets,

        @NotNull(message = "신고 이유를 골라 주세요.")
        ImageAnalysisReportReason reason
) {
}
