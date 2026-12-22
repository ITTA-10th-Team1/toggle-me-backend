package com.itta.toggleme.dashboard.dto;

import com.itta.toggleme.dashboard.domain.AdminNotice;
import java.time.Instant;

public record AdminNoticeResponse(
        Long id,
        String author,
        String content,
        Instant createdAt
) {

    public static AdminNoticeResponse from(AdminNotice notice) {
        return new AdminNoticeResponse(
                notice.getId(),
                notice.getAuthor(),
                notice.getContent(),
                notice.getCreatedAt()
        );
    }
}
