package com.itta.toggleme.report.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.itta.toggleme.report.domain.ReportReason;
import com.itta.toggleme.report.domain.ReportTargetType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ReportCreateRequest(
        @NotNull ReportTargetType targetType,
        @Size(max = 30) String handle,
        @Positive Long itemId,
        @NotNull ReportReason reason,
        @Size(max = 200) String detail
) {

    @JsonIgnore
    @AssertTrue(message = "회원은 고유 ID, 기록은 기록 ID를 입력해 주세요.")
    public boolean isTargetValid() {
        return switch (targetType) {
            case MEMBER -> handle != null && !handle.isBlank() && itemId == null;
            case ITEM -> itemId != null && handle == null;
            case null -> true;
        };
    }
}
