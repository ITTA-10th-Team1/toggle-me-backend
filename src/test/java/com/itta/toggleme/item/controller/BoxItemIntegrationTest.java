package com.itta.toggleme.item.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.member.ConsentFixtures;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.service.RoomService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BoxItemIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private FurnitureTypeRepository furnitureTypeRepository;

    @Autowired
    private ConsentService consentService;

    @Autowired
    private RoomService roomService;

    @MockitoBean
    private ImageService imageService;

    private Long boxId;
    private Long memberId;
    private Long roomId;
    private String bearer;

    @BeforeEach
    void setUp() {
        Member member = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러"));
        ConsentFixtures.agreeRequired(consentService, member.getId());
        memberId = member.getId();
        roomId = roomService.createRoomWithAllFurniture(member);
        boxId = furnitureTypeRepository.findByCode(FurnitureType.BOX_CODE).orElseThrow().getId();
        bearer = "Bearer " + jwtTokenProvider.createAccessToken(memberId);
        given(imageService.isUploadedBy(anyLong(), anyString())).willReturn(true);
        given(imageService.createViewUrl(anyString())).willAnswer(call -> "https://view/" + call.getArgument(0));
    }

    @Test
    void 방에_박스가_없어도_기록하고_피드를_조회한다() throws Exception {
        create().andExpect(status().isCreated())
                .andExpect(jsonPath("$.furnitureTypeId").value(boxId));

        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer)
                        .param("furnitureTypeId", boxId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].furnitureTypeId").value(boxId));
    }

    @Test
    void 박스는_하루_10장까지_기록할_수_있다() throws Exception {
        for (int i = 0; i < 10; i++) {
            create().andExpect(status().isCreated());
        }

        create().andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_DAILY_LIMIT_EXCEEDED"));
    }

    @Test
    void 가구_목록과_방_배치에_박스가_나오지_않는다() throws Exception {
        Long floorId = roomService.getFloors(memberId, roomId).getFirst().id();

        mockMvc.perform(get("/api/v1/furniture-types").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", not(hasItem(FurnitureType.BOX_CODE))));

        mockMvc.perform(get("/api/v1/rooms/{roomId}/floors/{floorId}/furniture", roomId, floorId)
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.furnitureTypeId == %d)]".formatted(boxId)).isEmpty());
    }

    private ResultActions create() throws Exception {
        String key = "images/" + memberId + "/" + UUID.randomUUID() + ".jpg";
        return mockMvc.perform(post("/api/v1/items")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"imageKey":"%s","furnitureTypeId":%d,"visibility":"PUBLIC"}
                        """.formatted(key, boxId)));
    }
}
