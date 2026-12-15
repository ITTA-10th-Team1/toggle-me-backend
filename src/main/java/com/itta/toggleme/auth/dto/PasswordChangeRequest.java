package com.itta.toggleme.auth.dto;

import com.itta.toggleme.global.validation.MaxBytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(
        @NotBlank(message = "현재 비밀번호는 필수입니다.")
        @MaxBytes(value = 72, message = "현재 비밀번호가 올바르지 않습니다.")
        String currentPassword,

        @NotBlank(message = "새 비밀번호는 필수입니다.")
        @Size(min = 8, message = "비밀번호는 8자 이상이어야 합니다.")
        @MaxBytes(value = 72, message = "비밀번호가 너무 깁니다. 영문 72자 또는 한글 24자 이하로 입력해 주세요.")
        String newPassword
) {

    @Override
    public String toString() {
        return "PasswordChangeRequest[]";
    }
}
