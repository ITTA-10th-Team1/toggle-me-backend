package com.itta.toggleme.item.service;

import com.itta.toggleme.global.validation.DisallowedWordFilter;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.image.service.ImageCleanupService;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.client.YouTubeDataClient;
import com.itta.toggleme.item.domain.ExtraLink;
import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemSort;
import com.itta.toggleme.item.domain.ItemTag;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.item.domain.YouTubeLink;
import com.itta.toggleme.item.dto.ExtraLinkRequest;
import com.itta.toggleme.item.dto.ItemCalendarDayResponse;
import com.itta.toggleme.item.dto.ItemCalendarSummaryResponse;
import com.itta.toggleme.item.dto.ItemCreateRequest;
import com.itta.toggleme.item.dto.ItemResponse;
import com.itta.toggleme.item.dto.ItemUpdateRequest;
import com.itta.toggleme.item.exception.ItemDailyLimitExceededException;
import com.itta.toggleme.item.exception.ItemFurnitureNotSelectedException;
import com.itta.toggleme.item.exception.ItemImageInvalidException;
import com.itta.toggleme.item.exception.ItemLinkAgeRestrictedException;
import com.itta.toggleme.item.exception.ItemLinkInvalidException;
import com.itta.toggleme.item.exception.ItemLinkNotAllowedException;
import com.itta.toggleme.item.exception.ItemMediaInvalidException;
import com.itta.toggleme.item.exception.ItemNotFoundException;
import com.itta.toggleme.item.exception.ItemTagInvalidException;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.item.repository.ItemTagRepository;
import com.itta.toggleme.item.repository.TasteTagCount;
import com.itta.toggleme.item.service.handler.ItemRecordHandler;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.domain.RoomStatus;
import com.itta.toggleme.room.exception.FurnitureTypeNotFoundException;
import com.itta.toggleme.room.exception.RoomNotFoundException;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.repository.RoomFloorRepository;
import com.itta.toggleme.room.repository.RoomFurnitureRepository;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

// 모든 가구의 아이템 등록·조회·수정·삭제가 거치는 곳. 가구별 규칙은 ItemRecordHandler로 분기한다
@Service
@Transactional(readOnly = true)
public class ItemService {

    // 앱 사용자 기준 날짜. 해외 사용자를 받게 되면 기기 시간대를 함께 받는다
    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");
    private static final int MAX_TAG_LENGTH = 20;
    private static final int ROOM_ITEMS_PAGE_SIZE = 20;
    private static final int FIRST_FLOOR_NUMBER = 1;

    private final ItemRepository itemRepository;
    private final ItemTagRepository itemTagRepository;
    private final MemberRepository memberRepository;
    private final FurnitureTypeRepository furnitureTypeRepository;
    private final RoomFloorRepository roomFloorRepository;
    private final RoomFurnitureRepository roomFurnitureRepository;
    private final ImageService imageService;
    private final ImageCleanupService imageCleanupService;
    private final ImageAnalysisRepository imageAnalysisRepository;
    private final ConsentService consentService;
    private final YouTubeDataClient youTubeDataClient;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;
    private final TransactionTemplate outsideTransaction;
    private final DisallowedWordFilter disallowedWordFilter;
    private final Map<String, ItemRecordHandler> handlers;

    public ItemService(
            ItemRepository itemRepository,
            ItemTagRepository itemTagRepository,
            MemberRepository memberRepository,
            FurnitureTypeRepository furnitureTypeRepository,
            RoomFloorRepository roomFloorRepository,
            RoomFurnitureRepository roomFurnitureRepository,
            ImageService imageService,
            ImageCleanupService imageCleanupService,
            ImageAnalysisRepository imageAnalysisRepository,
            ConsentService consentService,
            YouTubeDataClient youTubeDataClient,
            PlatformTransactionManager transactionManager,
            DisallowedWordFilter disallowedWordFilter,
            List<ItemRecordHandler> handlers
    ) {
        this.itemRepository = itemRepository;
        this.itemTagRepository = itemTagRepository;
        this.memberRepository = memberRepository;
        this.furnitureTypeRepository = furnitureTypeRepository;
        this.roomFloorRepository = roomFloorRepository;
        this.roomFurnitureRepository = roomFurnitureRepository;
        this.imageService = imageService;
        this.imageCleanupService = imageCleanupService;
        this.imageAnalysisRepository = imageAnalysisRepository;
        this.consentService = consentService;
        this.youTubeDataClient = youTubeDataClient;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
        this.outsideTransaction = new TransactionTemplate(transactionManager);
        this.outsideTransaction.setPropagationBehavior(TransactionTemplate.PROPAGATION_NOT_SUPPORTED);
        this.disallowedWordFilter = disallowedWordFilter;
        // 같은 가구 code의 핸들러가 둘이면 기동할 때 실패한다
        this.handlers = handlers.stream()
                .collect(Collectors.toMap(ItemRecordHandler::furnitureCode, Function.identity()));
    }

    // 내 기록 전체, 20개씩. 다음 쪽은 받은 마지막 id를 cursor로 보낸다. 등록일은 항상 올린 날이라 id 순서가 날짜 순서다
    public List<ItemResponse> getAll(Long memberId, ItemSort sort, Long cursor) {
        Limit limit = Limit.of(ROOM_ITEMS_PAGE_SIZE);
        return toResponses(sort == ItemSort.OLDEST
                ? itemRepository.findMyItemsOldest(memberId, cursor, limit)
                : itemRepository.findMyItemsLatest(memberId, cursor, limit));
    }

    // 공유 방에서 가구를 눌렀을 때 1층 기록만 보여준다. 1층에서 꺼진 가구는 404. 주인이 아니면 공개 기록만
    public List<ItemResponse> getRoomItems(Long ownerId, boolean includePrivate, Long furnitureTypeId, Long before) {
        requireActiveFurniture(ownerId, furnitureTypeId, FIRST_FLOOR_NUMBER);
        return toResponses(itemRepository.findRoomItems(
                ownerId, furnitureTypeId, FIRST_FLOOR_NUMBER, includePrivate, before, Limit.of(ROOM_ITEMS_PAGE_SIZE)));
    }

    // 내 가구별 피드(비공개 포함, 20개씩). 칸 배치는 프론트가 계산하고 서버는 목록만 준다.
    // 조회하는 층에서 꺼진 가구는 404(방 조회와 같은 규칙)
    public List<ItemResponse> getFeed(Long memberId, Long furnitureTypeId, int floorNumber, ItemSort sort, Long cursor) {
        requireActiveFurniture(memberId, furnitureTypeId, floorNumber);
        Limit limit = Limit.of(ROOM_ITEMS_PAGE_SIZE);
        return toResponses(sort == ItemSort.OLDEST
                ? itemRepository.findMyItemsByFurnitureOldest(memberId, furnitureTypeId, floorNumber, cursor, limit)
                : itemRepository.findRoomItems(memberId, furnitureTypeId, floorNumber, true, cursor, limit));
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public ItemResponse create(Long memberId, ItemCreateRequest request) {
        String imageKey = request.imageKey();
        String linkUrl = StringUtils.hasText(request.linkUrl()) ? request.linkUrl() : null;
        List<ExtraLinkRequest> extraLinkRequests = request.extraLinks() == null ? List.of() : request.extraLinks();
        if (imageKey == null || imageKey.isBlank()) {
            throw new ItemMediaInvalidException();
        }
        disallowedWordFilter.validate(request.memo());
        List<String> tagNames = normalizeTags(request.tags());
        if (!memberRepository.existsById(memberId)) {
            throw new MemberNotFoundException();
        }
        // 동의하지 않은 회원의 요청으로 외부를 호출하지 않게 먼저 본다. 저장 직전 잠금 뒤에 한 번 더 확인한다
        consentService.requireRequired(memberId);
        int floorNumber = request.floorNumber() == null ? FIRST_FLOOR_NUMBER : request.floorNumber();
        requireRecordableFurniture(memberId, request.furnitureTypeId(), floorNumber,
                linkUrl != null || !extraLinkRequests.isEmpty(), LocalDate.now(SERVICE_ZONE));
        requireUnusedImage(imageKey);
        YouTubeLink link = linkUrl == null ? null : YouTubeLink.parse(linkUrl);
        List<ExtraLink> extraLinks = parseExtraLinks(extraLinkRequests);

        // 외부 응답을 기다리는 동안 DB 트랜잭션과 회원 행 잠금을 잡지 않는다.
        RecordMedia media = outsideTransaction.execute(status -> {
            if (!imageService.isUploadedBy(memberId, imageKey)) {
                throw new ItemImageInvalidException();
            }
            requireAllowedLinks(videoIds(link == null ? null : link.url(), extraLinks));
            return new RecordMedia(link, extraLinks, imageService.createViewUrl(imageKey));
        });
        Item item = writeTransaction.execute(status -> record(memberId, request, floorNumber, media, tagNames));
        return ItemResponse.from(item, media.imageUrl(), tagNames);
    }

    private Item record(
            Long memberId, ItemCreateRequest request, int floorNumber, RecordMedia media, List<String> tagNames
    ) {
        // 외부 호출 중 조건이 바뀌었을 수 있으므로 회원 행을 잠그고 다시 확인한다.
        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
        consentService.requireRequired(memberId);
        LocalDate recordedOn = LocalDate.now(SERVICE_ZONE);
        FurnitureType furnitureType = requireRecordableFurniture(
                memberId, request.furnitureTypeId(), floorNumber,
                media.link() != null || !media.extraLinks().isEmpty(), recordedOn);
        ItemRecordHandler handler = handlers.get(furnitureType.getCode());
        if (handler != null) {
            handler.validate(memberId, furnitureType, request);
        }
        String imageKey = request.imageKey();
        if (imageKey.equals(member.getProfileObjectKey())) {
            throw new ItemImageInvalidException();
        }
        requireUnusedImage(imageKey);
        // ponytail: S3 확인 뒤 옛 프로필 키가 삭제될 수 있다. 필요하면 정리 예정 키를 DB에 표시해 재사용을 막는다.

        // 방 태그와 취향 분석은 공개 기록만 집계하므로 기본값은 공개다.
        ItemVisibility visibility = request.visibility() == null ? ItemVisibility.PUBLIC : request.visibility();
        Item item = Item.record(member, furnitureType, recordedOn, imageKey, request.memo(), visibility);
        item.recordOnFloor(floorNumber);
        if (media.link() != null) {
            item.attachYouTubeLink(media.link(), null);
        }
        item.replaceExtraLinks(media.extraLinks());
        item = itemRepository.save(item);
        for (int position = 0; position < tagNames.size(); position++) {
            itemTagRepository.save(ItemTag.of(item, tagNames.get(position), position));
        }
        return item;
    }

    private FurnitureType requireRecordableFurniture(
            Long memberId, Long furnitureTypeId, int floorNumber, boolean hasLink, LocalDate recordedOn
    ) {
        if (floorNumber != FIRST_FLOOR_NUMBER
                && !roomFloorRepository.existsByRoomOwnerIdAndRoomStatusAndFloorNumber(
                        memberId, RoomStatus.ACTIVE, floorNumber)) {
            throw new RoomNotFoundException();
        }
        FurnitureType furnitureType = furnitureTypeRepository.findById(furnitureTypeId)
                .orElseThrow(FurnitureTypeNotFoundException::new);
        requireLinkAllowedForFurniture(hasLink, furnitureType);
        requireFurnitureSelected(memberId, furnitureType, floorNumber);
        requireWithinDailyLimit(memberId, furnitureType, recordedOn);
        return furnitureType;
    }

    private void requireUnusedImage(String imageKey) {
        if (imageKey != null && itemRepository.existsByImageKey(imageKey)) {
            throw new ItemImageInvalidException();
        }
    }

    private void requireLinkAllowedForFurniture(boolean hasLinks, FurnitureType furnitureType) {
        if (hasLinks && !FurnitureType.TV_CODE.equals(furnitureType.getCode())) {
            throw new ItemLinkNotAllowedException();
        }
    }

    private List<ExtraLink> parseExtraLinks(List<ExtraLinkRequest> requests) {
        List<ExtraLink> links = new ArrayList<>(requests.size());
        for (ExtraLinkRequest request : requests) {
            if (request == null) {
                throw new ItemLinkInvalidException();
            }
            ExtraLink link = new ExtraLink(YouTubeLink.parse(request.url()).url(), request.memo());
            disallowedWordFilter.validate(link.memo());
            links.add(link);
        }
        return links;
    }

    private List<String> videoIds(String linkUrl, List<ExtraLink> extraLinks) {
        return Stream.concat(Stream.ofNullable(linkUrl), extraLinks.stream().map(ExtraLink::url))
                .map(url -> YouTubeLink.parse(url).videoId())
                .distinct()
                .toList();
    }

    // Data API로 연령 제한 여부를 확인한다. YouTube API 정책(III.E.4)상 영상 제목은 DB에 저장하지 않는다.
    // Data API를 쓸 수 없으면 판단할 수 없으므로 통과시킨다.
    private void requireAllowedLinks(List<String> videoIds) {
        if (!videoIds.isEmpty() && youTubeDataClient.hasAgeRestrictedVideo(videoIds)) {
            throw new ItemLinkAgeRestrictedException();
        }
    }

    private record RecordMedia(YouTubeLink link, List<ExtraLink> extraLinks, String imageUrl) {
    }

    // 그날 기록한 아이템. 가구가 방에 켜져 있는지는 보지 않는다(방에서 뺀 뒤에도 기록은 볼 수 있다)
    public List<ItemResponse> getByDate(Long memberId, Long furnitureTypeId, Integer floorNumber, LocalDate date) {
        requireFurnitureType(furnitureTypeId);
        List<Item> items = itemRepository.findOwnerItemsByDate(
                memberId, furnitureTypeId, recordFilterFloorNumber(furnitureTypeId, floorNumber), date);
        return toResponses(items);
    }

    public List<ItemCalendarDayResponse> getCalendar(
            Long memberId, Long furnitureTypeId, Integer floorNumber, YearMonth month
    ) {
        requireFurnitureType(furnitureTypeId);
        List<Item> items = itemRepository.findOwnerItemsByDateRange(
                memberId, furnitureTypeId, recordFilterFloorNumber(furnitureTypeId, floorNumber),
                month.atDay(1), month.atEndOfMonth());
        Map<LocalDate, List<Item>> itemsByDate = new LinkedHashMap<>();
        for (Item item : items) {
            itemsByDate.computeIfAbsent(item.getRecordedOn(), date -> new ArrayList<>()).add(item);
        }
        return itemsByDate.entrySet().stream()
                .map(entry -> new ItemCalendarDayResponse(
                        entry.getKey(),
                        entry.getValue().size(),
                        resolveImageUrl(entry.getValue().getFirst())
                ))
                .toList();
    }

    public ItemCalendarSummaryResponse getCalendarSummary(Long memberId, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<ItemRepository.CalendarFurnitureCount> furnitureCounts =
                itemRepository.countOwnerItemsByFurniture(memberId, from, to);
        if (furnitureCounts.isEmpty()) {
            return new ItemCalendarSummaryResponse(0, null, List.of());
        }

        long itemCount = furnitureCounts.stream().mapToLong(ItemRepository.CalendarFurnitureCount::getItemCount).sum();
        ItemRepository.CalendarFurnitureCount first = furnitureCounts.getFirst();
        ItemCalendarSummaryResponse.TopFurniture topFurniture =
                new ItemCalendarSummaryResponse.TopFurniture(first.getFurnitureTypeId(), first.getName());
        List<String> topTags = itemTagRepository.findTasteTagCounts(memberId, null, from, to, Pageable.ofSize(3))
                .stream().map(TasteTagCount::name).toList();
        return new ItemCalendarSummaryResponse(itemCount, topFurniture, topTags);
    }

    public ItemResponse getDetail(Long memberId, Long itemId) {
        Item item = findMyItem(memberId, itemId);
        return toResponses(List.of(item)).getFirst().withAnalysisId(findAnalysisId(memberId, item));
    }

    // 기록 사진에 대한 AI 분석 번호. 앱이 AI 추천 결과를 신고할 때 쓴다. 사진 또는 분석이 없으면 null
    private Long findAnalysisId(Long memberId, Item item) {
        if (item.getImageKey() == null) {
            return null;
        }
        return imageAnalysisRepository.findCompletedIdsForItem(
                        memberId, item.getImageKey(), item.getFurnitureType().getId(), Limit.of(1))
                .stream().findFirst().orElse(null);
    }

    // AI 추천용으로 본인 기록의 가구와 태그만 읽는다(트랜잭션은 여기서 끝난다)
    public ItemRecommendationSource getRecommendationSource(Long memberId, Long itemId) {
        Item item = findMyItem(memberId, itemId);
        List<String> tags = itemTagRepository.findAllByItemIdOrderByPosition(item.getId()).stream()
                .map(ItemTag::getName)
                .toList();
        return new ItemRecommendationSource(item.getFurnitureType().getCode(), tags, item.getImageKey() == null);
    }

    // 등록일·사진·카테고리·태그는 바꾸지 않는다
    @Transactional(propagation = Propagation.SUPPORTS)
    public ItemResponse update(Long memberId, Long itemId, ItemUpdateRequest request) {
        if (request.extraLinks() == null) {
            return writeTransaction.execute(status -> updateLocked(memberId, itemId, request, null));
        }

        // 조회를 마치고 연령 제한을 확인한 뒤에 행을 잠근다.
        return outsideTransaction.execute(status -> {
            Item current = readTransaction.execute(readStatus -> {
                Item item = findMyItem(memberId, itemId);
                disallowedWordFilter.validate(request.memo());
                requireLinkAllowedForFurniture(!request.extraLinks().isEmpty(), item.getFurnitureType());
                return item;
            });

            List<ExtraLink> links = parseExtraLinks(request.extraLinks());
            List<String> requestedIds = videoIds(null, links);
            if (!requestedIds.isEmpty()) {
                List<String> existingIds = videoIds(current.getLinkUrl(), current.getExtraLinks());
                List<String> newIds = requestedIds.stream()
                        .filter(id -> !existingIds.contains(id))
                        .toList();
                requireAllowedLinks(newIds);
            }
            return writeTransaction.execute(writeStatus -> updateLocked(memberId, itemId, request, links));
        });
    }

    private ItemResponse updateLocked(Long memberId, Long itemId, ItemUpdateRequest request, List<ExtraLink> links) {
        Item item = itemRepository.findByIdForUpdate(itemId)
                .filter(found -> found.getMember().getId().equals(memberId) && !found.isQuarantined())
                .orElseThrow(ItemNotFoundException::new);
        if (links == null) {
            disallowedWordFilter.validate(request.memo());
        } else {
            item.replaceExtraLinks(links);
        }
        item.update(request.memo(), request.visibility());
        return toResponses(List.of(item)).getFirst();
    }

    @Transactional
    public void delete(Long memberId, Long itemId) {
        Item item = findMyItem(memberId, itemId);
        itemRepository.delete(item);
        imageCleanupService.deleteIfUnusedAfterCommit(memberId, item.getImageKey());
    }

    // 방에 켜진 가구에 기록한다. 박스를 방에 둘 때 이 예외를 지운다
    private void requireFurnitureSelected(Long memberId, FurnitureType furnitureType, int floorNumber) {
        if (FurnitureType.BOX_CODE.equals(furnitureType.getCode())) {
            return;
        }
        if (!roomFurnitureRepository.existsActiveByOwnerIdAndFloorNumberAndFurnitureTypeId(
                memberId, RoomStatus.ACTIVE, floorNumber, furnitureType.getId())) {
            ItemRecordHandler handler = handlers.get(furnitureType.getCode());
            throw handler == null ? new ItemFurnitureNotSelectedException() : handler.furnitureNotSelected();
        }
    }

    // 가구별 하루 제한(ItemDailyLimit)
    private void requireWithinDailyLimit(Long memberId, FurnitureType furnitureType, LocalDate recordedOn) {
        ItemDailyLimit.of(furnitureType.getCode()).ifPresent(limit -> {
            if (itemRepository.countByMemberIdAndFurnitureTypeIdAndRecordedOn(
                    memberId, furnitureType.getId(), recordedOn) >= limit) {
                throw new ItemDailyLimitExceededException();
            }
        });
    }

    private Item findMyItem(Long memberId, Long itemId) {
        return itemRepository.findByIdAndMemberId(itemId, memberId)
                .filter(item -> !item.isQuarantined())
                .orElseThrow(ItemNotFoundException::new);
    }

    private void requireActiveFurniture(Long ownerId, Long furnitureTypeId, int floorNumber) {
        if (roomFurnitureRepository.existsActiveByOwnerIdAndFloorNumberAndFurnitureTypeId(
                ownerId, RoomStatus.ACTIVE, floorNumber, furnitureTypeId)) {
            return;
        }
        // 박스를 방에 둘 때 이 예외를 지운다
        boolean isBox = furnitureTypeRepository.findByCode(FurnitureType.BOX_CODE)
                .filter(type -> type.getId().equals(furnitureTypeId))
                .isPresent();
        if (!isBox) {
            throw new FurnitureTypeNotFoundException();
        }
    }

    private Integer recordFilterFloorNumber(Long furnitureTypeId, Integer floorNumber) {
        if (floorNumber == null && furnitureTypeId != null) {
            return FIRST_FLOOR_NUMBER;
        }
        return floorNumber;
    }

    private void requireFurnitureType(Long furnitureTypeId) {
        if (furnitureTypeId != null && !furnitureTypeRepository.existsById(furnitureTypeId)) {
            throw new FurnitureTypeNotFoundException();
        }
    }

    public String resolveImageUrl(Item item) {
        String imageKey = item.getImageKey();
        return imageKey == null ? item.getLinkThumbnailUrl() : imageService.createViewUrl(imageKey);
    }

    // 태그는 한 번에 모아 조회한다
    private List<ItemResponse> toResponses(List<Item> items) {
        Map<Long, List<String>> tagsByItemId = itemTagRepository
                .findAllByItemIdInOrderByPosition(items.stream().map(Item::getId).toList()).stream()
                .collect(Collectors.groupingBy(tag -> tag.getItem().getId(),
                        Collectors.mapping(ItemTag::getName, Collectors.toList())));
        return items.stream()
                .map(item -> ItemResponse.from(item, resolveImageUrl(item),
                        tagsByItemId.getOrDefault(item.getId(), List.of())))
                .toList();
    }

    // '#'와 앞뒤 공백을 떼고 소문자로 바꾼 뒤 같은 태그는 하나만 남긴다. 같은 태그가 같은 값으로 저장돼야 방 태그 집계가 맞는다
    private List<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return List.of();
        }
        return tags.stream()
                .map(tag -> {
                    String name = tag == null ? "" : tag.strip().replaceFirst("^#+", "").strip().toLowerCase(Locale.ROOT);
                    if (name.isEmpty() || name.length() > MAX_TAG_LENGTH) {
                        throw new ItemTagInvalidException();
                    }
                    disallowedWordFilter.validate(name);
                    return name;
                })
                .distinct()
                .toList();
    }
}
