package com.itta.toggleme.item.dto;

import java.util.List;

public record ItemCalendarSummaryResponse(
        long itemCount,
        TopFurniture topFurniture,
        List<String> topTags
) {
    public record TopFurniture(Long furnitureTypeId, String name) {
    }
}
