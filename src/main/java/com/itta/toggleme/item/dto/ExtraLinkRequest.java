package com.itta.toggleme.item.dto;

import jakarta.validation.constraints.Size;

public record ExtraLinkRequest(
        @Size(max = 500, message = "링크 주소가 너무 깁니다.")
        String url,
        @Size(max = 200, message = "메모는 200자 이하로 입력해 주세요.")
        String memo
) {
}
