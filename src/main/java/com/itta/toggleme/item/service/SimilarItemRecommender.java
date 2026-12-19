package com.itta.toggleme.item.service;

import java.util.List;
import java.util.Objects;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

// 거울·TV·화장대 기록의 태그로 비슷한 것을 AI에게 묻는다. 사진은 보내지 않고 태그만 보낸다.
// 냉장고(FoodRecommender)·책장(BookRecommender)과 같은 방식이다
@Component
public class SimilarItemRecommender {

    public enum Kind {
        MIRROR_SHOPPING("""
                사용자가 거울에 기록한 착장 사진의 태그다: %s
                이 착장과 비슷한 옷을 쇼핑몰에서 찾을 검색어를 3개 만든다.
                - 계절, 색, 핏, 옷 종류 순서의 짧은 한국어로 쓴다(예: 가을 베이지 오버핏 트렌치코트)
                - 각 검색어는 20자 이내, 브랜드명·설명·#은 쓰지 않는다
                """, 3, 20),
        TV_CONTENT("""
                사용자가 TV에 기록한 영상 콘텐츠(영화·드라마·예능 등)의 태그다: %s
                이 태그와 분위기나 장르가 비슷한 실제로 개봉하거나 방영된 작품을 5개 추천한다.
                - 작품 제목만 쓴다. 40자 이내, 설명·연도·#은 쓰지 않는다
                - 확실히 존재하는 작품만 쓰고, 태그에 이미 제목이 있는 작품은 피한다
                """, 5, 40),
        COSMETIC("""
                사용자가 화장대에 기록한 화장품 사진의 태그다: %s
                이 태그와 비슷한 실제로 판매되는 화장품을 5개 추천한다.
                - 브랜드명과 제품명을 함께 정식 이름으로 쓴다(예: 라네즈 워터뱅크 크림). 40자 이내, 설명·#은 쓰지 않는다
                - 확실히 존재하는 제품만 쓰고, 태그에 이미 있는 제품은 피한다
                """, 5, 40);

        private final String prompt;
        private final int maxCount;
        private final int maxLength;

        Kind(String prompt, int maxCount, int maxLength) {
            this.prompt = prompt;
            this.maxCount = maxCount;
            this.maxLength = maxLength;
        }
    }

    // 모델 출력이 규칙을 넘길 때가 있어 서버가 한 번 더 정리한다
    record Names(List<String> names) {
    }

    private final ChatClient chatClient;

    public SimilarItemRecommender(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    public List<String> recommend(Kind kind, List<String> tags) {
        Names result = chatClient.prompt()
                .user(kind.prompt.formatted(String.join(", ", tags.stream().map(tag -> "#" + tag).toList())))
                .call()
                .entity(Names.class);
        return result == null || result.names() == null ? List.of() : clean(kind, result.names());
    }

    static List<String> clean(Kind kind, List<String> names) {
        return names.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .map(name -> name.startsWith("#") ? name.substring(1).strip() : name)
                .filter(name -> !name.isEmpty() && name.length() <= kind.maxLength)
                .distinct()
                .limit(kind.maxCount)
                .toList();
    }
}
