package com.itta.toggleme.item.dto;

import com.itta.toggleme.item.domain.ItemVisibility;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;

// null은 그대로 두고, 빈 문자열은 메모를, 빈 배열은 추가 링크를 지운다
public record ItemUpdateRequest(
        @Size(max = 200, message = "메모는 200자 이하로 입력해 주세요.")
        String memo,

        ItemVisibility visibility,

        @Size(max = 10, message = "추가 링크는 10개까지 넣을 수 있습니다.")
        List<@Valid ExtraLinkRequest> extraLinks
) {
}
