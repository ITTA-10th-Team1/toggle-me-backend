package com.itta.toggleme.dashboard.service;

import com.itta.toggleme.dashboard.domain.AdminNotice;
import com.itta.toggleme.dashboard.dto.AdminNoticeCreateRequest;
import com.itta.toggleme.dashboard.dto.AdminNoticeResponse;
import com.itta.toggleme.dashboard.exception.AdminNoticeNotFoundException;
import com.itta.toggleme.dashboard.repository.AdminNoticeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNoticeService {

    private final AdminNoticeRepository adminNoticeRepository;

    public Page<AdminNoticeResponse> getNotices(Pageable pageable) {
        return adminNoticeRepository.findAll(pageable).map(AdminNoticeResponse::from);
    }

    @Transactional
    public AdminNoticeResponse create(AdminNoticeCreateRequest request) {
        AdminNotice notice = adminNoticeRepository.save(AdminNotice.create(request.author(), request.content()));
        return AdminNoticeResponse.from(notice);
    }

    @Transactional
    public void delete(Long id) {
        AdminNotice notice = adminNoticeRepository.findById(id)
                .orElseThrow(AdminNoticeNotFoundException::new);
        adminNoticeRepository.delete(notice);
    }
}
