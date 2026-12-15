package com.itta.toggleme.item.dto;

import java.util.List;

public record ItemLinkPreviewResponse(
        String url,
        String title,
        String channel,
        String thumbnailUrl,
        List<String> tags
) {
}
