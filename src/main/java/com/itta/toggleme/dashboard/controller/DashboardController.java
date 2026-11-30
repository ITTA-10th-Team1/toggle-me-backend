package com.itta.toggleme.dashboard.controller;

import com.itta.toggleme.dashboard.dto.DashboardResponse;
import com.itta.toggleme.dashboard.dto.RecentErrorResponse;
import com.itta.toggleme.dashboard.service.DashboardService;
import com.itta.toggleme.global.exception.RecentErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "관리자 대시보드", description = "서비스 핵심 지표")
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;
    private final RecentErrors recentErrors;

    @Operation(summary = "관리자 대시보드 지표 조회")
    @GetMapping
    public ResponseEntity<DashboardResponse> getDashboard(
            @RequestParam(defaultValue = "14") @Min(1) @Max(90) int days
    ) {
        return ResponseEntity.ok(dashboardService.getDashboard(days));
    }

    @Operation(summary = "최근 미처리 서버 오류 조회")
    @GetMapping("/recent-errors")
    public ResponseEntity<List<RecentErrorResponse>> getRecentErrors() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(recentErrors.list().stream().map(RecentErrorResponse::from).toList());
    }
}
