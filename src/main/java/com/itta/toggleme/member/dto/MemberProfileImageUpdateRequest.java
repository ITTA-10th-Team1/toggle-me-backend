package com.itta.toggleme.member.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MemberProfileImageUpdateRequest(
        @Schema(description = "기존 이미지 업로드 API에서 발급받아 S3에 업로드한 이미지 키")
        @NotBlank(message = "이미지 키는 필수입니다.")
        @Size(max = 500, message = "이미지 키가 너무 깁니다.")
        String imageKey
) {
}
