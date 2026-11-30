package com.itta.toggleme.dashboard.dto;

import com.itta.toggleme.global.exception.RecentErrors;
import java.time.Instant;

public record RecentErrorResponse(Instant occurredAt, String method, String path, String type, String message) {

    public static RecentErrorResponse from(RecentErrors.Entry entry) {
        return new RecentErrorResponse(entry.occurredAt(), entry.method(), entry.path(), entry.type(), entry.message());
    }
}
