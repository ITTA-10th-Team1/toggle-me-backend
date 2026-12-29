package com.itta.toggleme.item.controller;

import com.itta.toggleme.item.domain.ItemSort;
import com.itta.toggleme.item.dto.ItemCalendarDayResponse;
import com.itta.toggleme.item.dto.ItemCalendarSummaryResponse;
import com.itta.toggleme.item.dto.ItemCreateRequest;
import com.itta.toggleme.item.dto.ItemLinkPreviewRequest;
import com.itta.toggleme.item.dto.ItemLinkPreviewResponse;
import com.itta.toggleme.item.dto.ItemResponse;
import com.itta.toggleme.item.dto.ItemUpdateRequest;
import com.itta.toggleme.item.dto.RecommendationResponse;
import com.itta.toggleme.item.service.ItemLinkPreviewService;
import com.itta.toggleme.item.service.ItemRecommendationService;
import com.itta.toggleme.item.service.ItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "아이템", description = "모든 가구 공통 기록 등록·조회·수정·삭제")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/items")
public class ItemController {

    private final ItemService itemService;
    private final ItemLinkPreviewService itemLinkPreviewService;
    private final ItemRecommendationService itemRecommendationService;

    @Operation(summary = "아이템 기록 저장 (사진 필수, 태그 0~3개)",
            description = "floorNumber를 생략하면 1층에 기록합니다. 다른 층은 내 활성 방에 있어야 합니다. "
                    + "박스 외에는 해당 층에 켜진 가구에만 기록할 수 있습니다. "
                    + "TV에는 유튜브 영상으로 대표 링크 1개와 추가 링크 최대 10개를 선택해 붙일 수 있다. "
                    + "추가 링크마다 메모를 넣을 수 있다. 연령 제한 유튜브 영상은 400 ITEM_LINK_AGE_RESTRICTED를 반환한다.")
    @PostMapping
    public ResponseEntity<ItemResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ItemCreateRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(itemService.create(memberId(jwt), request));
    }

    @Operation(summary = "TV 유튜브 링크 미리보기와 태그 추천 (회원당 하루 30회)",
            description = "유튜브 연령 제한 영상이면 400 ITEM_LINK_AGE_RESTRICTED를 반환한다.")
    @PostMapping("/link-preview")
    public ResponseEntity<ItemLinkPreviewResponse> previewLink(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ItemLinkPreviewRequest request
    ) {
        return ResponseEntity.ok(itemLinkPreviewService.preview(memberId(jwt), request.url()));
    }

    @Operation(summary = "내 하루 기록 조회 (date=YYYY-MM-DD)",
            description = "floorNumber를 보내면 해당 층만 조회합니다. 층을 생략하면 가구 지정 시 1층, "
                    + "가구 미지정 시 모든 층을 조회합니다. 방에서 뺀 가구의 기록도 포함합니다.")
    @GetMapping
    public ResponseEntity<List<ItemResponse>> getByDate(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) Long furnitureTypeId,
            @RequestParam(required = false) Integer floorNumber,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(itemService.getByDate(memberId(jwt), furnitureTypeId, floorNumber, date));
    }

    @Operation(summary = "내 월간 달력 (month=YYYY-MM)",
            description = "날짜별 기록 수와 첫 사진을 반환합니다. "
                    + "floorNumber를 보내면 해당 층만 조회합니다. 층을 생략하면 가구 지정 시 1층, "
                    + "가구 미지정 시 모든 층을 조회합니다. 방에서 뺀 가구의 기록도 포함합니다.")
    @GetMapping("/calendar")
    public ResponseEntity<List<ItemCalendarDayResponse>> getCalendar(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) Long furnitureTypeId,
            @RequestParam(required = false) Integer floorNumber,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month
    ) {
        return ResponseEntity.ok(itemService.getCalendar(memberId(jwt), furnitureTypeId, floorNumber, month));
    }

    @Operation(summary = "내 월간 기록 요약 (month=YYYY-MM)",
            description = "모든 층의 기록 수, 가장 많이 기록한 가구, 가장 많이 사용한 태그 최대 3개를 반환합니다.")
    @GetMapping("/calendar/summary")
    public ResponseEntity<ItemCalendarSummaryResponse> getCalendarSummary(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month
    ) {
        return ResponseEntity.ok(itemService.getCalendarSummary(memberId(jwt), month));
    }

    @Operation(summary = "내 기록 전체 조회 (모든 층·모든 가구·모든 날짜, 20개씩. sort=LATEST|OLDEST, 다음 쪽은 마지막 id를 cursor로)")
    @GetMapping("/all")
    public ResponseEntity<List<ItemResponse>> getAll(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "LATEST") ItemSort sort,
            @RequestParam(required = false) Long cursor
    ) {
        return ResponseEntity.ok(itemService.getAll(memberId(jwt), sort, cursor));
    }

    @Operation(summary = "가구별 피드 (내 기록 20개씩. sort=LATEST|OLDEST, 다음 쪽은 마지막 id를 cursor로)",
            description = "floorNumber를 생략하면 1층을 조회합니다. 박스 외에는 해당 층에 켜진 가구만 조회할 수 있습니다.")
    @GetMapping("/feed")
    public ResponseEntity<List<ItemResponse>> getFeed(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam Long furnitureTypeId,
            @RequestParam(defaultValue = "1") int floorNumber,
            @RequestParam(defaultValue = "LATEST") ItemSort sort,
            @RequestParam(required = false) Long cursor
    ) {
        return ResponseEntity.ok(itemService.getFeed(memberId(jwt), furnitureTypeId, floorNumber, sort, cursor));
    }

    @Operation(summary = "기록 상세 조회 (본인 기록)",
            description = "analysisId는 이 기록 사진의 완료된 AI 분석 번호로 "
                    + "POST /api/v1/images/analysis/{analysisId}/reports에 쓴다. 사진 또는 분석이 없으면 null")
    @GetMapping("/{itemId}")
    public ResponseEntity<ItemResponse> getDetail(@AuthenticationPrincipal Jwt jwt, @PathVariable Long itemId) {
        return ResponseEntity.ok(itemService.getDetail(memberId(jwt), itemId));
    }

    @Operation(summary = "기록 추천 (저장 안 함, 회원당 하루 10회)",
            description = "냉장고: 비슷한 음식 name·imageUrl / 책장: 책 title·authors·thumbnail·url / 거울: 쇼핑 검색어 query(링크는 앱이 만든다) / "
                    + "TV: 비슷한 작품 title·imageUrl(포스터, 사진으로 기록한 것만) / 화장대: 화장품 name·imageUrl. "
                    + "상자와 링크만 기록한 TV는 400 ITEM_RECOMMENDATION_UNSUPPORTED. "
                    + "AI 사진 분석 동의가 없으면 403 AI_CONSENT_REQUIRED")
    @PostMapping("/{itemId}/recommendations")
    public ResponseEntity<List<RecommendationResponse>> recommend(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long itemId
    ) {
        return ResponseEntity.ok(itemRecommendationService.recommend(memberId(jwt), itemId));
    }

    @Operation(summary = "기록 수정 (메모·공개 여부·TV 추가 링크)",
            description = "추가 링크에는 유튜브 영상만 넣을 수 있다. 생략하거나 null인 값은 유지한다. "
                    + "빈 문자열은 메모를 지운다. "
                    + "추가 링크 배열을 보내면 그 순서대로 전체를 교체하고, 빈 배열은 추가 링크를 모두 지운다. "
                    + "대표 링크는 기록을 생성할 때 설정한다.")
    @PatchMapping("/{itemId}")
    public ResponseEntity<ItemResponse> update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long itemId,
            @Valid @RequestBody ItemUpdateRequest request
    ) {
        return ResponseEntity.ok(itemService.update(memberId(jwt), itemId, request));
    }

    @Operation(summary = "기록 삭제 (사진 기록은 S3 원본도 삭제)")
    @DeleteMapping("/{itemId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long itemId) {
        itemService.delete(memberId(jwt), itemId);
        return ResponseEntity.noContent().build();
    }

    private Long memberId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
