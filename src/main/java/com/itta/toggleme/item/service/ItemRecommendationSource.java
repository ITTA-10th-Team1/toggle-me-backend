package com.itta.toggleme.item.service;

import java.util.List;

// AI 추천에 필요한 기록 정보(가구 code, 태그 이름, 링크 기록 여부). 트랜잭션 밖에서 쓸 수 있게 값만 담는다
public record ItemRecommendationSource(String furnitureCode, List<String> tags, boolean linkRecord) {

    public ItemRecommendationSource(String furnitureCode, List<String> tags) {
        this(furnitureCode, tags, false);
    }
}
