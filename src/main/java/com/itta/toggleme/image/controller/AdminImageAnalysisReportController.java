package com.itta.toggleme.image.controller;

import com.itta.toggleme.image.dto.AdminImageAnalysisReportResponse;
import com.itta.toggleme.image.service.ImageAnalysisReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/ai-reports")
public class AdminImageAnalysisReportController {

    private final ImageAnalysisReportService reportService;

    @GetMapping
    public PagedModel<AdminImageAnalysisReportResponse> getReports(
            @PageableDefault(size = 20, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable page
    ) {
        return new PagedModel<>(reportService.getReports(page));
    }
}
