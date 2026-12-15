package com.itta.toggleme.report.controller;

import com.itta.toggleme.report.dto.ReportCreateRequest;
import com.itta.toggleme.report.exception.DuplicateReportException;
import com.itta.toggleme.report.service.ReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReportCreateRequest request) {
        reportService.create(Long.valueOf(jwt.getSubject()), request);
    }

    @ExceptionHandler(DuplicateReportException.class)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void handleDuplicateReport() {
    }
}
