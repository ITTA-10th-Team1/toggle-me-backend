package com.itta.toggleme.item.dto;

import com.itta.toggleme.item.domain.ExtraLink;

public record ExtraLinkResponse(String url, String memo) {

    public static ExtraLinkResponse from(ExtraLink link) {
        return new ExtraLinkResponse(link.url(), link.memo());
    }
}
