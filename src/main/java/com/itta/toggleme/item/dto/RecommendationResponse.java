package com.itta.toggleme.item.dto;

// AI 추천 한 건의 공통 타입. 가구마다 모양이 달라서 구현을 나눈다
// (냉장고: 이름·사진, 책장: 제목·저자·표지·링크, 거울: 쇼핑 검색어, TV: 제목·포스터, 화장대: 이름·사진)
public sealed interface RecommendationResponse permits FoodRecommendationResponse, BookRecommendationResponse,
        ShoppingRecommendationResponse, ContentRecommendationResponse, CosmeticRecommendationResponse {
}
