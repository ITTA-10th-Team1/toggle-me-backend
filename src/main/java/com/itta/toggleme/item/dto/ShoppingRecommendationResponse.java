package com.itta.toggleme.item.dto;

// 저장하지 않는 거울 추천 한 건. 쇼핑몰 검색어이고 링크는 앱이 만든다
public record ShoppingRecommendationResponse(
        String query
) implements RecommendationResponse {
}
