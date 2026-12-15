package com.itta.toggleme.item.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ItemLinkPreviewRequest(
        @NotBlank(message = "링크 주소는 필수입니다.")
        @Size(max = 500, message = "링크 주소가 너무 깁니다.")
        String url
) {
}
