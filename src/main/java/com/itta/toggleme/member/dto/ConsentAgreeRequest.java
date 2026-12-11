package com.itta.toggleme.member.dto;

import com.itta.toggleme.member.domain.ConsentType;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

public record ConsentAgreeRequest(
        @NotEmpty(message = "동의 종류를 한 개 이상 선택해야 합니다.")
        Set<@NotNull ConsentType> types
) {
}
