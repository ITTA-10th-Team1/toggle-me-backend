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
                .andExpect(jsonPath("$.linkUrls[0]").value(CANONICAL_LINK))
                .andExpect(jsonPath("$.linkTitle").value(nullValue()))
                .andExpect(jsonPath("$.imageUrl").value(imageUrl))
                .andExpect(jsonPath("$.tags[0]").value("영상"))
                .andExpect(jsonPath("$.analysisId").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(created, "$.id");

        Item item = reloadItem(id.longValue());
        assertThat(item.getLinkUrls()).containsExactly(CANONICAL_LINK);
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
                .andExpect(jsonPath("$.linkUrls[0]").value(CANONICAL_LINK));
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

        create(tvId, photoFields(imageKey) + "," + linkUrls(LINK, SECOND_LINK))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_AGE_RESTRICTED"))
                .andExpect(jsonPath("$.message").value("연령 제한이 있는 영상은 기록할 수 없어요."));

        assertThat(itemRepository.count()).isEqualTo(before);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(VIDEO_ID, SECOND_VIDEO_ID));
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
                .andExpect(jsonPath("$.linkUrls[0]").value(CANONICAL_LINK))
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
    void 여러_링크를_보낸_순서대로_저장한다() throws Exception {
        String response = create(tvId, photoFields(uploadedPhoto()) + "," + linkUrls(SECOND_LINK, LINK, THIRD_LINK))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(SECOND_LINK))
                .andExpect(jsonPath("$.linkUrls").value(contains(SECOND_LINK, CANONICAL_LINK, THIRD_LINK)))
                .andReturn().getResponse().getContentAsString();

        Number id = JsonPath.read(response, "$.id");
        assertThat(reloadItem(id.longValue()).getLinkUrls()).containsExactly(SECOND_LINK, CANONICAL_LINK, THIRD_LINK);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID, VIDEO_ID, THIRD_VIDEO_ID));
    }

    @Test
    void 목록과_단일_링크를_함께_보내면_목록을_쓴다() throws Exception {
        create(tvId, photoFields(uploadedPhoto()) + LINK_FIELDS + "," + linkUrls(SECOND_LINK))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrl").value(SECOND_LINK))
                .andExpect(jsonPath("$.linkUrls").value(contains(SECOND_LINK)));

        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID));
    }

    @Test
    void 링크_열_개는_저장하고_열한_개는_거부한다() throws Exception {
        String[] urls = IntStream.range(0, 11).mapToObj(i -> "https://youtu.be/video%06d".formatted(i))
                .toArray(String[]::new);
        String[] ten = Arrays.copyOf(urls, 10);

        create(tvId, photoFields(uploadedPhoto()) + "," + linkUrls(ten))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrls.length()").value(10));
        create(tvId, photoFields(uploadedPhoto("another.jpg")) + "," + linkUrls(urls))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("링크는 10개까지 넣을 수 있습니다."));
    }

    @Test
    void 같은_영상의_주소가_여러_개면_첫_주소만_남긴다() throws Exception {
        String sameVideoOtherUrl = "https://youtu.be/" + SECOND_VIDEO_ID;

        String response = create(tvId,
                photoFields(uploadedPhoto()) + "," + linkUrls(SECOND_LINK, LINK, sameVideoOtherUrl))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.linkUrls").value(contains(SECOND_LINK, CANONICAL_LINK)))
                .andReturn().getResponse().getContentAsString();

        Number id = JsonPath.read(response, "$.id");
        assertThat(reloadItem(id.longValue()).getLinkUrls()).containsExactly(SECOND_LINK, CANONICAL_LINK);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID, VIDEO_ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\" \"", "\"https://example.org/video\""})
    void 목록에_유튜브_링크가_아닌_값이_하나라도_있으면_기록하지_않는다(String invalid) throws Exception {
        long before = itemRepository.count();

        create(tvId, photoFields(uploadedPhoto()) + ",\"linkUrls\":[\"" + LINK + "\"," + invalid + "]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"));

        assertThat(itemRepository.count()).isEqualTo(before);
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 링크를_추가하고_지우고_순서를_바꾸고_전부_비운다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();

        update(id, linkUrls(LINK, SECOND_LINK)).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrls").value(contains(CANONICAL_LINK, SECOND_LINK)));
        assertThat(reloadItem(id).getLinkUrls()).containsExactly(CANONICAL_LINK, SECOND_LINK);

        update(id, linkUrls(SECOND_LINK, LINK)).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrl").value(SECOND_LINK));
        Item reordered = reloadItem(id);
        assertThat(reordered.getLinkUrls()).containsExactly(SECOND_LINK, CANONICAL_LINK);
        assertThat(reordered.getLinkUrl()).isEqualTo(SECOND_LINK);
        assertThat(reordered.getLinkThumbnailUrl())
                .isEqualTo("https://i.ytimg.com/vi/" + SECOND_VIDEO_ID + "/hqdefault.jpg");

        update(id, linkUrls(SECOND_LINK)).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrls").value(contains(SECOND_LINK)));
        assertThat(reloadItem(id).getLinkUrls()).containsExactly(SECOND_LINK);

        update(id, linkUrls()).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrl").value(nullValue()))
                .andExpect(jsonPath("$.linkUrls").isEmpty());
        assertThat(reloadItem(id).getLinkUrls()).isEmpty();
        assertThat(jdbcTemplate.queryForObject("""
                select link_urls is null and link_url is null and link_title is null and link_thumbnail_url is null
                from item where id = ?
                """, Boolean.class, id)).isTrue();
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 링크를_보내지_않으면_목록은_유지하고_유튜브를_호출하지_않는다() throws Exception {
        Long id = storePhotoItem(tvId, LINK, SECOND_LINK).getId();

        update(id, "\"memo\":\"새 메모\",\"visibility\":\"PRIVATE\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrls").value(contains(CANONICAL_LINK, SECOND_LINK)));
        update(id, "\"linkUrls\":null").andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrls").value(contains(CANONICAL_LINK, SECOND_LINK)));

        Item item = reloadItem(id);
        assertThat(item.getLinkUrls()).containsExactly(CANONICAL_LINK, SECOND_LINK);
        assertThat(item.getMemo()).isEqualTo("새 메모");
        assertThat(item.getVisibility()).isEqualTo(ItemVisibility.PRIVATE);
        verifyNoInteractions(youTubeDataClient, youTubeOEmbedClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 수정할_때_새_영상_ID만_트랜잭션_밖에서_확인한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();
        List<String> newIds = List.of(SECOND_VIDEO_ID, THIRD_VIDEO_ID);
        given(youTubeDataClient.hasAgeRestrictedVideo(newIds)).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return false;
        });

        String sameVideoOtherUrl = "https://www.youtube.com/shorts/" + VIDEO_ID;
        update(id, linkUrls(SECOND_LINK, sameVideoOtherUrl, THIRD_LINK)).andExpect(status().isOk());

        verify(youTubeDataClient).hasAgeRestrictedVideo(newIds);
        verifyNoMoreInteractions(youTubeDataClient);
        assertThat(reloadItem(id).getLinkUrls()).containsExactly(SECOND_LINK, sameVideoOtherUrl, THIRD_LINK);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 수정할_새_영상이_연령_제한이면_링크와_메모와_공개_여부를_유지한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID))).willReturn(true);

        update(id, linkUrls(SECOND_LINK, LINK) + ",\"memo\":\"새 메모\",\"visibility\":\"PRIVATE\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_AGE_RESTRICTED"));

        Item item = reloadItem(id);
        assertThat(item.getLinkUrls()).containsExactly(CANONICAL_LINK);
        assertThat(item.getMemo()).isEqualTo("기존 메모");
        assertThat(item.getVisibility()).isEqualTo(ItemVisibility.PUBLIC);
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void TV가_아닌_기록의_수정은_빈_목록만_허용한다() throws Exception {
        Long fridgeId = furnitureTypeRepository.findByCode("fridge").orElseThrow().getId();
        Long id = storePhotoItem(fridgeId).getId();

        update(id, linkUrls(LINK)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_NOT_ALLOWED"));
        update(id, linkUrls()).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrls").isEmpty());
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
            update(otherBearer, item.getId(), linkUrls(SECOND_LINK)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        } finally {
            memberRepository.delete(other);
        }

        item.hide(ItemHiddenReason.CHILD_SAFETY);
        itemRepository.saveAndFlush(item);
        update(item.getId(), linkUrls(SECOND_LINK)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 유튜브_확인_중_격리된_기록은_저장_직전에_거부한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();
        given(youTubeDataClient.hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID))).willAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            jdbcTemplate.update("update item set hidden_reason = 'CHILD_SAFETY' where id = ?", id);
            return false;
        });

        update(id, linkUrls(SECOND_LINK)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));

        Item item = reloadItem(id);
        assertThat(item.isQuarantined()).isTrue();
        assertThat(item.getLinkUrls()).containsExactly(CANONICAL_LINK);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 링크를_한_칸에만_저장한_옛_기록에_링크를_추가하고_첫_링크는_둔_채_순서를_바꾼다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();
        jdbcTemplate.update("update item set link_urls = null, link_title = ? where id = ?", TITLE, id);

        update(id, linkUrls(LINK, SECOND_LINK, THIRD_LINK)).andExpect(status().isOk())
                .andExpect(jsonPath("$.linkUrls").value(contains(CANONICAL_LINK, SECOND_LINK, THIRD_LINK)))
                .andExpect(jsonPath("$.linkTitle").value(TITLE));
        update(id, linkUrls(LINK, THIRD_LINK, SECOND_LINK)).andExpect(status().isOk());

        assertThat(reloadItem(id).getLinkUrls()).containsExactly(CANONICAL_LINK, THIRD_LINK, SECOND_LINK);
        // 옛 기록에 이미 있던 영상은 다시 확인하지 않는다
        verify(youTubeDataClient).hasAgeRestrictedVideo(List.of(SECOND_VIDEO_ID, THIRD_VIDEO_ID));
        verifyNoMoreInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 사진_없는_옛_기록에서는_마지막_링크를_지울_수_없다() throws Exception {
        Item legacy = Item.recordLink(member, furnitureTypeRepository.findById(tvId).orElseThrow(),
                LocalDate.of(2026, 1, 1), YouTubeLink.parse(LINK), TITLE, null, ItemVisibility.PUBLIC);
        Long id = itemRepository.saveAndFlush(legacy).getId();

        update(id, linkUrls()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_MEDIA_INVALID"));

        assertThat(reloadItem(id).getLinkUrls()).containsExactly(CANONICAL_LINK);
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 생성과_수정에서_너무_긴_링크를_거부한다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();
        String links = linkUrls(LINK + "&suffix=" + "x".repeat(500));

        create(tvId, photoFields(uploadedPhoto("new.jpg")) + "," + links).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("링크 주소가 너무 깁니다."));
        update(id, links).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("링크 주소가 너무 깁니다."));
        verifyNoInteractions(youTubeDataClient);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 수정_요청에_잘못된_값이_있으면_유튜브를_호출하지_않는다() throws Exception {
        Long id = storePhotoItem(tvId, LINK).getId();
        String[] tooMany = IntStream.range(0, 11).mapToObj(i -> LINK).toArray(String[]::new);

        update(id, linkUrls(tooMany)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].reason").value("링크는 10개까지 넣을 수 있습니다."));
        update(id, linkUrls(SECOND_LINK, "https://example.org/video")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_LINK_INVALID"));
        update(id, linkUrls(SECOND_LINK) + ",\"memo\":\"FuCk\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONTENT_NOT_ALLOWED"));

        assertThat(reloadItem(id).getLinkUrls()).containsExactly(CANONICAL_LINK);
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

    private Item storePhotoItem(Long furnitureTypeId, String... urls) {
        Item item = Item.record(member, furnitureTypeRepository.findById(furnitureTypeId).orElseThrow(),
                LocalDate.of(2026, 1, 1), uploadedPhoto(), "기존 메모", ItemVisibility.PUBLIC);
        item.replaceLinks(Arrays.stream(urls).map(YouTubeLink::parse).toList());
        return itemRepository.saveAndFlush(item);
    }

    private Item reloadItem(Long id) {
        if (TestTransaction.isActive()) {
            entityManager.flush();
            entityManager.clear();
        }
        return itemRepository.findById(id).orElseThrow();
    }

    private String linkUrls(String... urls) {
        return Arrays.stream(urls)
                .map(url -> "\"" + url + "\"")
                .collect(Collectors.joining(",", "\"linkUrls\":[", "]"));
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
