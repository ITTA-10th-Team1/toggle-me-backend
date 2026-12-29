package com.itta.toggleme.item.dto;

import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemVisibility;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record ItemResponse(
        Long id,
        Long furnitureTypeId,
        int floorNumber,
        LocalDate recordedOn,
        String imageUrl,
        String linkUrl,
        List<ExtraLinkResponse> extraLinks,
        String linkTitle,
        String memo,
        ItemVisibility visibility,
        // '#' 없는 태그 이름, 고른 순서대로
        List<String> tags,
        Instant createdAt,
        // 이 기록의 AI 분석 번호(신고 API에 쓴다). 기록 상세 조회에서만 채우고, 사진 또는 분석이 없으면 null
        Long analysisId
) {

    public static ItemResponse from(Item item, String imageUrl, List<String> tags) {
        return new ItemResponse(
                item.getId(),
                item.getFurnitureType().getId(),
                item.getFloorNumber(),
                item.getRecordedOn(),
                imageUrl,
                item.getLinkUrl(),
                item.getExtraLinks().stream().map(ExtraLinkResponse::from).toList(),
                item.getLinkTitle(),
                item.getMemo(),
                item.getVisibility(),
                tags,
                item.getCreatedAt(),
                null
        );
    }

    public ItemResponse withAnalysisId(Long analysisId) {
        return new ItemResponse(id, furnitureTypeId, floorNumber, recordedOn, imageUrl, linkUrl, extraLinks,
                linkTitle, memo, visibility, tags, createdAt, analysisId);
    }
}
