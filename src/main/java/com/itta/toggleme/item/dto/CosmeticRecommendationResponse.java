package com.itta.toggleme.item.dto;

// 저장하지 않는 화장대 추천 한 건. 이름이 맞는 제품 사진을 찾은 화장품만 내려간다
public record CosmeticRecommendationResponse(
        String name,
        String imageUrl
) implements RecommendationResponse {
}
