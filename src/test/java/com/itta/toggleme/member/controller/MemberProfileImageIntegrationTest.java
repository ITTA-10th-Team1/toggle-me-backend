package com.itta.toggleme.member.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.ConsentFixtures;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.member.service.MemberService;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.repository.RoomFloorRepository;
import com.itta.toggleme.room.repository.RoomFurnitureRepository;
import com.itta.toggleme.room.repository.RoomRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
class MemberProfileImageIntegrationTest {

    private static final String ME = "/api/v1/members/me";
    private static final String PROFILE_IMAGE = ME + "/profile-image";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private ConsentService consentService;
    @Autowired private MemberService memberService;
    @Autowired private ItemRepository itemRepository;
    @Autowired private FurnitureTypeRepository furnitureTypeRepository;
    @Autowired private RoomFurnitureRepository roomFurnitureRepository;
    @Autowired private RoomFloorRepository roomFloorRepository;
    @Autowired private RoomRepository roomRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ImageService imageService;

    private final List<Long> memberIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        given(imageService.createViewUrl(anyString())).willAnswer(call -> viewUrl(call.getArgument(0)));
    }

    @AfterEach
    void cleanUp() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (Long memberId : memberIds) {
                itemRepository.deleteAllByMemberId(memberId);
                roomFurnitureRepository.deleteAllByOwnerId(memberId);
                roomFloorRepository.deleteAllByOwnerId(memberId);
                roomRepository.deleteAllByOwnerId(memberId);
                memberRepository.deleteMemberById(memberId);
            }
        });
    }

    @Test
    void 게스트도_프로필_사진을_설정하고_자신의_회원_응답에서_볼_수_있다() throws Exception {
        Member guest = saveMember(true);
        String key = uploadedImage(guest, "profile.jpg");

        updateImage(guest, key).andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(guest.getId()))
                .andExpect(jsonPath("$.loginType").value("GUEST"))
                .andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
        getMe(guest).andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
        mockMvc.perform(authenticated(patch(ME + "/profile"), guest).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"handle\":\"%s\",\"nickname\":\"새 닉네임\"}".formatted(guest.getHandle())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
        mockMvc.perform(authenticated(patch(ME + "/nickname"), guest).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"다른 닉네임\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
    }

    @Test
    void 타인의_키와_업로드하지_않은_키를_거부하고_현재_사진을_보존한다() throws Exception {
        Member member = saveMember(false);
        Member other = saveMember(false);
        String key = uploadedImage(member, "keep.jpg");
        updateImage(member, key).andExpect(status().isOk());

        for (String invalidKey : List.of(uploadedImage(other, "other.jpg"), imageKey(member, "missing.jpg"))) {
            updateImage(member, invalidKey).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MEMBER_PROFILE_IMAGE_INVALID"));
        }
        getMe(member).andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
        verify(imageService, never()).delete(anyString());
    }

    @Test
    void 기록과_자신이나_다른_회원의_프로필은_같은_사진을_사용할_수_없다() throws Exception {
        Member member = saveMemberWithRoom();
        Member other = saveMember(false);
        String itemKey = uploadedImage(member, "item.jpg");
        String profileKey = uploadedImage(member, "profile.jpg");
        String otherKey = uploadedImage(other, "other.jpg");
        Long fridgeId = fridgeId();
        createItem(member, itemKey, fridgeId).andExpect(status().isCreated());

        updateImage(member, itemKey).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_PROFILE_IMAGE_INVALID"));
        updateImage(member, profileKey).andExpect(status().isOk());
        updateImage(other, otherKey).andExpect(status().isOk());
        for (String key : List.of(profileKey, otherKey)) {
            createItem(member, key, fridgeId).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ITEM_IMAGE_INVALID"));
            assertThat(itemRepository.existsByImageKey(key)).isFalse();
        }
        verify(imageService).isUploadedBy(member.getId(), otherKey);
    }

    @Test
    void 기록_사전_확인_뒤_프로필에_연결된_객체는_저장하지_않는다() throws Exception {
        Member member = saveMemberWithRoom();
        String key = uploadedImage(member, "race.jpg");
        Long fridgeId = fridgeId();
        CountDownLatch itemPrechecked = new CountDownLatch(1);
        CountDownLatch finishProfileChange = new CountDownLatch(1);
        given(imageService.createViewUrl(key)).willAnswer(call -> {
            if (itemPrechecked.getCount() > 0) {
                itemPrechecked.countDown();
                assertThat(finishProfileChange.await(10, TimeUnit.SECONDS)).isTrue();
            }
            return viewUrl(key);
        });

        try (var executor = Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> createItem(member, key, fridgeId).andReturn());
            try {
                assertThat(itemPrechecked.await(10, TimeUnit.SECONDS)).isTrue();
                updateImage(member, key).andExpect(status().isOk());
            } finally {
                finishProfileChange.countDown();
            }
            var response = result.get(10, TimeUnit.SECONDS);
            status().isBadRequest().match(response);
            jsonPath("$.code").value("ITEM_IMAGE_INVALID").match(response);
        }
        assertThat(itemRepository.existsByImageKey(key)).isFalse();
    }

    @Test
    void 다른_회원의_공개_프로필에서_사진을_볼_수_있다() throws Exception {
        Member owner = saveMemberWithRoom();
        Member viewer = saveMember(false);
        String key = uploadedImage(owner, "profile.jpg");
        var profile = authenticated(get("/api/v1/members/{handle}", owner.getHandle()), viewer);
        mockMvc.perform(profile).andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(nullValue()));

        updateImage(owner, key).andExpect(status().isOk());
        mockMvc.perform(profile).andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
    }

    @Test
    void 같은_키는_유지하고_교체나_삭제는_DB_커밋_뒤에_객체를_지운다() throws Exception {
        Member member = saveMember(false);
        String first = uploadedImage(member, "first.jpg");
        String second = uploadedImage(member, "second.jpg");
        verifyCommittedKeyWhenDeleting(member, first, second);
        verifyCommittedKeyWhenDeleting(member, second, null);

        updateImage(member, first).andExpect(status().isOk());
        updateImage(member, first).andExpect(status().isOk());
        verify(imageService, never()).delete(anyString());

        updateImage(member, second).andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(viewUrl(second)));
        verify(imageService).delete(first);
        mockMvc.perform(authenticated(delete(PROFILE_IMAGE), member)).andExpect(status().isNoContent());
        getMe(member).andExpect(jsonPath("$.profileImageUrl").value(nullValue()));
        mockMvc.perform(authenticated(delete(PROFILE_IMAGE), member)).andExpect(status().isNoContent());
        verify(imageService).delete(second);
    }

    @Test
    void DB가_롤백되면_사진을_지우지_않는다() throws Exception {
        Member member = saveMember(false);
        String key = uploadedImage(member, "profile.jpg");
        updateImage(member, key).andExpect(status().isOk());

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            memberService.deleteProfileImage(member.getId());
            status.setRollbackOnly();
        });

        verify(imageService, never()).delete(key);
        getMe(member).andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
    }

    @Test
    void 사진_정리_전에_다시_연결된_객체는_지우지_않는다() throws Exception {
        Member member = saveMember(false);
        String key = uploadedImage(member, "profile.jpg");
        updateImage(member, key).andExpect(status().isOk());

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            // 먼저 등록한 콜백으로 DB 커밋과 S3 정리 사이에 들어오는 재설정 요청을 재현한다.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    newTransaction().executeWithoutResult(tx -> memberService.updateProfileImage(member.getId(), key));
                }
            });
            memberService.deleteProfileImage(member.getId());
        });

        verify(imageService, never()).delete(key);
        getMe(member).andExpect(jsonPath("$.profileImageUrl").value(viewUrl(key)));
    }

    @Test
    void 보기_URL_발급에_실패하면_이전_사진을_유지한다() throws Exception {
        Member member = saveMember(false);
        String first = uploadedImage(member, "first.jpg");
        String second = uploadedImage(member, "second.jpg");
        updateImage(member, first).andExpect(status().isOk());
        given(imageService.createViewUrl(second)).willThrow(new IllegalStateException("보기 URL 발급 실패"));

        updateImage(member, second).andExpect(status().isInternalServerError());

        verify(imageService, never()).delete(anyString());
        getMe(member).andExpect(jsonPath("$.profileImageUrl").value(viewUrl(first)));
    }

    @Test
    void S3_객체_삭제가_실패해도_프로필의_사진은_삭제된다() throws Exception {
        Member member = saveMember(false);
        String key = uploadedImage(member, "profile.jpg");
        updateImage(member, key).andExpect(status().isOk());
        doThrow(new IllegalStateException("S3 down")).when(imageService).delete(key);

        mockMvc.perform(authenticated(delete(PROFILE_IMAGE), member)).andExpect(status().isNoContent());

        verify(imageService).delete(key);
        getMe(member).andExpect(jsonPath("$.profileImageUrl").value(nullValue()));
    }

    @Test
    void 정지_회원은_프로필_사진을_변경할_수_없다() throws Exception {
        Member member = saveMember(false);
        member.suspend();
        memberRepository.save(member);

        updateImage(member, imageKey(member, "profile.jpg")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"));
        mockMvc.perform(authenticated(delete(PROFILE_IMAGE), member)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"));
        verify(imageService, never()).delete(anyString());
    }

    @Test
    void 프로필_사진_변경에는_인증이_필요하다() throws Exception {
        mockMvc.perform(put(PROFILE_IMAGE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageKey\":\"images/1/profile.jpg\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(PROFILE_IMAGE)).andExpect(status().isUnauthorized());
    }

    @Test
    void 이미지_키는_빈_문자열이거나_500자를_넘을_수_없다() throws Exception {
        Member member = saveMember(false);
        for (String key : List.of(" ", "a".repeat(501))) {
            updateImage(member, key).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"));
        }
    }

    private void verifyCommittedKeyWhenDeleting(Member member, String deletedKey, String expectedKey) {
        doAnswer(call -> {
            String committedKey = newTransaction().execute(status -> jdbcTemplate.queryForObject(
                    "select profile_object_key from member where id = ?", String.class, member.getId()));
            assertThat(committedKey).isEqualTo(expectedKey);
            return null;
        }).when(imageService).delete(deletedKey);
    }

    private TransactionTemplate newTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction;
    }

    private Member saveMember(boolean guest) {
        String handle = "photo_" + UUID.randomUUID().toString().substring(0, 8);
        Member member = memberRepository.save(guest ? Member.createGuest(handle, "게스트") : Member.create(handle, "회원"));
        memberIds.add(member.getId());
        return member;
    }

    private Member saveMemberWithRoom() {
        Member member = saveMember(false);
        ConsentFixtures.agreeRequired(consentService, member.getId());
        memberService.updateProfile(member.getId(), member.getHandle(), member.getNickname());
        memberService.completeOnboarding(member.getId());
        return member;
    }

    private Long fridgeId() {
        return furnitureTypeRepository.findByCode("fridge").orElseThrow().getId();
    }

    private String uploadedImage(Member owner, String name) {
        String key = imageKey(owner, name);
        given(imageService.isUploadedBy(owner.getId(), key)).willReturn(true);
        return key;
    }

    private String imageKey(Member member, String name) {
        return "images/" + member.getId() + "/" + name;
    }

    private String viewUrl(String key) {
        return "https://view/" + key;
    }

    private ResultActions updateImage(Member member, String key) throws Exception {
        return mockMvc.perform(authenticated(put(PROFILE_IMAGE), member).contentType(MediaType.APPLICATION_JSON)
                .content("{\"imageKey\":\"%s\"}".formatted(key)));
    }

    private ResultActions getMe(Member member) throws Exception {
        return mockMvc.perform(authenticated(get(ME), member)).andExpect(status().isOk());
    }

    private ResultActions createItem(Member member, String key, Long furnitureTypeId) throws Exception {
        return mockMvc.perform(authenticated(post("/api/v1/items"), member).contentType(MediaType.APPLICATION_JSON)
                .content("{\"imageKey\":\"%s\",\"furnitureTypeId\":%d}".formatted(key, furnitureTypeId)));
    }

    private MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request, Member member) {
        return request.header("Authorization", "Bearer " + jwtTokenProvider.createAccessToken(member.getId()));
    }
}
