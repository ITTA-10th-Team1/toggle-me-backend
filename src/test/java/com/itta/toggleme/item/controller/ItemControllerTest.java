package com.itta.toggleme.item.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisResult;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.item.client.NaverImageClient;
import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemHiddenReason;
import com.itta.toggleme.item.domain.ItemTag;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.item.repository.ItemTagRepository;
import com.itta.toggleme.item.service.FoodRecommender;
import jakarta.persistence.EntityManager;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.member.ConsentFixtures;
import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.room.domain.CatalogStatus;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.domain.FurnitureVariant;
import com.itta.toggleme.room.domain.Placement;
import com.itta.toggleme.room.domain.RoomFurniture;
import com.itta.toggleme.room.domain.RoomFloor;
import com.itta.toggleme.room.domain.RoomFurniture;
import com.itta.toggleme.room.domain.RoomStyle;
import com.itta.toggleme.room.domain.RoomStyleType;
import com.itta.toggleme.room.domain.RoomVisibility;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.repository.FurnitureVariantRepository;
import com.itta.toggleme.room.repository.RoomFloorRepository;
import com.itta.toggleme.room.repository.RoomFurnitureRepository;
import com.itta.toggleme.room.repository.RoomStyleRepository;
import com.itta.toggleme.room.service.RoomService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ItemControllerTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ConsentService consentService;

    @Autowired
    private RoomStyleRepository roomStyleRepository;

    @Autowired
    private FurnitureTypeRepository furnitureTypeRepository;

    @Autowired
    private FurnitureVariantRepository furnitureVariantRepository;

    @Autowired
    private RoomService roomService;

    @Autowired
    private RoomFloorRepository roomFloorRepository;

    @Autowired
    private RoomFurnitureRepository roomFurnitureRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private ImageAnalysisRepository imageAnalysisRepository;

    @Autowired
    private ItemTagRepository itemTagRepository;

    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private ImageService imageService;

    @MockitoBean
    private FoodRecommender foodRecommender;

    @MockitoBean
    private NaverImageClient naverImageClient;

    private Long fridgeTypeId;
    private Long fridgeVariantId;
    private List<Long> placedTypeIds;
    private List<Long> placedVariantIds;
    private Long notPlacedTypeId;

    @BeforeEach
    void setUp() {
        roomStyleRepository.save(RoomStyle.create(RoomStyleType.WALL, "기본 벽", "room/wall/default.glb"));
        roomStyleRepository.save(RoomStyle.create(RoomStyleType.FLOOR, "기본 바닥", "room/floor/default.glb"));
        saveCatalog();
        given(imageService.isUploadedBy(anyLong(), anyString())).willReturn(true);
        given(imageService.createViewUrl(anyString())).willAnswer(call -> "https://view/" + call.getArgument(0));
    }

    @Test
    void 방에_둔_가구에_아이템을_기록한다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);

        create(member, key, placedTypeIds.get(1), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.furnitureTypeId").value(placedTypeIds.get(1)))
                .andExpect(jsonPath("$.floorNumber").value(1))
                .andExpect(jsonPath("$.recordedOn").value(TODAY.toString()))
                .andExpect(jsonPath("$.imageUrl").value("https://view/" + key))
                .andExpect(jsonPath("$.visibility").value("PUBLIC"));
    }

    @Test
    void 기록은_가구를_켜_둔_층에만_저장하고_수정으로_층을_바꾸지_않는다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long firstFloorTypeId = placedTypeIds.get(1);
        Long secondFloorTypeId = notPlacedTypeId;
        placeOnSecondFloor(member, secondFloorTypeId);

        createOnFloor(member, firstFloorTypeId, 3)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
        createOnFloor(member, firstFloorTypeId, 2)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ITEM_FURNITURE_NOT_SELECTED"));
        create(member, imageKey(member), secondFloorTypeId, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ITEM_FURNITURE_NOT_SELECTED"));

        String body = createOnFloor(member, secondFloorTypeId, 2)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.floorNumber").value(2))
                .andReturn().getResponse().getContentAsString();
        long itemId = ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.id")).longValue();
        entityManager.flush();
        entityManager.clear();
        assertThat(itemRepository.findById(itemId).orElseThrow().getFloorNumber()).isEqualTo(2);

        update(member, itemId, "{\"floorNumber\":1,\"memo\":\"수정\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value("수정"))
                .andExpect(jsonPath("$.floorNumber").value(2));
        mockMvc.perform(get("/api/v1/items/{id}", itemId).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.floorNumber").value(2));

        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", secondFloorTypeId.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FURNITURE_TYPE_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", firstFloorTypeId.toString()).param("floorNumber", "2"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FURNITURE_TYPE_NOT_FOUND"));
    }

    @Test
    void 사진_보기_URL을_발급하지_못하면_기록하지_않는다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);
        given(imageService.createViewUrl(key)).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            throw new IllegalStateException("보기 URL 발급 실패");
        });

        create(member, key, placedTypeIds.get(1), null).andExpect(status().isInternalServerError());

        assertThat(itemRepository.existsByImageKey(key)).isFalse();
    }

    @Test
    void 공개_여부를_생략하면_공개로_저장한다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);

        mockMvc.perform(post("/api/v1/items")
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageKey\":\"%s\",\"furnitureTypeId\":%d}".formatted(key, placedTypeIds.get(1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("PUBLIC"));

        entityManager.flush();
        entityManager.clear();
        assertThat(itemRepository.findOwnerItemsByDate(
                member.getId(), placedTypeIds.get(1), 1, TODAY))
                .singleElement().extracting(Item::getVisibility).isEqualTo(ItemVisibility.PUBLIC);
    }

    @Test
    void 방에_없는_가구에는_기록할_수_없다() throws Exception {
        Member member = saveMemberWithRoom(false);

        create(member, imageKey(member), notPlacedTypeId, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ITEM_FURNITURE_NOT_SELECTED"));
    }

    @Test
    void 없는_가구_종류는_404를_반환한다() throws Exception {
        Member member = saveMemberWithRoom(false);

        create(member, imageKey(member), Long.MAX_VALUE, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FURNITURE_TYPE_NOT_FOUND"));
    }

    @Test
    void 등록일은_오늘로_자동_기록하고_제한이_없는_가구는_하루_개수에_제한이_없다() throws Exception {
        Member member = saveMemberWithRoom(true);
        for (int i = 0; i < 11; i++) {
            create(member, imageKey(member), placedTypeIds.get(1), TODAY.minusDays(2))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.recordedOn").value(TODAY.toString()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"fridge", "vanity"})
    void 냉장고와_화장대는_하루_10장까지_기록할_수_있다(String code) throws Exception {
        FurnitureType type = furnitureTypeRepository.findByCode(code).orElseThrow();
        FurnitureVariant variant = furnitureVariantRepository
                .findFirstByFurnitureTypeIdAndStatusOrderById(type.getId(), CatalogStatus.ACTIVE)
                .orElseThrow();
        Member member = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러"));
        ConsentFixtures.agreeRequired(consentService, member.getId());
        roomService.createDefaultRoom(member, List.of(variant.getId()), RoomVisibility.SOCIAL_ON);

        for (int i = 0; i < 10; i++) {
            create(member, imageKey(member), type.getId(), null)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.recordedOn").value(TODAY.toString()));
        }

        create(member, imageKey(member), type.getId(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_DAILY_LIMIT_EXCEEDED"));
    }

    @Test
    void 냉장고_하루_10장_제한은_회원과_날짜별로_센다() throws Exception {
        Member member = saveMemberWithRoom(true);
        Member other = saveMemberWithRoom(true);
        // 어제 기록은 오늘 제한에 걸리지 않는다
        saveItem(member, TODAY.minusDays(1));

        create(member, imageKey(member), fridgeTypeId, null).andExpect(status().isCreated());
        create(other, imageKey(other), fridgeTypeId, null).andExpect(status().isCreated());
    }

    @Test
    void 냉장고_하루_10장_제한은_두_층의_기록을_합쳐_센다() throws Exception {
        Member member = saveMemberWithRoom(true);
        placeOnSecondFloor(member, fridgeTypeId);
        for (int i = 0; i < 5; i++) {
            saveItem(member, TODAY);
            saveItem(member, TODAY).recordOnFloor(2);
        }

        createOnFloor(member, fridgeTypeId, 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_DAILY_LIMIT_EXCEEDED"));
        create(member, imageKey(member), fridgeTypeId, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_DAILY_LIMIT_EXCEEDED"));
    }

    @Test
    void 업로드되지_않은_이미지나_이미_쓴_이미지는_기록할_수_없다() throws Exception {
        Member member = saveMemberWithRoom(true);
        String missingKey = imageKey(member);
        given(imageService.isUploadedBy(member.getId(), missingKey)).willReturn(false);
        create(member, missingKey, fridgeTypeId, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_IMAGE_INVALID"));

        String usedKey = imageKey(member);
        create(member, usedKey, placedTypeIds.get(1), null).andExpect(status().isCreated());
        create(member, usedKey, placedTypeIds.get(1), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_IMAGE_INVALID"));
    }

    @Test
    void 메모가_200자를_넘으면_400을_반환한다() throws Exception {
        Member member = saveMemberWithRoom(true);

        mockMvc.perform(post("/api/v1/items")
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"imageKey":"%s","furnitureTypeId":%d,"memo":"%s","visibility":"PUBLIC"}
                                """.formatted(imageKey(member), fridgeTypeId, "가".repeat(201))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 고른_태그는_샵과_공백을_떼고_중복을_빼서_순서대로_저장한다() throws Exception {
        Member member = saveMemberWithRoom(false);

        create(member, imageKey(member), placedTypeIds.get(1), null, "[\" #추리 \", \"외국소설\", \"#추리\"]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andExpect(jsonPath("$.tags[0]").value("추리"))
                .andExpect(jsonPath("$.tags[1]").value("외국소설"));
    }

    @Test
    void 대소문자만_다른_태그는_소문자_하나로_저장한다() throws Exception {
        Member member = saveMemberWithRoom(false);

        create(member, imageKey(member), placedTypeIds.get(1), null, "[\"Jazz\", \"jazz\", \" #JAZZ \"]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags.length()").value(1))
                .andExpect(jsonPath("$.tags[0]").value("jazz"));
    }

    @Test
    void 악센트만_다른_태그는_서로_다른_태그로_저장한다() throws Exception {
        Member member = saveMemberWithRoom(false);

        create(member, imageKey(member), placedTypeIds.get(1), null, "[\"café\", \"cafe\"]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags.length()").value(2));
    }

    @Test
    void 태그_없이도_기록할_수_있다() throws Exception {
        Member member = saveMemberWithRoom(false);

        create(member, imageKey(member), placedTypeIds.get(1), null, "[]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags.length()").value(0));
    }

    @Test
    void 태그가_3개를_넘거나_비었거나_20자를_넘으면_400을_반환한다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long typeId = placedTypeIds.get(1);

        create(member, imageKey(member), typeId, null, "[\"a\", \"b\", \"c\", \"d\"]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
        create(member, imageKey(member), typeId, null, "[\"#\"]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_TAG_INVALID"));
        create(member, imageKey(member), typeId, null, "[\"%s\"]".formatted("가".repeat(21)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_TAG_INVALID"));
    }

    @Test
    void 태그가_붙은_아이템을_지우면_태그도_지워진다() throws Exception {
        Member member = saveMemberWithRoom(true);
        String body = create(member, imageKey(member), fridgeTypeId, TODAY, "[\"야식\"]")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long itemId = Long.valueOf(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
        // 등록과 삭제는 실제로 다른 요청이다. 등록 때 영속성 컨텍스트에 남은 태그를 비운다
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();

        assertThat(itemTagRepository.findAllByItemIdOrderByPosition(itemId)).isEmpty();
    }

    @Test
    void 가구_종류가_없으면_400을_반환한다() throws Exception {
        Member member = saveMemberWithRoom(false);

        mockMvc.perform(post("/api/v1/items")
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageKey\":\"%s\",\"visibility\":\"PUBLIC\"}".formatted(imageKey(member))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 날짜별로_내_아이템만_태그와_함께_조회한다() throws Exception {
        Member me = saveMemberWithRoom(true);
        Member other = saveMemberWithRoom(true);
        LocalDate yesterday = TODAY.minusDays(1);
        Item first = saveItem(me, yesterday);
        saveItem(me, yesterday);
        saveItem(me, TODAY);
        saveItem(other, yesterday);
        saveItem(me, placedTypeIds.get(1), yesterday, ItemVisibility.PUBLIC);
        itemTagRepository.save(ItemTag.of(first, "a", 0));
        itemTagRepository.save(ItemTag.of(first, "b", 1));

        mockMvc.perform(get("/api/v1/items")
                        .header("Authorization", bearer(me))
                        .param("furnitureTypeId", fridgeTypeId.toString())
                        .param("date", yesterday.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].tags.length()").value(2))
                .andExpect(jsonPath("$[0].tags[0]").value("a"))
                .andExpect(jsonPath("$[1].tags.length()").value(0));
    }

    @Test
    void 가구_피드는_층을_생략하면_1층이고_두_정렬과_커서_모두_층을_구분한다() throws Exception {
        Member member = saveMemberWithRoom(true);
        placeOnSecondFloor(member, fridgeTypeId);
        Item firstFloorOldest = saveItem(member, TODAY);
        Item secondFloorOldest = saveItem(member, TODAY);
        secondFloorOldest.recordOnFloor(2);
        Item firstFloorLatest = saveItem(member, TODAY);
        Item secondFloorLatest = saveItem(member, TODAY);
        secondFloorLatest.recordOnFloor(2);

        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", fridgeTypeId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(firstFloorLatest.getId().intValue(),
                        firstFloorOldest.getId().intValue())))
                .andExpect(jsonPath("$[*].floorNumber", contains(1, 1)));
        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", fridgeTypeId.toString()).param("sort", "OLDEST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(firstFloorOldest.getId().intValue(),
                        firstFloorLatest.getId().intValue())));
        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", fridgeTypeId.toString()).param("floorNumber", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(secondFloorLatest.getId().intValue(),
                        secondFloorOldest.getId().intValue())))
                .andExpect(jsonPath("$[*].floorNumber", contains(2, 2)));
        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", fridgeTypeId.toString()).param("floorNumber", "2")
                        .param("sort", "OLDEST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(secondFloorOldest.getId().intValue(),
                        secondFloorLatest.getId().intValue())));
        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer(member))
                        .param("furnitureTypeId", fridgeTypeId.toString()).param("floorNumber", "2")
                        .param("sort", "OLDEST").param("cursor", secondFloorOldest.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(secondFloorLatest.getId().intValue())));
    }

    @Test
    void 하루_기록과_달력은_층별로_보고_무드캘린더와_월_요약은_모든_층을_센다() throws Exception {
        Member member = saveMemberWithRoom(true);
        LocalDate date = LocalDate.of(2024, 2, 15);
        saveItem(member, date);
        saveItem(member, date).recordOnFloor(2);
        saveItem(member, date).recordOnFloor(2);
        saveItem(member, placedTypeIds.get(1), date, ItemVisibility.PUBLIC).recordOnFloor(2);

        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer(member))
                        .param("date", "2024-02-15").param("furnitureTypeId", fridgeTypeId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].floorNumber", contains(1)));
        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer(member))
                        .param("date", "2024-02-15").param("furnitureTypeId", fridgeTypeId.toString())
                        .param("floorNumber", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].floorNumber", contains(2, 2)));
        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer(member)).param("date", "2024-02-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].floorNumber", contains(1, 2, 2, 2)));
        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer(member))
                        .param("date", "2024-02-15").param("floorNumber", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].floorNumber", contains(2, 2, 2)));

        mockMvc.perform(get("/api/v1/items/calendar").header("Authorization", bearer(member))
                        .param("month", "2024-02").param("furnitureTypeId", fridgeTypeId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].count", contains(1)));
        mockMvc.perform(get("/api/v1/items/calendar").header("Authorization", bearer(member))
                        .param("month", "2024-02").param("furnitureTypeId", fridgeTypeId.toString())
                        .param("floorNumber", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].count", contains(2)));
        calendar(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].count", contains(4)));
        mockMvc.perform(get("/api/v1/items/calendar").header("Authorization", bearer(member))
                        .param("month", "2024-02").param("floorNumber", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].count", contains(3)));
        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(4))
                .andExpect(jsonPath("$.topFurniture.furnitureTypeId").value(fridgeTypeId));
    }

    @Test
    void 내_기록_전체를_모든_가구와_날짜에서_최신순과_오래된_순으로_조회한다() throws Exception {
        Member me = saveMemberWithRoom(true);
        Member other = saveMemberWithRoom(true);
        FurnitureType otherType = furnitureTypeRepository.findById(placedTypeIds.get(1)).orElseThrow();
        Item oldest = saveItem(me, TODAY.minusDays(30));
        Item hidden = itemRepository.save(Item.record(me, otherType, TODAY.minusDays(1), imageKey(me), null,
                ItemVisibility.PRIVATE));
        Item latest = saveItem(me, TODAY);
        latest.recordOnFloor(2);
        saveItem(other, TODAY);

        mockMvc.perform(get("/api/v1/items/all").header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(latest.getId()))
                .andExpect(jsonPath("$[0].floorNumber").value(2))
                .andExpect(jsonPath("$[1].id").value(hidden.getId()))
                .andExpect(jsonPath("$[2].id").value(oldest.getId()));
        mockMvc.perform(get("/api/v1/items/all").header("Authorization", bearer(me)).param("sort", "OLDEST"))
                .andExpect(jsonPath("$[0].id").value(oldest.getId()))
                .andExpect(jsonPath("$[2].id").value(latest.getId()));
        mockMvc.perform(get("/api/v1/items/all").header("Authorization", bearer(me))
                        .param("cursor", hidden.getId().toString()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(oldest.getId()));
        mockMvc.perform(get("/api/v1/items/all").header("Authorization", bearer(me))
                        .param("sort", "OLDEST").param("cursor", hidden.getId().toString()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(latest.getId()));
    }

    @Test
    void 내_기록_전체_조회의_정렬값이_잘못되면_400을_반환한다() throws Exception {
        Member me = saveMemberWithRoom(true);
        mockMvc.perform(get("/api/v1/items/all").header("Authorization", bearer(me)).param("sort", "RANDOM"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 없는_가구_종류로_조회하면_404를_반환한다() throws Exception {
        Member member = saveMemberWithRoom(false);

        mockMvc.perform(get("/api/v1/items")
                        .header("Authorization", bearer(member))
                        .param("furnitureTypeId", Long.MAX_VALUE + "")
                        .param("date", TODAY.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FURNITURE_TYPE_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/items/calendar")
                        .header("Authorization", bearer(member))
                        .param("furnitureTypeId", Long.toString(Long.MAX_VALUE))
                        .param("month", YearMonth.from(TODAY).toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FURNITURE_TYPE_NOT_FOUND"));
    }

    @Test
    void 달력은_사진이_있는_날짜만_개수와_첫_사진으로_내려준다() throws Exception {
        Member member = saveMemberWithRoom(true);
        LocalDate day = TODAY.withDayOfMonth(1);
        Item first = saveItem(member, day);
        saveItem(member, day);
        saveItem(member, placedTypeIds.get(1), day, ItemVisibility.PUBLIC);

        mockMvc.perform(get("/api/v1/items/calendar")
                        .header("Authorization", bearer(member))
                        .param("furnitureTypeId", fridgeTypeId.toString())
                        .param("month", YearMonth.from(day).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].date").value(day.toString()))
                .andExpect(jsonPath("$[0].count").value(2))
                .andExpect(jsonPath("$[0].thumbnailUrl").value("https://view/" + first.getImageKey()));
    }

    @Test
    void 가구를_지정하지_않으면_방에서_뺀_가구의_기록도_등록순으로_조회한다() throws Exception {
        Member member = saveMemberWithRoom(true);
        LocalDate date = LocalDate.of(2024, 2, 15);
        Long deskTypeId = placedTypeIds.get(1);
        Item first = saveItem(member, deskTypeId, date, ItemVisibility.PUBLIC);
        Item second = saveItem(member, date);
        Item third = saveItem(member, deskTypeId, date, ItemVisibility.PUBLIC);

        RoomFurniture desk = entityManager.createQuery("""
                        select furniture from RoomFurniture furniture
                        where furniture.floor.room.owner.id = :memberId
                          and furniture.variant.furnitureType.id = :furnitureTypeId
                        """, RoomFurniture.class)
                .setParameter("memberId", member.getId())
                .setParameter("furnitureTypeId", deskTypeId)
                .getSingleResult();
        desk.customize(desk.getVariant(), true);

        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer(member)).param("date", "2024-02-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(first.getId()))
                .andExpect(jsonPath("$[1].id").value(second.getId()))
                .andExpect(jsonPath("$[2].id").value(third.getId()));
        calendar(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].date").value("2024-02-15"))
                .andExpect(jsonPath("$[0].count").value(3))
                .andExpect(jsonPath("$[0].thumbnailUrl").value("https://view/" + first.getImageKey()));
        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(3))
                .andExpect(jsonPath("$.topFurniture.furnitureTypeId").value(deskTypeId));
    }

    @Test
    void 비공개와_일반_숨김은_본인에게_보이고_안전_격리와_남의_기록은_빠진다() throws Exception {
        Member member = saveMemberWithRoom(true);
        Member other = saveMemberWithRoom(true);
        LocalDate date = LocalDate.of(2024, 2, 15);
        Long quarantinedTypeId = placedTypeIds.get(1);
        Item childSafety = saveItem(member, quarantinedTypeId, date, ItemVisibility.PUBLIC);
        childSafety.hide(ItemHiddenReason.CHILD_SAFETY);
        Item adminChildSafety = saveItem(member, quarantinedTypeId, date, ItemVisibility.PUBLIC);
        adminChildSafety.hide(ItemHiddenReason.ADMIN_CHILD_SAFETY);
        Item otherItem = saveItem(other, quarantinedTypeId, date, ItemVisibility.PUBLIC);
        Item privateItem = saveItem(member, fridgeTypeId, date, ItemVisibility.PRIVATE);
        Item hiddenItem = saveItem(member, date);
        hiddenItem.hide(ItemHiddenReason.ADMIN);
        Item publicItem = saveItem(member, placedTypeIds.get(2), date, ItemVisibility.PUBLIC);
        itemTagRepository.save(ItemTag.of(childSafety, "격리", 0));
        itemTagRepository.save(ItemTag.of(adminChildSafety, "격리", 0));
        itemTagRepository.save(ItemTag.of(otherItem, "다른회원", 0));
        itemTagRepository.save(ItemTag.of(privateItem, "비공개", 0));
        itemTagRepository.save(ItemTag.of(hiddenItem, "숨김", 0));
        itemTagRepository.save(ItemTag.of(publicItem, "공개", 0));

        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer(member)).param("date", "2024-02-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(privateItem.getId()))
                .andExpect(jsonPath("$[1].id").value(hiddenItem.getId()))
                .andExpect(jsonPath("$[2].id").value(publicItem.getId()));
        calendar(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].count").value(3))
                .andExpect(jsonPath("$[0].thumbnailUrl").value("https://view/" + privateItem.getImageKey()));
        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(3))
                .andExpect(jsonPath("$.topFurniture.furnitureTypeId").value(fridgeTypeId))
                .andExpect(jsonPath("$.topTags", contains("공개", "비공개", "숨김")));
    }

    @Test
    void 월간_달력과_요약은_기록일로_그달의_첫날과_말일을_포함한다() throws Exception {
        Member member = saveMemberWithRoom(true);
        Item last = saveItem(member, LocalDate.of(2024, 2, 29));
        Item previous = saveItem(member, LocalDate.of(2024, 1, 31));
        Item next = saveItem(member, LocalDate.of(2024, 3, 1));
        Item first = saveItem(member, LocalDate.of(2024, 2, 1));
        itemTagRepository.save(ItemTag.of(previous, "전월", 0));
        itemTagRepository.save(ItemTag.of(next, "다음달", 0));
        itemTagRepository.save(ItemTag.of(first, "첫날", 0));
        itemTagRepository.save(ItemTag.of(last, "말일", 0));

        calendar(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].date").value("2024-02-01"))
                .andExpect(jsonPath("$[0].count").value(1))
                .andExpect(jsonPath("$[1].date").value("2024-02-29"))
                .andExpect(jsonPath("$[1].count").value(1));
        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.topTags", contains("말일", "첫날")));
    }

    @Test
    void 월간_요약은_가구_동점을_표시_순으로_풀고_태그를_빈도와_이름순으로_세_개까지_준다() throws Exception {
        Member member = saveMemberWithRoom(true);
        LocalDate date = LocalDate.of(2024, 2, 15);
        Long tvTypeId = furnitureTypeRepository.save(FurnitureType.create("summary-tv", "TV", 10)).getId();
        Long deskTypeId = furnitureTypeRepository.save(FurnitureType.create("summary-desk", "책상", 1)).getId();
        Item first = saveItem(member, tvTypeId, date, ItemVisibility.PUBLIC);
        Item second = saveItem(member, tvTypeId, date, ItemVisibility.PUBLIC);
        saveItem(member, deskTypeId, date, ItemVisibility.PUBLIC);
        saveItem(member, deskTypeId, date, ItemVisibility.PUBLIC);
        itemTagRepository.save(ItemTag.of(first, "재즈", 0));
        itemTagRepository.save(ItemTag.of(first, "카페", 1));
        itemTagRepository.save(ItemTag.of(first, "빈티지", 2));
        itemTagRepository.save(ItemTag.of(second, "재즈", 0));
        itemTagRepository.save(ItemTag.of(second, "라떼", 1));

        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(4))
                .andExpect(jsonPath("$.topFurniture.furnitureTypeId").value(deskTypeId))
                .andExpect(jsonPath("$.topFurniture.name").value("책상"))
                .andExpect(jsonPath("$.topTags", contains("재즈", "라떼", "빈티지")));
    }

    @Test
    void 월간_요약은_기록이_많은_가구를_고르고_같은_태그를_모든_가구에서_합쳐_센다() throws Exception {
        Member member = saveMemberWithRoom(true);
        LocalDate date = LocalDate.of(2024, 2, 15);
        Long tvTypeId = furnitureTypeRepository.save(FurnitureType.create("summary-tv", "TV", 10)).getId();
        Long deskTypeId = furnitureTypeRepository.save(FurnitureType.create("summary-desk", "책상", 1)).getId();
        List<Item> tvItems = List.of(
                saveItem(member, tvTypeId, date, ItemVisibility.PUBLIC),
                saveItem(member, tvTypeId, date, ItemVisibility.PUBLIC),
                saveItem(member, tvTypeId, date, ItemVisibility.PUBLIC));
        List<Item> deskItems = List.of(
                saveItem(member, deskTypeId, date, ItemVisibility.PUBLIC),
                saveItem(member, deskTypeId, date, ItemVisibility.PUBLIC));
        // TV만 세면 카페(3)가 재즈(2)보다 많고, 책상까지 합치면 재즈(4)가 더 많다
        tvItems.forEach(item -> itemTagRepository.save(ItemTag.of(item, "카페", 0)));
        tvItems.subList(0, 2).forEach(item -> itemTagRepository.save(ItemTag.of(item, "재즈", 1)));
        deskItems.forEach(item -> itemTagRepository.save(ItemTag.of(item, "재즈", 0)));

        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(5))
                .andExpect(jsonPath("$.topFurniture.furnitureTypeId").value(tvTypeId))
                .andExpect(jsonPath("$.topTags", contains("재즈", "카페")));
    }

    @Test
    void 월간_요약에서_표시_순서까지_같으면_ID가_작은_가구를_고른다() throws Exception {
        Member member = saveMemberWithRoom(true);
        Long firstTypeId = furnitureTypeRepository.save(
                FurnitureType.create("summary-first", "첫 가구", 1)).getId();
        Long secondTypeId = furnitureTypeRepository.save(
                FurnitureType.create("summary-second", "둘째 가구", 1)).getId();
        LocalDate date = LocalDate.of(2024, 2, 15);
        saveItem(member, secondTypeId, date, ItemVisibility.PUBLIC);
        saveItem(member, firstTypeId, date, ItemVisibility.PUBLIC);
        entityManager.createQuery("update FurnitureType set status = :status where id = :id")
                .setParameter("status", CatalogStatus.INACTIVE)
                .setParameter("id", firstTypeId)
                .executeUpdate();

        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.topFurniture.furnitureTypeId").value(firstTypeId))
                .andExpect(jsonPath("$.topFurniture.name").value("첫 가구"))
                .andExpect(jsonPath("$.topTags").isEmpty());
    }

    @Test
    void 빈_달은_빈_달력과_기록_수_0인_요약을_준다() throws Exception {
        Member member = saveMemberWithRoom(true);
        saveItem(member, LocalDate.of(2024, 1, 31));

        calendar(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
        calendarSummary(member, "2024-02")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemCount").value(0))
                .andExpect(jsonPath("$.topFurniture").value(nullValue()))
                .andExpect(jsonPath("$.topTags").isArray())
                .andExpect(jsonPath("$.topTags").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/items/calendar", "/api/v1/items/calendar/summary"})
    void 달력과_요약의_월은_필수이고_연도와_월_형식이어야_한다(String path) throws Exception {
        Member member = saveMemberWithRoom(true);

        mockMvc.perform(get(path).header("Authorization", bearer(member)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(path).header("Authorization", bearer(member)).param("month", "2024-2"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(path).header("Authorization", bearer(member)).param("month", "2024-13"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/items/calendar", "/api/v1/items/calendar/summary"})
    void 달력과_요약은_로그인이_필요하다(String path) throws Exception {
        mockMvc.perform(get(path).param("month", "2024-02"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions calendar(Member member, String month) throws Exception {
        return mockMvc.perform(get("/api/v1/items/calendar")
                .header("Authorization", bearer(member))
                .param("month", month));
    }

    private ResultActions calendarSummary(Member member, String month) throws Exception {
        return mockMvc.perform(get("/api/v1/items/calendar/summary")
                .header("Authorization", bearer(member))
                .param("month", month));
    }

    @Test
    void 메모와_공개_여부를_수정한다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));

        mockMvc.perform(patch("/api/v1/items/{itemId}", itemId)
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memo\":\"오늘 착장\",\"visibility\":\"PRIVATE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value("오늘 착장"))
                .andExpect(jsonPath("$.visibility").value("PRIVATE"));
    }

    @Test
    void 보내지_않은_값은_수정하지_않는다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));
        update(member, itemId, "{\"memo\":\"오늘 착장\",\"visibility\":\"PUBLIC\"}").andExpect(status().isOk());

        update(member, itemId, "{\"visibility\":\"PRIVATE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value("오늘 착장"))
                .andExpect(jsonPath("$.visibility").value("PRIVATE"));
        update(member, itemId, "{\"memo\":\"바꾼 메모\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value("바꾼 메모"))
                .andExpect(jsonPath("$.visibility").value("PRIVATE"));
    }

    @Test
    void 메모는_빈_문자열을_보내면_지운다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));
        update(member, itemId, "{\"memo\":\"오늘 착장\"}").andExpect(status().isOk());

        update(member, itemId, "{\"memo\":\"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value(nullValue()));
    }

    @Test
    void 내_아이템_한_건을_상세_조회한다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));

        mockMvc.perform(get("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.furnitureTypeId").value(placedTypeIds.get(1)));
    }

    @Test
    void 분석이_없는_기록의_상세는_analysisId가_null이다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));

        getDetail(member, itemId).andExpect(jsonPath("$.analysisId").value(nullValue()));
    }

    @Test
    void 기록_사진의_완료된_분석_번호를_상세에_내려준다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);
        Long itemId = createWithKey(member, key, placedTypeIds.get(1));
        Long analysisId = saveAnalysis(member, key, placedTypeIds.get(1), true);

        getDetail(member, itemId).andExpect(jsonPath("$.analysisId").value(analysisId));
    }

    @Test
    void 같은_가구로_분석한_것을_가구_없이_분석한_것보다_먼저_쓴다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);
        Long itemId = createWithKey(member, key, placedTypeIds.get(1));
        Long forFurniture = saveAnalysis(member, key, placedTypeIds.get(1), true);
        saveAnalysis(member, key, null, true);

        getDetail(member, itemId).andExpect(jsonPath("$.analysisId").value(forFurniture));
    }

    @Test
    void 같은_가구의_분석이_없으면_가구_없이_분석한_것을_쓰고_최근_것을_고른다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);
        Long itemId = createWithKey(member, key, placedTypeIds.get(1));
        saveAnalysis(member, key, null, true);
        Long latest = saveAnalysis(member, key, null, true);

        getDetail(member, itemId).andExpect(jsonPath("$.analysisId").value(latest));
    }

    @Test
    void 완료되지_않았거나_다른_가구로_분석한_것은_쓰지_않는다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);
        Long itemId = createWithKey(member, key, placedTypeIds.get(1));
        saveAnalysis(member, key, placedTypeIds.get(1), false);
        saveAnalysis(member, key, placedTypeIds.get(2), true);

        getDetail(member, itemId).andExpect(jsonPath("$.analysisId").value(nullValue()));
    }

    @Test
    void 기록을_저장한_응답에는_analysisId가_없다() throws Exception {
        Member member = saveMemberWithRoom(false);
        String key = imageKey(member);
        saveAnalysis(member, key, placedTypeIds.get(1), true);

        create(member, key, placedTypeIds.get(1), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.analysisId").value(nullValue()));
    }

    @Test
    void 수정으로_가구는_바꿀_수_없다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));

        // 예전 앱이 furnitureTypeId를 보내도 오류 없이 무시한다(사진·카테고리는 수정 불가로 결정)
        update(member, itemId, "{\"furnitureTypeId\":%d,\"memo\":\"메모\"}".formatted(placedTypeIds.get(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.furnitureTypeId").value(placedTypeIds.get(1)))
                .andExpect(jsonPath("$.memo").value("메모"));
    }

    @Test
    void 남의_아이템은_상세_조회할_수_없다() throws Exception {
        Member owner = saveMemberWithRoom(false);
        Member other = saveMemberWithRoom(false);
        Long itemId = createAndGetId(owner, placedTypeIds.get(1));

        mockMvc.perform(get("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"))
                .andExpect(jsonPath("$.imageUrl").doesNotExist());
    }

    @Test
    void 남의_아이템은_수정하거나_삭제할_수_없다() throws Exception {
        Member owner = saveMemberWithRoom(false);
        Member other = saveMemberWithRoom(false);
        Long itemId = createAndGetId(owner, placedTypeIds.get(1));

        mockMvc.perform(patch("/api/v1/items/{itemId}", itemId)
                        .header("Authorization", bearer(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memo\":null,\"visibility\":\"PRIVATE\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        mockMvc.perform(delete("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());
    }

    @Test
    void 아이템을_삭제하면_사진도_지운다() throws Exception {
        Member member = saveMemberWithRoom(false);
        Long itemId = createAndGetId(member, placedTypeIds.get(1));

        mockMvc.perform(delete("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(member)))
                .andExpect(status().isNotFound());
    }

    private ResultActions update(Member member, Long itemId, String body) throws Exception {
        return mockMvc.perform(patch("/api/v1/items/{itemId}", itemId)
                .header("Authorization", bearer(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    // 등록 API는 항상 오늘로 기록하므로 다른 날짜의 아이템은 직접 저장한다
    private Item saveItem(Member member, LocalDate recordedOn) {
        return saveItem(member, fridgeTypeId, recordedOn, ItemVisibility.PUBLIC);
    }

    private Item saveItem(Member member, Long furnitureTypeId, LocalDate recordedOn, ItemVisibility visibility) {
        FurnitureType furnitureType = furnitureTypeRepository.findById(furnitureTypeId).orElseThrow();
        return itemRepository.save(Item.record(member, furnitureType, recordedOn, imageKey(member), null, visibility));
    }

    private Long createAndGetId(Member member, Long typeId) throws Exception {
        String body = create(member, imageKey(member), typeId, TODAY, "[]")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.valueOf(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private ResultActions create(Member member, String key, Long furnitureTypeId, LocalDate recordedOn)
            throws Exception {
        return create(member, key, furnitureTypeId, recordedOn, "null");
    }

    private ResultActions create(Member member, String key, Long furnitureTypeId, LocalDate recordedOn,
            String tagsJson) throws Exception {
        String recordedOnJson = recordedOn == null ? "null" : "\"" + recordedOn + "\"";
        return mockMvc.perform(post("/api/v1/items")
                .header("Authorization", bearer(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"imageKey":"%s","furnitureTypeId":%d,"recordedOn":%s,"visibility":"PUBLIC","tags":%s}
                        """.formatted(key, furnitureTypeId, recordedOnJson, tagsJson)));
    }

    private ResultActions getDetail(Member member, Long itemId) throws Exception {
        return mockMvc.perform(get("/api/v1/items/{itemId}", itemId).header("Authorization", bearer(member)))
                .andExpect(status().isOk());
    }

    private Long createWithKey(Member member, String key, Long furnitureTypeId) throws Exception {
        String body = create(member, key, furnitureTypeId, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.id")).longValue();
    }

    private Long saveAnalysis(Member member, String key, Long furnitureTypeId, boolean completed) {
        ImageAnalysis analysis = ImageAnalysis.request(member, key,
                furnitureTypeId == null ? null : furnitureTypeRepository.findById(furnitureTypeId).orElseThrow());
        if (completed) {
            analysis.complete(new ImageAnalysisResult(List.of("태그"), List.of()));
        }
        return imageAnalysisRepository.saveAndFlush(analysis).getId();
    }

    private String imageKey(Member member) {
        return "images/" + member.getId() + "/" + UUID.randomUUID() + ".jpg";
    }

    @Test
    void 냉장고_기록은_태그로_비슷한_음식_이름과_사진을_추천받는다() throws Exception {
        Member member = saveMemberWithRoom(true);
        agreeAiPhoto(member);
        Long itemId = createFridgeItemWithTags(member);
        given(foodRecommender.recommend(List.of("파스타", "토마토"))).willReturn(List.of("리조또", "뇨끼"));
        given(naverImageClient.findImageUrl("리조또")).willReturn(Optional.of("https://img/1.jpg"));
        given(naverImageClient.findImageUrl("뇨끼")).willReturn(Optional.empty());

        recommend(member, itemId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("리조또"))
                .andExpect(jsonPath("$[0].imageUrl").value("https://img/1.jpg"));
    }

    @Test
    void AI_사진_분석_동의_전과_철회_후에는_추천받을_수_없다() throws Exception {
        Member member = saveMemberWithRoom(true);
        Long itemId = createFridgeItemWithTags(member);
        given(foodRecommender.recommend(List.of("파스타", "토마토"))).willReturn(List.of("리조또"));
        given(naverImageClient.findImageUrl("리조또")).willReturn(Optional.of("https://img/1.jpg"));

        recommend(member, itemId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AI_CONSENT_REQUIRED"))
                .andExpect(jsonPath("$.message").value("AI 추천을 사용하려면 AI 사진 분석에 동의해야 합니다."));
        verifyNoInteractions(foodRecommender, naverImageClient);

        agreeAiPhoto(member);
        recommend(member, itemId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("리조또"))
                .andExpect(jsonPath("$[0].imageUrl").value("https://img/1.jpg"));

        consentService.withdraw(member.getId(), ConsentType.AI_PHOTO);
        recommend(member, itemId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AI_CONSENT_REQUIRED"));
        verify(foodRecommender, times(1)).recommend(List.of("파스타", "토마토"));
        verify(naverImageClient, times(1)).findImageUrl("리조또");
    }

    @Test
    void 냉장고가_아닌_기록이나_태그_없는_기록은_추천받을_수_없다() throws Exception {
        Member member = saveMemberWithRoom(true);
        agreeAiPhoto(member);
        Long otherFurnitureItemId = createAndGetId(member, placedTypeIds.get(1));
        Long noTagFridgeItemId = saveItem(member, TODAY.minusDays(1)).getId();

        recommend(member, otherFurnitureItemId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_RECOMMENDATION_UNSUPPORTED"));
        recommend(member, noTagFridgeItemId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_RECOMMENDATION_TAG_REQUIRED"));
    }

    @Test
    void 남의_기록은_추천받을_수_없다() throws Exception {
        Member owner = saveMemberWithRoom(true);
        Member other = saveMemberWithRoom(true);
        agreeAiPhoto(other);
        Long itemId = createFridgeItemWithTags(owner);

        recommend(other, itemId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    }

    @Test
    void 추천은_회원당_하루_10회까지다() throws Exception {
        Member member = saveMemberWithRoom(true);
        agreeAiPhoto(member);
        Long itemId = createFridgeItemWithTags(member);
        given(foodRecommender.recommend(List.of("파스타", "토마토"))).willReturn(List.of("리조또"));
        given(naverImageClient.findImageUrl("리조또")).willReturn(Optional.of("https://img/1.jpg"));

        for (int i = 0; i < 10; i++) {
            recommend(member, itemId).andExpect(status().isOk());
        }
        recommend(member, itemId)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ITEM_RECOMMENDATION_LIMIT_EXCEEDED"));
    }

    private void agreeAiPhoto(Member member) {
        consentService.agree(member.getId(), Set.of(ConsentType.AI_PHOTO));
    }

    private Long createFridgeItemWithTags(Member member) throws Exception {
        String body = create(member, imageKey(member), fridgeTypeId, TODAY, "[\"파스타\",\"토마토\"]")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.valueOf(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private ResultActions recommend(Member member, Long itemId) throws Exception {
        return mockMvc.perform(post("/api/v1/items/" + itemId + "/recommendations")
                .header("Authorization", bearer(member)));
    }

    private Member saveMemberWithRoom(boolean withFridge) {
        String handle = "user_" + UUID.randomUUID().toString().substring(0, 8);
        Member member = memberRepository.save(Member.create(handle, "토글러"));
        ConsentFixtures.agreeRequired(consentService, member.getId());
        List<Long> variantIds = new ArrayList<>(placedVariantIds);
        if (withFridge) {
            variantIds.set(0, fridgeVariantId);
        }
        roomService.createDefaultRoom(member, variantIds, RoomVisibility.SOCIAL_ON);
        return member;
    }

    private void placeOnSecondFloor(Member member, Long furnitureTypeId) {
        Long roomId = roomService.getMyRooms(member.getId()).getFirst().id();
        RoomFloor floor = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getLast();
        FurnitureType type = furnitureTypeRepository.findById(furnitureTypeId).orElseThrow();
        FurnitureVariant variant = furnitureVariantRepository.save(
                FurnitureVariant.create(type, "2층 디자인", UUID.randomUUID().toString(), 1, 1));
        roomFurnitureRepository.save(RoomFurniture.place(floor, variant, type.getPlacement(), type.getRenderOrder()));
    }

    private ResultActions createOnFloor(Member member, Long furnitureTypeId, int floorNumber) throws Exception {
        return mockMvc.perform(post("/api/v1/items").header("Authorization", bearer(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"imageKey":"%s","furnitureTypeId":%d,"floorNumber":%d}
                        """.formatted(imageKey(member), furnitureTypeId, floorNumber)));
    }

    private String bearer(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    // 방에는 가구 4개를 둔다. 냉장고가 있는 방은 첫 가구를 냉장고로 바꾼다. 다섯째 가구는 방에 두지 않는다
    private void saveCatalog() {
        FurnitureType fridge = furnitureTypeRepository.findByCode("fridge")
                .orElseGet(() -> furnitureTypeRepository.save(FurnitureType.create("fridge", "냉장고", 99)));
        fridge.configurePlacement(Placement.at(10, 0, 0), 99);
        fridgeTypeId = fridge.getId();
        fridgeVariantId = furnitureVariantRepository.save(
                FurnitureVariant.create(fridge, "기본 냉장고", UUID.randomUUID().toString(), 1, 1)).getId();

        placedTypeIds = new ArrayList<>();
        placedVariantIds = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            FurnitureType type = FurnitureType.create(UUID.randomUUID().toString(), "가구 " + i, i);
            type.configurePlacement(Placement.at(i, 0, 0), i);
            furnitureTypeRepository.save(type);
            Long variantId = furnitureVariantRepository.save(
                    FurnitureVariant.create(type, "기본 " + i, UUID.randomUUID().toString(), 1, 1)).getId();
            if (i == 5) {
                notPlacedTypeId = type.getId();
            } else {
                placedTypeIds.add(type.getId());
                placedVariantIds.add(variantId);
            }
        }
    }
}
