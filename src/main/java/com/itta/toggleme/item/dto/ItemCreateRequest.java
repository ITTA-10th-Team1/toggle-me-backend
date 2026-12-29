package com.itta.toggleme.item.dto;

import com.itta.toggleme.item.domain.ItemVisibility;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ItemCreateRequest(
        @Size(max = 500, message = "이미지 키가 너무 깁니다.")
        String imageKey,

        @Size(max = 500, message = "링크 주소가 너무 깁니다.")
        String linkUrl,

        @Size(max = 10, message = "추가 링크는 10개까지 넣을 수 있습니다.")
        List<@Valid ExtraLinkRequest> extraLinks,

        @NotNull(message = "가구 종류는 필수입니다.")
        Long furnitureTypeId,
        Integer floorNumber,

        @Size(max = 200, message = "메모는 200자 이하로 입력해 주세요.")
        String memo,

        ItemVisibility visibility,

        // 사용자가 고른 태그. '#'는 붙여도 되고 빼도 된다. 비우거나 null이면 태그 없이 저장한다
        @Size(max = 3, message = "태그는 3개까지 고를 수 있습니다.")
        List<String> tags
) {
}
