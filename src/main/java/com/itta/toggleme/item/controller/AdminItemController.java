package com.itta.toggleme.item.controller;

import com.itta.toggleme.report.service.AdminReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/items")
public class AdminItemController {

    private final AdminReportService adminReportService;

    @PostMapping("/{id}/unhide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unhide(@PathVariable Long id) {
        adminReportService.unhide(id);
    }
}
