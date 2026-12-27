package com.itta.toggleme.item.dto;

import com.itta.toggleme.item.domain.ExtraLink;
import com.itta.toggleme.item.exception.ItemExtraLinkInvalidException;
import jakarta.validation.constraints.Size;
import java.net.URI;

public record ExtraLinkRequest(
        String url,
        @Size(max = 200, message = "메모는 200자 이하로 입력해 주세요.")
        String memo
) {

    public ExtraLink toExtraLink() {
        if (url == null) {
            throw new ItemExtraLinkInvalidException();
        }
        String trimmedUrl = url.strip();
        if (trimmedUrl.length() > 500) {
            throw new ItemExtraLinkInvalidException();
        }
        URI uri;
        try {
            uri = URI.create(trimmedUrl);
        } catch (IllegalArgumentException e) {
            throw new ItemExtraLinkInvalidException();
        }
        boolean http = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
        if (!http || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getPort() > 65535) {
            throw new ItemExtraLinkInvalidException();
        }
        return new ExtraLink(trimmedUrl, memo);
    }
}
