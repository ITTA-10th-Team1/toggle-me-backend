package com.itta.toggleme.dashboard.controller;

import com.itta.toggleme.dashboard.dto.AdminNoticeCreateRequest;
import com.itta.toggleme.dashboard.dto.AdminNoticeResponse;
import com.itta.toggleme.dashboard.service.AdminNoticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "관리자 공지", description = "관리자 대시보드 공지 조회·작성·삭제")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/notices")
public class AdminNoticeController {

    private final AdminNoticeService adminNoticeService;

    @Operation(summary = "관리자 공지 목록 조회")
    @GetMapping
    public PagedModel<AdminNoticeResponse> getNotices(
            @PageableDefault(size = 10, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable page
    ) {
        return new PagedModel<>(adminNoticeService.getNotices(page));
    }

    @Operation(summary = "관리자 공지 작성")
    @PostMapping
    public ResponseEntity<AdminNoticeResponse> create(@Valid @RequestBody AdminNoticeCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(adminNoticeService.create(request));
    }

    @Operation(summary = "관리자 공지 삭제")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        adminNoticeService.delete(id);
    }
}
