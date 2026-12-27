package com.itta.toggleme.item.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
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
import com.itta.toggleme.image.service.ImageAnalysisWorker;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.client.YouTubeDataClient;
import com.itta.toggleme.item.client.YouTubeDataClient.VideoSnippet;
import com.itta.toggleme.item.client.YouTubeOEmbedClient;
import com.itta.toggleme.item.client.YouTubeOEmbedClient.OEmbedResponse;
import com.itta.toggleme.item.domain.ExtraLink;
import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemHiddenReason;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.item.domain.YouTubeLink;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.ConsentFixtures;
import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.room.domain.CatalogStatus;
import com.itta.toggleme.room.domain.FurnitureType;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.service.RoomService;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TvItemIntegrationTest {

    private static final String VIDEO_ID = "dQw4w9WgXcQ";
    private static final String SECOND_VIDEO_ID = "abcdefghijk";
    private static final String THIRD_VIDEO_ID = "lmnopqrstuv";
    private static final String SECOND_LINK = "https://www.youtube.com/shorts/" + SECOND_VIDEO_ID;
    private static final String THIRD_LINK = "https://www.youtube.com/watch?v=" + THIRD_VIDEO_ID;
    private static final String LINK = "https://youtu.be/" + VIDEO_ID + "?si=abc";
    private static final String CANONICAL_LINK = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";
    private static final String THUMBNAIL = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg";
    private static final String TITLE = "영상 제목";
    private static final String CHANNEL = "영상 채널";
    private static final String LINK_FIELDS = ",\"linkUrl\":\"" + LINK + "\"";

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

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private ImageAnalysisRepository imageAnalysisRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ImageAnalysisWorker imageAnalysisWorker;

    @Autowired
    private MeterRegistry registry;

    @MockitoBean
    private ImageService imageService;

    @MockitoBean
    private YouTubeDataClient youTubeDataClient;

    @MockitoBean
    private YouTubeOEmbedClient youTubeOEmbedClient;

    @MockitoBean
    private ChatModel gemini;

    private Member member;
    private Long tvId;
    private String bearer;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러"));
        ConsentFixtures.agreeRequired(consentService, member.getId());
        bearer = "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
        if (TestTransaction.isActive()) {
            consentService.agree(member.getId(), Set.of(ConsentType.AI_PHOTO));
            roomService.createRoomWithAllFurniture(member);
        }
        tvId = furnitureTypeRepository.findByCode(FurnitureType.TV_CODE).orElseThrow().getId();
    }

    @AfterEach
    void deleteCommittedFixtures() {
        if (!TestTransaction.isActive()) {
            jdbcTemplate.update("delete from item where member_id = ?", member.getId());
            jdbcTemplate.update("delete from member where id = ?", member.getId());
        }
    }

    @Test
    void 필수_동의를_하지_않았으면_링크를_저장하지_않고_유튜브도_부르지_않는다() throws Exception {
        member = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "토글러"));
        bearer = "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
        roomService.createRoomWithAllFurniture(member);

        long before = itemRepository.count();
        create(tvId, photoFields("images/" + member.getId() + "/tv.jpg") + LINK_FIELDS)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"));
        assertThat(itemRepository.count()).isEqualTo(before);
        verifyNoInteractions(youTubeOEmbedClient, imageService);
    }

    @Test
    void 사진과_링크를_함께_저장하고_상세에서_사진의_분석_번호를_조회한다() throws Exception {
        String imageKey = uploadedPhoto();
        String imageUrl = "https://view/" + imageKey;
        ImageAnalysis analysis = ImageAnalysis.request(member, imageKey,
                furnitureTypeRepository.findById(tvId).orElseThrow());
        analysis.complete(new ImageAnalysisResult(List.of("영상"), List.of()));
        Long analysisId = imageAnalysisRepository.saveAndFlush(analysis).getId();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(VIDEO_ID))).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return false;
        });

        String created = create(tvId, photoFields(imageKey) + LINK_FIELDS + ",\"tags\":[\" #영상 \"]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.extraLinks").isEmpty())
                .andExpect(jsonPath("$.linkTitle").value(nullValue()))
                .andExpect(jsonPath("$.imageUrl").value(imageUrl))
                .andExpect(jsonPath("$.tags[0]").value("영상"))
                .andExpect(jsonPath("$.analysisId").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");

        Item item = reloadItem(id.longValue());
        assertThat(item.getExtraLinks()).isEmpty();
        assertThat(item.getImageKey()).isEqualTo(imageKey);
        assertThat(item.getLinkUrl()).isEqualTo(CANONICAL_LINK);
        assertThat(item.getLinkTitle()).isNull();
        assertThat(item.getLinkThumbnailUrl()).isEqualTo(THUMBNAIL);
        mockMvc.perform(get("/api/v1/items/{id}", id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(imageUrl))
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.linkTitle").value(nullValue()))
                .andExpect(jsonPath("$.analysisId").value(analysisId))
                .andExpect(jsonPath("$.extraLinks").isEmpty());
        verify(imageService).isUploadedBy(member.getId(), imageKey);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID));
        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void 연령_제한이_없으면_제목_없이_사진과_링크를_저장한다() throws Exception {
        String imageKey = uploadedPhoto();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(VIDEO_ID))).willReturn(false);

        create(tvId, photoFields(imageKey) + LINK_FIELDS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.linkTitle").value(nullValue()))
                .andExpect(jsonPath("$.imageUrl").value("https://view/" + imageKey));

        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID));
        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void 여러_링크_중_연령_제한_영상이_하나라도_있으면_기록을_저장하지_않는다() throws Exception {
        String imageKey = uploadedPhoto();
        long before = itemRepository.count();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID))).willReturn(true);

        create(tvId, photoFields(imageKey) + LINK_FIELDS + "," + extraLinks(LINK, SECOND_LINK))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_AGE_RESTRICTED"))
                .andExpect(jsonPath("$.message").value("연령 제한이 있는 영상은 기록할 수 없어요."));

        assertThat(itemRepository.count()).isEqualTo(before);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void 기존_링크_전용_기록은_썸네일로_조회하고_삭제한다() throws Exception {
        LocalDate date = LocalDate.of(2026, 1, 1);
        jdbcTemplate.update("""
                insert into item (member_id, furniture_type_id, recorded_on, image_key, visibility,
                                  link_url, link_title, link_thumbnail_url, created_at, updated_at)
                values (?, ?, ?, null, 'PUBLIC', ?, ?, ?, utc_timestamp(6), utc_timestamp(6))
                """, member.getId(), tvId, date, CANONICAL_LINK, TITLE, THUMBNAIL);
        Long id = jdbcTemplate.queryForObject("select id from item where member_id = ?", Long.class, member.getId());
        mockMvc.perform(get("/api/v1/items/{id}", id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(THUMBNAIL))
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.linkTitle").value(TITLE))
                .andExpect(jsonPath("$.extraLinks").isEmpty())
                .andExpect(jsonPath("$.analysisId").value(nullValue()));
        mockMvc.perform(get("/api/v1/items/all").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageUrl").value(THUMBNAIL));
        mockMvc.perform(get("/api/v1/items").header("Authorization", bearer)
                        .param("furnitureTypeId", tvId.toString()).param("date", date.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageUrl").value(THUMBNAIL))
                .andExpect(jsonPath("$[0].linkUrl").value(CANONICAL_LINK));
        mockMvc.perform(get("/api/v1/items/feed").header("Authorization", bearer)
                        .param("furnitureTypeId", tvId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageUrl").value(THUMBNAIL));
        mockMvc.perform(get("/api/v1/members/{handle}/room/items", member.getHandle())
                        .header("Authorization", bearer).param("furnitureTypeId", tvId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageUrl").value(THUMBNAIL));
        mockMvc.perform(get("/api/v1/items/calendar").header("Authorization", bearer)
                        .param("furnitureTypeId", tvId.toString()).param("month", YearMonth.from(date).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].thumbnailUrl").value(THUMBNAIL));
        mockMvc.perform(post("/api/v1/items/{id}/recommendations", id).header("Authorization", bearer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_RECOMMENDATION_UNSUPPORTED"));
        mockMvc.perform(delete("/api/v1/items/{id}", id).header("Authorization", bearer))
                .andExpect(status().isNoContent());

        assertThat(itemRepository.findById(id)).isEmpty();
        verifyNoInteractions(youTubeDataClient, youTubeOEmbedClient, imageService);
    }

    @Test
    void 제목_조회가_실패해도_사진과_링크는_저장한다() throws Exception {
        String imageKey = uploadedPhoto();
        given(youTubeOEmbedClient.findTitle(CANONICAL_LINK)).willReturn(null);

        create(tvId, photoFields(imageKey) + LINK_FIELDS)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkTitle").value(nullValue()))
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.imageUrl").value("https://view/" + imageKey));
    }

    @Test
    void TV가_아닌_가구는_유튜브_링크를_받지_않는다() throws Exception {
        Long fridgeId = furnitureTypeRepository.findByCode("fridge").orElseThrow().getId();

        create(fridgeId, photoFields("images/test.jpg") + LINK_FIELDS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_NOT_ALLOWED"));
        verifyNoInteractions(youTubeOEmbedClient, imageService);
    }

    @Test
    void TV에서도_다른_주소는_거부한다() throws Exception {
        long before = itemRepository.count();

        create(tvId, photoFields("images/test.jpg") + ",\"linkUrl\":\"https://example.org/video\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"))
                .andExpect(jsonPath("$.message").value("유튜브 영상 링크만 기록할 수 있어요."));
        assertThat(itemRepository.count()).isEqualTo(before);
        verifyNoInteractions(youTubeOEmbedClient, imageService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", LINK_FIELDS, ",\"imageKey\":\"  \""})
    void 사진이_없으면_기록하지_않는다(String fields) throws Exception {
        long before = itemRepository.count();

        create(tvId, fields)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_MEDIA_INVALID"))
                .andExpect(jsonPath("$.message").value("사진을 올려 주세요."));
        assertThat(itemRepository.count()).isEqualTo(before);
        verifyNoInteractions(youTubeOEmbedClient, imageService);
    }

    @Test
    void 유효한_링크가_있어도_업로드되지_않은_사진은_거부한다() throws Exception {
        String imageKey = "images/" + member.getId() + "/missing.jpg";

        create(tvId, photoFields(imageKey) + LINK_FIELDS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_IMAGE_INVALID"));

        verify(imageService).isUploadedBy(member.getId(), imageKey);
        verifyNoInteractions(youTubeDataClient, youTubeOEmbedClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void 빈_링크는_사진만_저장한다(String linkUrl) throws Exception {
        String imageKey = uploadedPhoto();

        create(tvId, photoFields(imageKey) + ",\"linkUrl\":\"%s\"".formatted(linkUrl))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").value("https://view/" + imageKey))
                .andExpect(jsonPath("$.linkUrl").value(nullValue()));
        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void TV가_아닌_가구도_빈_링크는_사진만_저장한다() throws Exception {
        Long fridgeId = furnitureTypeRepository.findByCode("fridge").orElseThrow().getId();

        create(fridgeId, photoFields(uploadedPhoto()) + ",\"linkUrl\":\"  \"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(nullValue()));
        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void 대표_링크_없이_추가_링크와_메모를_저장하고_상세와_방_방문자에게_보여준다() throws Exception {
        String links = """
                "extraLinks":[
                    {"url":"%s", "memo":"  다시 보기  "},
                    {"url":"%s"},
                    {"url":"%s", "memo":"  "}
                ]""".formatted(LINK, SECOND_LINK, THIRD_LINK);
        String response = create(tvId, photoFields(uploadedPhoto()) + "," + links)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(nullValue()))
                .andExpect(jsonPath("$.extraLinks[*].url")
                        .value(contains(CANONICAL_LINK, SECOND_LINK, THIRD_LINK)))
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(response, "$.id");
        assertThat(reloadItem(id.longValue()).getExtraLinks()).containsExactly(
                new ExtraLink(CANONICAL_LINK, "  다시 보기  "), new ExtraLink(SECOND_LINK, null),
                new ExtraLink(THIRD_LINK, null));

        mockMvc.perform(get("/api/v1/items/{id}", id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks[0].memo").value("  다시 보기  "))
                .andExpect(jsonPath("$.extraLinks[1].memo").value(nullValue()))
                .andExpect(jsonPath("$.extraLinks[2].memo").value(nullValue()));

        Member visitor = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "방 방문자"));
        ConsentFixtures.agreeRequired(consentService, visitor.getId());
        mockMvc.perform(get("/api/v1/members/{handle}/room/items", member.getHandle())
                        .header("Authorization", "Bearer " + jwtTokenProvider.createAccessToken(visitor.getId()))
                        .param("furnitureTypeId", tvId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].extraLinks[*].url")
                        .value(contains(CANONICAL_LINK, SECOND_LINK, THIRD_LINK)))
                .andExpect(jsonPath("$[0].extraLinks[0].memo").value("  다시 보기  "));
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID, THIRD_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    void 대표_링크와_추가_링크_열_개를_저장하고_추가_링크_열한_개는_거부한다() throws Exception {
        String[] ten = IntStream.range(0, 10).mapToObj(i -> LINK).toArray(String[]::new);
        String[] eleven = IntStream.range(0, 11).mapToObj(i -> LINK).toArray(String[]::new);

        create(tvId, photoFields(uploadedPhoto()) + LINK_FIELDS + "," + extraLinks(ten))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.extraLinks.length()").value(10));
        create(tvId, photoFields(uploadedPhoto("another.jpg")) + "," + extraLinks(eleven))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("추가 링크는 10개까지 넣을 수 있습니다."));
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    void 같은_영상의_추가_링크를_모두_저장하고_연령_확인은_영상마다_한_번씩_묶어서_한다() throws Exception {
        create(tvId, photoFields(uploadedPhoto()) + LINK_FIELDS + "," + extraLinks(SECOND_LINK, LINK, CANONICAL_LINK))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.extraLinks[*].url")
                        .value(contains(SECOND_LINK, CANONICAL_LINK, CANONICAL_LINK)));

        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "null", "{}", "{\"url\":null}", "{\"url\":\"\"}", "{\"url\":\"  \"}",
            "{\"url\":\"https://www.netflix.com/title/123\"}", "{\"url\":\"https://open.spotify.com/track/abc\"}",
            "{\"url\":\"https://www.youtube.com/@channel\"}",
            "{\"url\":\"https://www.youtube.com/playlist?list=example\"}",
            "{\"url\":\"javascript:alert(1)\"}", "{\"url\":\"www.example.com\"}",
            "{\"url\":\"https://google.com@evil.com\"}", "{\"url\":\"https:///path\"}",
            "{\"url\":\"https://example.com/a b\"}"
    })
    void 유효하지_않은_추가_링크가_섞이면_기록을_저장하지_않는다(String invalidLink) throws Exception {
        long before = itemRepository.count();
        String links = ",\"extraLinks\":[{\"url\":\"%s\"},%s]".formatted(LINK, invalidLink);

        create(tvId, photoFields(uploadedPhoto()) + links)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"));
        assertThat(itemRepository.count()).isEqualTo(before);
        verifyNoInteractions(youTubeDataClient);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://www.netflix.com/title/123", "https://open.spotify.com/track/abc",
            "https://www.youtube.com/@channel", "https://www.youtube.com/playlist?list=example"
    })
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 유튜브_영상이_아닌_추가_링크가_섞이면_수정하지_않는다(String invalidUrl) throws Exception {
        Long id = storePhotoItem(tvId, LINK, THIRD_LINK).getId();

        update(id, extraLinks(SECOND_LINK, invalidUrl) + ",\"memo\":\"새 메모\",\"visibility\":\"PRIVATE\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"));

        Item item = reloadItem(id);
        assertThat(item.getExtraLinks()).containsExactly(new ExtraLink(THIRD_LINK, null));
        assertThat(item.getMemo()).isEqualTo("기존 메모");
        assertThat(item.getVisibility()).isEqualTo(ItemVisibility.PUBLIC);
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    void TV가_아닌_가구에는_추가_링크를_기록할_수_없다() throws Exception {
        Long fridgeId = furnitureTypeRepository.findByCode("fridge").orElseThrow().getId();

        create(fridgeId, photoFields(uploadedPhoto()) + "," + extraLinks(LINK))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("링크는 TV에만 기록할 수 있어요."));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 추가_링크를_생략하거나_null이면_유지하고_배열을_보내면_순서대로_교체한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK, SECOND_LINK).getId();

        update(id, "\"memo\":\"바뀐 메모\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks[0].url").value(SECOND_LINK));
        update(id, "\"extraLinks\":null").andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks[0].url").value(SECOND_LINK));

        update(id, """
                "linkUrl":"%s", "extraLinks":[{"url":"%s","memo":"재생 목록"}, {"url":"%s"}]
                """.formatted(SECOND_LINK, "https://youtu.be/" + THIRD_VIDEO_ID, SECOND_LINK))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.extraLinks[*].url").value(contains(THIRD_LINK, SECOND_LINK)))
                .andExpect(jsonPath("$.extraLinks[0].memo").value("재생 목록"));
        assertThat(reloadItem(id).getExtraLinks()).containsExactly(
                new ExtraLink(THIRD_LINK, "재생 목록"), new ExtraLink(SECOND_LINK, null));

        update(id, extraLinks()).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks").isEmpty())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.linkTitle").value(TITLE));
        Item item = reloadItem(id);
        assertThat(item.getMemo()).isEqualTo("바뀐 메모");
        assertThat(item.getLinkThumbnailUrl()).isEqualTo(THUMBNAIL);
        assertThat(jdbcTemplate.queryForObject("select extra_links is null from item where id = ?",
                Boolean.class, id)).isTrue();
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(THIRD_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 수정할_때_대표_영상과_기존_추가_영상을_제외하고_새_영상만_한_번_확인한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK, SECOND_LINK).getId();
        String sameVideoOtherUrl = "https://youtu.be/" + SECOND_VIDEO_ID;
        String thirdVideoOtherUrl = "https://youtu.be/" + THIRD_VIDEO_ID;
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(THIRD_VIDEO_ID))).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return false;
        });

        update(id, extraLinks(sameVideoOtherUrl, LINK, THIRD_LINK, thirdVideoOtherUrl)).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks[*].url")
                        .value(contains("https://www.youtube.com/watch?v=" + SECOND_VIDEO_ID,
                                CANONICAL_LINK, THIRD_LINK, THIRD_LINK)));
        update(id, extraLinks(THIRD_LINK, SECOND_LINK, LINK)).andExpect(status().isOk());

        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(THIRD_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 연령_제한_영상으로_수정하면_기존_추가_링크와_메모와_공개_범위를_유지한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK, THIRD_LINK).getId();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID))).willReturn(true);

        update(id, extraLinks(SECOND_LINK) + ",\"memo\":\"새 메모\",\"visibility\":\"PRIVATE\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_AGE_RESTRICTED"));

        Item item = reloadItem(id);
        assertThat(item.getExtraLinks()).containsExactly(new ExtraLink(THIRD_LINK, null));
        assertThat(item.getMemo()).isEqualTo("기존 메모");
        assertThat(item.getVisibility()).isEqualTo(ItemVisibility.PUBLIC);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void TV가_아닌_기록의_수정은_빈_목록만_허용한다() throws Exception {
        Long fridgeId = furnitureTypeRepository.findByCode("fridge").orElseThrow().getId();
        Long id = storePhotoItem(fridgeId, null).getId();

        update(id, extraLinks(LINK)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_NOT_ALLOWED"));
        update(id, extraLinks()).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks").isEmpty());
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 다른_회원이나_격리된_기록은_수정할_수_없고_유튜브를_호출하지_않는다() throws Exception {
        Item item = storePhotoItem(tvId, LINK);
        Member other = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "다른 회원"));
        try {
            String otherBearer = "Bearer " + jwtTokenProvider.createAccessToken(other.getId());
            update(otherBearer, item.getId(), extraLinks(SECOND_LINK)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        } finally {
            memberRepository.delete(other);
        }

        item.hide(ItemHiddenReason.CHILD_SAFETY);
        itemRepository.saveAndFlush(item);
        update(item.getId(), extraLinks(SECOND_LINK)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 유튜브_확인_중_격리된_기록은_저장_직전에_거부한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK, THIRD_LINK).getId();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID))).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            jdbcTemplate.update("update item set hidden_reason = 'CHILD_SAFETY' where id = ?", id);
            return false;
        });

        update(id, extraLinks(SECOND_LINK)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));

        Item item = reloadItem(id);
        assertThat(item.isQuarantined()).isTrue();
        assertThat(item.getExtraLinks()).containsExactly(new ExtraLink(THIRD_LINK, null));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 사진_없는_옛_기록은_추가_링크를_지워도_대표_링크와_썸네일을_유지한다() throws Exception {
        Item legacy = Item.recordLink(member, furnitureTypeRepository.findById(tvId).orElseThrow(),
                LocalDate.of(2026, 1, 1), YouTubeLink.parse(LINK), TITLE, null, ItemVisibility.PUBLIC);
        Long id = itemRepository.saveAndFlush(legacy).getId();

        update(id, extraLinks(LINK)).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks[0].url").value(CANONICAL_LINK));
        update(id, extraLinks()).andExpect(status().isOk())
                .andExpect(jsonPath("$.extraLinks").isEmpty())
                .andExpect(jsonPath("$.linkUrl").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.imageUrl").value(THUMBNAIL));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    void 생성에서_추가_링크의_주소는_500자_메모는_200자까지_받는다() throws Exception {
        String prefix = LINK + "&suffix=";
        String url = prefix + "x".repeat(500 - prefix.length());
        String memo = "가".repeat(200);
        String photo = photoFields(uploadedPhoto());
        String fields = ",\"extraLinks\":[{\"url\":\"%s\", \"memo\":\"%s\"}]";

        create(tvId, photo + fields.formatted(url + "x", memo)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("링크 주소가 너무 깁니다."));
        create(tvId, photo + fields.formatted(url, memo + "가")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("메모는 200자 이하로 입력해 주세요."));
        create(tvId, photo + fields.formatted(url, memo)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.extraLinks[0].url").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.extraLinks[0].memo").value(memo));
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    void 생성에서_추가_링크_메모의_금칙어를_거부한다() throws Exception {
        create(tvId, photoFields(uploadedPhoto()) + ","
                + "\"extraLinks\":[{\"url\":\"" + LINK + "\",\"memo\":\"FuCk\"}]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONTENT_NOT_ALLOWED"));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 수정에서_추가_링크_개수와_길이와_메모를_검증한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK, THIRD_LINK).getId();
        String[] tooMany = IntStream.range(0, 11).mapToObj(i -> SECOND_LINK).toArray(String[]::new);
        String url = SECOND_LINK + "?suffix=" + "x".repeat(500);
        String fields = "\"extraLinks\":[{\"url\":\"%s\", \"memo\":\"%s\"}]";

        update(id, extraLinks(tooMany)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("추가 링크는 10개까지 넣을 수 있습니다."));
        update(id, extraLinks(url)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("링크 주소가 너무 깁니다."));
        update(id, fields.formatted(SECOND_LINK, "가".repeat(201))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("메모는 200자 이하로 입력해 주세요."));
        update(id, fields.formatted(SECOND_LINK, "FuCk")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONTENT_NOT_ALLOWED"));
        update(id, "\"extraLinks\":[null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"));

        assertThat(reloadItem(id).getExtraLinks()).containsExactly(new ExtraLink(THIRD_LINK, null));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    void TV에_사진을_저장하고_같은_사진의_재사용을_막는다() throws Exception {
        String imageKey = uploadedPhoto();
        String photo = photoFields(imageKey);

        create(tvId, photo + ",\"tags\":[\" #영화 \"]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").value("https://view/" + imageKey))
                .andExpect(jsonPath("$.linkUrl").value(nullValue()))
                .andExpect(jsonPath("$.tags[0]").value("영화"));
        create(tvId, photo + LINK_FIELDS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_IMAGE_INVALID"));
        verify(imageService).isUploadedBy(member.getId(), imageKey);
        verifyNoInteractions(youTubeDataClient, youTubeOEmbedClient, gemini);
    }

    @Test
    void TV에서_링크_유무와_관계없이_하루_한도를_함께_사용한다() throws Exception {
        create(tvId, photoFields(uploadedPhoto())).andExpect(status().isCreated());
        for (int i = 0; i < 9; i++) {
            create(tvId, photoFields(uploadedPhoto("tv-" + i + ".jpg")) + LINK_FIELDS)
                    .andExpect(status().isCreated());
        }
        create(tvId, photoFields("images/test.jpg") + LINK_FIELDS)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_DAILY_LIMIT_EXCEEDED"));
        verify(youTubeDataClient, times(9)).hasAgeRestrictedVideo(List.of(VIDEO_ID));
        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void 비활성_TV로_사진_분석을_요청하면_400이고_AI를_부르지_않는다() throws Exception {
        deactivateTv();

        mockMvc.perform(post("/api/v1/images/analysis")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageKey\":\"%s\",\"furnitureTypeId\":%d}".formatted(uploadedPhoto(), tvId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IMAGE_ANALYSIS_UNSUPPORTED"));

        verify(gemini, never()).call(any(Prompt.class));
    }

    @Test
    void 활성_TV를_선택한_사진_분석은_TV_지침을_사용한다() throws Exception {
        analyzePhoto(tvId, """
                {"tags":["#드라마"],"searchQueries":["버릴 검색어"]}
                """)
                .andExpect(jsonPath("$.result.tags[0]").value("#드라마"))
                .andExpect(jsonPath("$.result.searchQueries").isEmpty())
                .andExpect(jsonPath("$.result.candidates").isEmpty());

        assertThat(photoAnalysisPrompt())
                .contains("TV에 기록하는 영상 콘텐츠 사진이다", "영화·드라마 포스터",
                        "제목이 보이지 않으면 추측하지 말고 장르와 분위기만 태그로 만든다.")
                .doesNotContain("candidates");
    }

    @Test
    void 자동_분석은_비활성_TV를_지침과_후보에서_뺀다() throws Exception {
        deactivateTv();

        analyzePhoto(null, """
                {"candidates":[{"furniture":"tv","tags":["드라마"],"searchQueries":[]}]}
                """)
                .andExpect(jsonPath("$.result.candidates").isEmpty());

        assertThat(photoAnalysisPrompt()).doesNotContain("- tv:");
    }

    @Test
    void 자동_분석은_활성_TV와_화장대를_후보로_저장하고_가구_ID를_채운다() throws Exception {
        Long vanityId = furnitureTypeRepository.findByCode("vanity").orElseThrow().getId();
        analyzePhoto(null, """
                {"candidates":[
                  {"furniture":"tv","tags":["드라마"],"searchQueries":["버릴 검색어"]},
                  {"furniture":"vanity","tags":["화장품"],"searchQueries":["버릴 검색어"]}
                ]}
                """)
                .andExpect(jsonPath("$.result.candidates.length()").value(2))
                .andExpect(jsonPath("$.result.candidates[0].furnitureCode").value("tv"))
                .andExpect(jsonPath("$.result.candidates[0].furnitureTypeId").value(tvId))
                .andExpect(jsonPath("$.result.candidates[0].tags[0]").value("#드라마"))
                .andExpect(jsonPath("$.result.candidates[0].searchQueries").isEmpty())
                .andExpect(jsonPath("$.result.candidates[1].furnitureCode").value("vanity"))
                .andExpect(jsonPath("$.result.candidates[1].furnitureTypeId").value(vanityId))
                .andExpect(jsonPath("$.result.candidates[1].tags[0]").value("#화장품"))
                .andExpect(jsonPath("$.result.candidates[1].searchQueries").isEmpty());

        assertThat(photoAnalysisPrompt())
                .contains("- tv: TV에 기록하는 영상 콘텐츠 사진이다")
                .contains("- vanity: 화장대에 기록하는 화장품·뷰티 제품 사진이다");
    }

    // 비활성 상태의 동작을 검증할 때만 TV를 끈다. 테스트 트랜잭션이 롤백한다.
    private void deactivateTv() {
        FurnitureType tv = furnitureTypeRepository.findById(tvId).orElseThrow();
        ReflectionTestUtils.setField(tv, "status", CatalogStatus.INACTIVE);
        furnitureTypeRepository.saveAndFlush(tv);
    }

    @Test
    void Data_API_결과가_없으면_oEmbed로_태그를_추천하고_금칙어를_제외한다() throws Exception {
        given(youTubeDataClient.findSnippet(VIDEO_ID)).willReturn(null);
        given(youTubeOEmbedClient.findMetadata(CANONICAL_LINK)).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new OEmbedResponse(TITLE, CHANNEL);
        });
        given(gemini.getOptions()).willReturn(ChatOptions.builder().build());
        given(gemini.call(any(Prompt.class))).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            Prompt prompt = call.getArgument(0);
            assertThat(prompt.getUserMessage().getMedia()).isEmpty();
            assertThat(prompt.getUserMessage().getText()).contains(TITLE, CHANNEL).doesNotContain(CANONICAL_LINK);
            assertThat(prompt.getUserMessage().getText()).doesNotContain("설명:", "업로더 태그:");
            assertThat(prompt.getSystemMessage().getText()).contains("근거가 없는 내용은 추측하지 않는다.");
            return new ChatResponse(List.of(new Generation(new AssistantMessage("""
                    {"tags":[" #씨발 ", "주제", "#주제", " #장르 ", "분위기", "네 번째"]}
                    """))));
        });
        double before = geminiCallCount();

        preview(bearer, LINK)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.title").value(TITLE))
                .andExpect(jsonPath("$.channel").value(CHANNEL))
                .andExpect(jsonPath("$.thumbnailUrl").value(THUMBNAIL))
                .andExpect(jsonPath("$.tags.length()").value(3))
                .andExpect(jsonPath("$.tags[0]").value("#주제"))
                .andExpect(jsonPath("$.tags[1]").value("#장르"))
                .andExpect(jsonPath("$.tags[2]").value("#분위기"));

        verify(youTubeDataClient).findSnippet(VIDEO_ID);
        verify(youTubeOEmbedClient).findMetadata(CANONICAL_LINK);
        assertThat(geminiCallCount()).isEqualTo(before + 1);
    }

    @Test
    void Data_API가_가져온_설명_1000자와_업로더_태그_10개로_추천한다() throws Exception {
        String hashtags = "#nctwish #리쿠 #kpop ";
        String prefix = hashtags + "가".repeat(999 - hashtags.length()) + "🎵";
        String overflow = "#제외될해시태그";
        List<String> uploaderTags = IntStream.rangeClosed(1, 11).mapToObj(i -> "업로더-" + i).toList();
        given(youTubeDataClient.findSnippet(VIDEO_ID))
                .willReturn(new VideoSnippet("???", CHANNEL, prefix + overflow, uploaderTags, false));
        given(gemini.getOptions()).willReturn(ChatOptions.builder().build());
        given(gemini.call(any(Prompt.class))).willAnswer(call -> {
            Prompt prompt = call.getArgument(0);
            assertThat(prompt.getUserMessage().getText())
                    .contains("제목: ???", "채널명: " + CHANNEL, "설명: " + prefix + "\n",
                            "업로더 태그: " + String.join(", ", uploaderTags.subList(0, 10)))
                    .doesNotContain(overflow, "업로더-11");
            assertThat(prompt.getSystemMessage().getText())
                    .contains("설명의 해시태그와 업로더 태그를 우선 참고한다", "제목이 의미 없으면");
            return new ChatResponse(List.of(new Generation(new AssistantMessage("""
                    {"tags":["#nctwish","#리쿠","#kpop"]}
                    """))));
        });

        preview(bearer, LINK)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.title").value("???"))
                .andExpect(jsonPath("$.channel").value(CHANNEL))
                .andExpect(jsonPath("$.thumbnailUrl").value(THUMBNAIL))
                .andExpect(jsonPath("$.tags[0]").value("#nctwish"))
                .andExpect(jsonPath("$.description").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.uploaderTags").doesNotHaveJsonPath());

        verifyNoInteractions(youTubeOEmbedClient);
    }

    @Test
    void 연령_제한_영상은_링크_미리보기에서_거부하고_Gemini를_호출하지_않는다() throws Exception {
        given(youTubeDataClient.findSnippet(VIDEO_ID))
                .willReturn(new VideoSnippet(TITLE, CHANNEL, "설명", List.of("태그"), true));

        preview(bearer, LINK)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_AGE_RESTRICTED"))
                .andExpect(jsonPath("$.message").value("연령 제한이 있는 영상은 기록할 수 없어요."));

        verify(youTubeDataClient).findSnippet(VIDEO_ID);
        verifyNoInteractions(youTubeOEmbedClient, gemini);
    }

    @Test
    void oEmbed가_실패하면_제목과_채널_없이_미리보기를_반환한다() throws Exception {
        preview(bearer, LINK)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.title").value(nullValue()))
                .andExpect(jsonPath("$.channel").value(nullValue()))
                .andExpect(jsonPath("$.thumbnailUrl").value(THUMBNAIL))
                .andExpect(jsonPath("$.tags").isEmpty());

        verify(youTubeOEmbedClient).findMetadata(CANONICAL_LINK);
        verifyNoInteractions(gemini);
    }

    @Test
    void Gemini가_실패하면_태그_없이_미리보기를_반환한다() throws Exception {
        given(youTubeOEmbedClient.findMetadata(CANONICAL_LINK)).willReturn(new OEmbedResponse(TITLE, CHANNEL));
        given(gemini.getOptions()).willReturn(ChatOptions.builder().build());
        given(gemini.call(any(Prompt.class))).willThrow(new IllegalStateException("Gemini 오류"));
        double before = geminiCallCount();

        preview(bearer, LINK)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(TITLE))
                .andExpect(jsonPath("$.channel").value(CHANNEL))
                .andExpect(jsonPath("$.tags").isEmpty());

        verify(gemini).call(any(Prompt.class));
        assertThat(geminiCallCount()).isEqualTo(before + 1);
    }

    @Test
    void 링크_미리보기는_유튜브_영상_주소만_받는다() throws Exception {
        preview(bearer, "https://example.org/video")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"));

        verifyNoInteractions(youTubeDataClient, youTubeOEmbedClient, gemini);
    }

    @Test
    void 링크_미리보기는_회원별로_하루_30회까지_호출한다() throws Exception {
        for (int i = 0; i < 30; i++) {
            preview(bearer, LINK).andExpect(status().isOk());
        }
        preview(bearer, LINK)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_PREVIEW_LIMIT_EXCEEDED"));
        Member other = memberRepository.save(
                Member.create("user_" + UUID.randomUUID().toString().substring(0, 8), "다른 토글러"));
        preview("Bearer " + jwtTokenProvider.createAccessToken(other.getId()), LINK).andExpect(status().isOk());

        verify(youTubeOEmbedClient, times(31)).findMetadata(CANONICAL_LINK);
        verifyNoInteractions(gemini);
    }

    @Test
    void 링크_미리보기는_인증이_필요하다() throws Exception {
        mockMvc.perform(post("/api/v1/items/link-preview").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"%s\"}".formatted(LINK)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(youTubeDataClient, youTubeOEmbedClient, gemini);
    }

    private String uploadedPhoto() {
        return uploadedPhoto("tv.jpg");
    }

    private String uploadedPhoto(String fileName) {
        String imageKey = "images/" + member.getId() + "/" + fileName;
        given(imageService.isUploadedBy(member.getId(), imageKey)).willReturn(true);
        given(imageService.createViewUrl(imageKey)).willReturn("https://view/" + imageKey);
        return imageKey;
    }

    private String photoFields(String imageKey) {
        return ",\"imageKey\":\"%s\"".formatted(imageKey);
    }

    private ResultActions analyzePhoto(Long furnitureTypeId, String modelJson) throws Exception {
        String imageKey = uploadedPhoto();
        given(gemini.getOptions()).willReturn(ChatOptions.builder().build());
        given(gemini.call(any(Prompt.class))).willReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage(modelJson)))));
        String furniture = furnitureTypeId == null ? "" : ",\"furnitureTypeId\":" + furnitureTypeId;

        String body = mockMvc.perform(post("/api/v1/images/analysis")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageKey\":\"%s\"%s}".formatted(imageKey, furniture)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.analysisId");
        // 통합 테스트는 롤백되므로 커밋 후 실행되는 워커를 직접 호출한다.
        imageAnalysisWorker.analyze(id.longValue());

        return mockMvc.perform(get("/api/v1/images/analysis/{analysisId}", id)
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    private String photoAnalysisPrompt() {
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(gemini).call(prompt.capture());
        return prompt.getValue().getUserMessage().getText();
    }

    private double geminiCallCount() {
        return registry.get("external.api.calls").tags("provider", "gemini", "api", "generateContent")
                .counter().count();
    }

    private ResultActions preview(String authorization, String url) throws Exception {
        return mockMvc.perform(post("/api/v1/items/link-preview")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"%s\"}".formatted(url)));
    }

    private Item storePhotoItem(Long furnitureTypeId, String linkUrl, String... extraUrls) {
        Item item = Item.record(member, furnitureTypeRepository.findById(furnitureTypeId).orElseThrow(),
                LocalDate.of(2026, 1, 1), uploadedPhoto(), "기존 메모", ItemVisibility.PUBLIC);
        if (linkUrl != null) {
            item.attachYouTubeLink(YouTubeLink.parse(linkUrl), TITLE);
        }
        item.replaceExtraLinks(Arrays.stream(extraUrls).map(url -> new ExtraLink(url, null)).toList());
        return itemRepository.saveAndFlush(item);
    }

    private Item reloadItem(Long id) {
        if (TestTransaction.isActive()) {
            entityManager.flush();
            entityManager.clear();
        }
        return itemRepository.findById(id).orElseThrow();
    }

    private String extraLinks(String... urls) {
        return Arrays.stream(urls)
                .map(url -> "{\"url\":\"" + url + "\"}")
                .collect(Collectors.joining(",", "\"extraLinks\":[", "]"));
    }

    private ResultActions update(Long itemId, String fields) throws Exception {
        return update(bearer, itemId, fields);
    }

    private ResultActions update(String authorization, Long itemId, String fields) throws Exception {
        return mockMvc.perform(patch("/api/v1/items/{id}", itemId)
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{" + fields + "}"));
    }

    private ResultActions create(Long furnitureTypeId, String fields) throws Exception {
        return mockMvc.perform(post("/api/v1/items")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"furnitureTypeId\":%d%s}".formatted(furnitureTypeId, fields)));
    }
}
