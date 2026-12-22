package com.itta.toggleme.dashboard.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminNoticeCreateRequest(
        @NotBlank(message = "작성자는 필수입니다.")
        @Size(max = 20, message = "작성자는 20자 이하로 입력해 주세요.")
        String author,

        @NotBlank(message = "공지 내용은 필수입니다.")
        @Size(max = 500, message = "공지 내용은 500자 이하로 입력해 주세요.")
        String content
) {

    public AdminNoticeCreateRequest {
        author = author == null ? null : author.strip();
        content = content == null ? null : content.strip();
    }
}
