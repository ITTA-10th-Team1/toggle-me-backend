package com.itta.toggleme.room.controller;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.domain.FurnitureVariant;
import com.itta.toggleme.room.domain.Placement;
import com.itta.toggleme.room.domain.RoomStyle;
import com.itta.toggleme.room.domain.RoomStyleType;
import com.itta.toggleme.room.domain.RoomVisibility;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.repository.FurnitureVariantRepository;
import com.itta.toggleme.room.repository.RoomFloorRepository;
import com.itta.toggleme.room.repository.RoomStyleRepository;
import com.itta.toggleme.room.service.RoomService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomControllerTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private RoomStyleRepository roomStyleRepository;

    @Autowired
    private FurnitureTypeRepository furnitureTypeRepository;

    @Autowired
    private FurnitureVariantRepository furnitureVariantRepository;

    @Autowired
    private RoomFloorRepository roomFloorRepository;

    @Autowired
    private RoomService roomService;

    private Member owner;
    private Long roomId;
    private Long floorId;
    private List<FurnitureType> furnitureTypes;
    private List<FurnitureVariant> furnitureVariants;

    @BeforeEach
    void setUp() {
        roomStyleRepository.save(RoomStyle.create(RoomStyleType.WALL, "기본 벽", "room/wall/default.glb"));
        roomStyleRepository.save(RoomStyle.create(RoomStyleType.FLOOR, "기본 바닥", "room/floor/default.glb"));
        saveCatalog();
        owner = saveMember();
        roomId = roomService.createDefaultRoom(owner, List.of(), RoomVisibility.SOCIAL_OFF);
        floorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getFirst().getId();
    }

    @Test
    void 내_방_목록을_조회한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms").header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(roomId))
                .andExpect(jsonPath("$[0].visibility").value("SOCIAL_OFF"));
    }

    @Test
    void 내_방을_조회한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms/{roomId}", roomId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("나의 방"));
    }

    @Test
    void 다른_회원의_방은_조회할_수_없다() throws Exception {
        Member other = saveMember();

        mockMvc.perform(get("/api/v1/rooms/{roomId}", roomId).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
    }

    @Test
    void 방의_층_목록을_조회한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors", roomId).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].floorNumber", contains(1, 2)))
                .andExpect(jsonPath("$[1].name").value("2층"));

        Long secondFloorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getLast().getId();
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, secondFloorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].hidden", contains(true, true, true, true, true)));
    }

    @Test
    void 켜진_디자인은_방마다_한_층에만_놓을_수_있다() throws Exception {
        Long secondFloorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(roomId).getLast().getId();
        Long originalDesign = furnitureVariants.getFirst().getId();
        Long alternateDesign = furnitureVariantRepository.save(
                FurnitureVariant.create(furnitureTypes.getFirst(), "두 번째 디자인", uniqueCode(), 1, 1)).getId();
        roomService.createDefaultRoom(saveMember(), List.of(originalDesign), RoomVisibility.SOCIAL_ON);

        saveFirstFurniture(false, ",\"position\":{\"x\":2.0,\"y\":0,\"z\":0}");
        String allHidden = validFurnitureJson().replace("\"hidden\":false", "\"hidden\":true");
        String hiddenOriginal = "\"variantId\":" + originalDesign + ",\"hidden\":true";
        saveFurniture(secondFloorId, allHidden).andExpect(status().isOk());
        saveFirstFurniture(false, "");

        saveFurniture(secondFloorId, allHidden.replace(hiddenOriginal,
                "\"variantId\":" + originalDesign + ",\"hidden\":false,\"position\":{\"x\":8.0,\"y\":0,\"z\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FURNITURE_DESIGN_ALREADY_PLACED"))
                .andExpect(jsonPath("$.message").value("다른 층에 이미 놓은 디자인이에요."));
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, secondFloorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[*].hidden", contains(true, true, true, true, true)))
                .andExpect(jsonPath("$[0].variantId").value(originalDesign))
                .andExpect(jsonPath("$[0].position.x").value(1.0));

        String secondFloorFurniture = allHidden.replace(hiddenOriginal,
                "\"variantId\":" + alternateDesign + ",\"hidden\":false");
        saveFurniture(secondFloorId, secondFloorFurniture)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].variantId").value(alternateDesign))
                .andExpect(jsonPath("$[0].hidden").value(false));
        saveFurniture(floorId, validFurnitureJson().replace(
                "\"variantId\":" + originalDesign + ",", "\"variantId\":" + alternateDesign + ","))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].variantId").value(originalDesign))
                .andExpect(jsonPath("$[0].hidden").value(false))
                .andExpect(jsonPath("$[0].position.x").value(2.0));

        saveFurniture(floorId, furnitureJsonWithFirst(true, "").replace(
                "\"variantId\":" + originalDesign + ",", "\"variantId\":" + alternateDesign + ","))
                .andExpect(status().isOk());
        saveFurniture(secondFloorId, secondFloorFurniture).andExpect(status().isOk());
    }

    @Test
    void 방_공개_설정을_변경한다() throws Exception {
        mockMvc.perform(patch("/api/v1/rooms/{roomId}/visibility", roomId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visibility\":\"SOCIAL_ON\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibility").value("SOCIAL_ON"));
    }

    @Test
    void 다른_회원의_방_공개_설정은_변경할_수_없다() throws Exception {
        Member other = saveMember();

        mockMvc.perform(patch("/api/v1/rooms/{roomId}/visibility", roomId)
                        .header("Authorization", bearer(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visibility\":\"SOCIAL_ON\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
    }

    @Test
    void 공개_설정_값이_없으면_400을_반환한다() throws Exception {
        mockMvc.perform(patch("/api/v1/rooms/{roomId}/visibility", roomId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 공개_설정_숫자_값은_400을_반환한다() throws Exception {
        mockMvc.perform(patch("/api/v1/rooms/{roomId}/visibility", roomId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"visibility\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 방_ID가_숫자가_아니면_400을_반환한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms/{roomId}", "abc").header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 층_가구에_숨김_합성_항목을_포함한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].furnitureTypeId").value(furnitureTypes.get(0).getId()))
                .andExpect(jsonPath("$[0].variantId").value(furnitureVariants.get(0).getId()))
                .andExpect(jsonPath("$[0].hidden").value(true))
                .andExpect(jsonPath("$[0].roomFurnitureId").doesNotExist());
    }

    @Test
    void 층_가구_전체를_저장하고_조회와_같은_형식으로_응답한다() throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFurnitureJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].furnitureTypeCode").value(furnitureTypes.get(0).getCode()))
                .andExpect(jsonPath("$[0].position.x").value(1.0))
                .andExpect(jsonPath("$[0].position.z").value(0.0))
                .andExpect(jsonPath("$[0].rotationQuaternion.w").value(1.0))
                .andExpect(jsonPath("$[0].scale.y").value(1.0))
                .andExpect(jsonPath("$[0].renderOrder").value(1))
                .andExpect(jsonPath("$[4].hidden").value(true));
    }

    @Test
    void 다른_회원의_층_가구는_조회할_수_없다() throws Exception {
        Member other = saveMember();

        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(other)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
    }

    @Test
    void 다른_방의_층_ID로_저장할_수_없다() throws Exception {
        Member other = saveMember();
        Long otherRoomId = roomService.createDefaultRoom(other, List.of(), RoomVisibility.SOCIAL_OFF);
        Long otherFloorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(otherRoomId).getFirst().getId();

        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, otherFloorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFurnitureJson()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROOM_NOT_FOUND"));
    }

    @Test
    void 미인증_층_가구_조회와_저장은_거부한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFurnitureJson()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 가구_배열의_null_요소는_400을_반환한다() throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"furniture\":[null]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.errors[0].reason").value("가구 항목은 비어 있을 수 없습니다."));
    }

    @Test
    void 켜진_가구가_있으면_빈_가구_목록을_거부한다() throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"furniture\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FURNITURE_SELECTION"));
    }

    @Test
    void 켜진_가구가_없으면_빈_가구_목록을_저장한다() throws Exception {
        jdbcTemplate.update("UPDATE furniture_type SET status = 'INACTIVE'");

        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"furniture\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void 가구_목록을_생략하면_한글_검증_메시지로_400을_반환한다() throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("furniture"))
                .andExpect(jsonPath("$.errors[0].reason").value("가구 목록은 필수입니다."));
    }

    @Test
    void 가구_필드의_null과_잘못된_JSON_타입은_400을_반환한다() throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"furniture\":[{\"furnitureTypeId\":null,\"variantId\":null,\"hidden\":null}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"furniture\":\"invalid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @Test
    void 가구_위치와_회전을_저장하면_조회에_반영되고_크기는_그대로다() throws Exception {
        saveFirstFurniture(false, MOVED);

        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].position.x").value(-1.2))
                .andExpect(jsonPath("$[0].position.y").value(0.0))
                .andExpect(jsonPath("$[0].position.z").value(1.5))
                .andExpect(jsonPath("$[0].rotationQuaternion.y").value(0.7071))
                .andExpect(jsonPath("$[0].rotationQuaternion.w").value(0.7071))
                .andExpect(jsonPath("$[0].scale.x").value(1.0))
                .andExpect(jsonPath("$[1].position.x").value(2.0));
    }

    @Test
    void 위치와_회전을_보내지_않으면_저장된_값을_유지한다() throws Exception {
        saveFirstFurniture(false, MOVED);

        saveFirstFurniture(false, "")
                .andExpect(jsonPath("$[0].position.x").value(-1.2))
                .andExpect(jsonPath("$[0].rotationQuaternion.y").value(0.7071));
    }

    @Test
    void 위치만_보내면_회전은_유지한다() throws Exception {
        saveFirstFurniture(false, MOVED);

        saveFirstFurniture(false, ",\"position\":{\"x\":0.5,\"y\":0,\"z\":0.5}")
                .andExpect(jsonPath("$[0].position.x").value(0.5))
                .andExpect(jsonPath("$[0].rotationQuaternion.y").value(0.7071));
    }

    @Test
    void 가구를_숨겼다가_다시_꺼내도_마지막_배치를_유지한다() throws Exception {
        saveFirstFurniture(false, MOVED);
        saveFirstFurniture(true, "");

        saveFirstFurniture(false, "")
                .andExpect(jsonPath("$[0].hidden").value(false))
                .andExpect(jsonPath("$[0].position.z").value(1.5))
                .andExpect(jsonPath("$[0].rotationQuaternion.w").value(0.7071));
    }

    @Test
    void 다른_회원이_보는_방에도_옮긴_배치가_나온다() throws Exception {
        saveFirstFurniture(false, MOVED);

        var shared = roomService.getSharedRoom(owner.getId(), false).furniture().getFirst();

        org.assertj.core.api.Assertions.assertThat(shared.position().x()).isEqualTo(-1.2);
        org.assertj.core.api.Assertions.assertThat(shared.rotationQuaternion().y()).isEqualTo(0.7071);
    }

    @Test
    void 온보딩_방은_기본_배치로_만들어진다() throws Exception {
        saveFirstFurniture(false, MOVED);
        Member other = saveMember();
        Long otherRoomId = roomService.createRoomWithAllFurniture(other);
        Long otherFloorId = roomFloorRepository.findAllByRoomIdOrderByFloorNumber(otherRoomId).getFirst().getId();

        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", otherRoomId, otherFloorId)
                        .header("Authorization", bearer(other)))
                .andExpect(jsonPath("$[0].position.x").value(1.0))
                .andExpect(jsonPath("$[0].rotationQuaternion.w").value(1.0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            ",\"position\":{\"x\":1}",
            ",\"position\":{\"x\":101,\"y\":0,\"z\":0}",
            ",\"position\":{\"x\":0,\"y\":-101,\"z\":0}",
            ",\"rotationQuaternion\":{\"x\":0,\"y\":0,\"z\":0}",
            ",\"rotationQuaternion\":{\"x\":0,\"y\":0,\"z\":0,\"w\":0}",
            ",\"rotationQuaternion\":{\"x\":0,\"y\":2,\"z\":0,\"w\":1}"
    })
    void 잘못된_위치나_회전은_400이다(String placement) throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(furnitureJsonWithFirst(false, placement)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            ",\"position\":{\"x\":1,\"y\":-0.5,\"z\":0}",
            ",\"position\":{\"x\":1,\"y\":2,\"z\":0}",
            ",\"rotationQuaternion\":{\"x\":0.7071,\"y\":0,\"z\":0,\"w\":0.7071}",
            ",\"rotationQuaternion\":{\"x\":0,\"y\":0,\"z\":0.7071,\"w\":0.7071}"
    })
    void 높이를_바꾸거나_기울이면_400이다(String placement) throws Exception {
        mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(furnitureJsonWithFirst(false, placement)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FURNITURE_PLACEMENT"));
    }

    @Test
    void 기본_자세가_누워_있는_가구도_세로축으로는_돌릴_수_있다() throws Exception {
        // 거울의 기본 회전값
        FurnitureType type = furnitureTypes.get(0);
        type.configurePlacement(new Placement(1.0, 0.0, 0.0,
                0.5865176916122437, 0.39496469497680664, -0.5865176320075989, 0.39496466517448425,
                1.0, 1.0, 1.0), 1);
        furnitureTypeRepository.saveAndFlush(type);

        // 위 자세를 세로축으로 180도 돌린 값
        saveFirstFurniture(false, ",\"rotationQuaternion\":{\"x\":-0.5865,\"y\":0.3950,\"z\":-0.5865,\"w\":-0.3950}")
                .andExpect(jsonPath("$[0].rotationQuaternion.x").value(-0.5865));
    }

    @Test
    void 방에_없던_가구를_꺼내면서_위치와_회전을_함께_저장한다() throws Exception {
        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].hidden").value(true))
                .andExpect(jsonPath("$[0].position.x").value(1.0));
        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "select count(*) from room_furniture where floor_id = ?", Long.class, floorId)).isZero();

        saveFirstFurniture(false, MOVED);

        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$[0].hidden").value(false))
                .andExpect(jsonPath("$[0].position.x").value(-1.2))
                .andExpect(jsonPath("$[0].rotationQuaternion.y").value(0.7071));
    }

    private static final String MOVED = ",\"position\":{\"x\":-1.2,\"y\":0,\"z\":1.5}"
            + ",\"rotationQuaternion\":{\"x\":0,\"y\":0.7071,\"z\":0,\"w\":0.7071}";

    private ResultActions saveFirstFurniture(boolean hidden, String placement) throws Exception {
        return saveFurniture(floorId, furnitureJsonWithFirst(hidden, placement)).andExpect(status().isOk());
    }

    private ResultActions saveFurniture(Long targetFloorId, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, targetFloorId)
                .header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String furnitureJsonWithFirst(boolean hidden, String placement) {
        String plain = ",\"variantId\":" + furnitureVariants.get(0).getId() + ",\"hidden\":false}";
        return validFurnitureJson().replace(plain, ",\"variantId\":" + furnitureVariants.get(0).getId()
                + ",\"hidden\":" + hidden + placement + "}");
    }

    private Member saveMember() {
        String handle = "user_" + UUID.randomUUID().toString().substring(0, 8);
        return memberRepository.save(Member.create(handle, "토글러"));
    }

    private String bearer(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    private void saveCatalog() {
        // V17 기준 데이터(거울·냉장고)를 빼고 이 테스트가 만든 가구만 활성으로 둔다. 테스트 트랜잭션이 끝나면 되돌아간다
        jdbcTemplate.update("UPDATE furniture_type SET status = 'INACTIVE'");
        furnitureTypes = new ArrayList<>();
        furnitureVariants = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            FurnitureType type = FurnitureType.create(uniqueCode(), "가구 " + i, i);
            type.configurePlacement(Placement.at(i, 0, 0), i);
            furnitureTypes.add(furnitureTypeRepository.save(type));
            furnitureVariants.add(furnitureVariantRepository.save(
                    FurnitureVariant.create(type, "기본 " + i, uniqueCode(), 1, 1)));
        }
    }

    private String validFurnitureJson() {
        StringBuilder json = new StringBuilder("{\"furniture\":[");
        for (int i = 0; i < furnitureTypes.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"furnitureTypeId\":").append(furnitureTypes.get(i).getId())
                    .append(",\"variantId\":").append(furnitureVariants.get(i).getId())
                    .append(",\"hidden\":").append(i == 4).append('}');
        }
        return json.append("]}").toString();
    }

    private String uniqueCode() {
        return UUID.randomUUID().toString();
    }
}
