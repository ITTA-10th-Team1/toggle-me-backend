package com.itta.toggleme.item.dto;

// 저장하지 않는 TV 추천 한 건(영화·드라마 등). 제목이 맞는 포스터 사진을 찾은 작품만 내려간다
public record ContentRecommendationResponse(
        String title,
        String imageUrl
) implements RecommendationResponse {
}
