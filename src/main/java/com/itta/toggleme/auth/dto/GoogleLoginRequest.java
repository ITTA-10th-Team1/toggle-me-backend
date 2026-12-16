package com.itta.toggleme.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GoogleLoginRequest(
        @NotBlank(message = "구글 ID 토큰은 필수입니다.")
        @Size(max = 4000, message = "구글 ID 토큰이 너무 깁니다.")
        String idToken
) {
}
