package com.itta.toggleme.report.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoOAuthClient;
import com.itta.toggleme.auth.client.KakaoUserInfo;
import com.itta.toggleme.auth.service.TokenService;
import com.itta.toggleme.follow.repository.FollowRepository;
import com.itta.toggleme.global.security.JwtTokenProvider;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.domain.ExtraLink;
import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.item.domain.YouTubeLink;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.ConsentFixtures;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.member.domain.SocialAccount;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.repository.SocialAccountRepository;
import com.itta.toggleme.room.repository.FurnitureTypeRepository;
import com.itta.toggleme.room.service.RoomService;
import com.jayway.jsonpath.JsonPath;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
        "admin.dashboard.username=moderator",
        "admin.dashboard.password=test-dashboard-password",
        "admin.metrics.username=scraper",
        "admin.metrics.password=test-scraper-password"
})
@AutoConfigureMockMvc
class ReportBlockIntegrationTest {

    private static final String MEMBERS = "/api/v1/members";
    private static final String ITEMS = "/api/v1/items";
    private static final String REPORTS = "/api/v1/reports";
    private static final String ADMIN = "/api/v1/admin";
    private static final String ADMIN_REPORTS = ADMIN + "/reports";
    private static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider jwtTokens;

    @Autowired
    private TokenService tokens;

    @Autowired
    private MemberRepository members;

    @Autowired
    private FollowRepository follows;

    @Autowired
    private LocalAccountRepository localAccounts;

    @Autowired
    private SocialAccountRepository socialAccounts;

    @Autowired
    private PasswordEncoder passwords;

    @Autowired
    private ConsentService consentService;

    @Autowired
    private RoomService rooms;

    @Autowired
    private FurnitureTypeRepository furnitureTypes;

    @Autowired
    private ItemRepository items;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MeterRegistry metrics;

    @MockitoBean
    private ImageService images;

    @MockitoBean
    private KakaoClient kakao;

    @MockitoBean
    private KakaoOAuthClient kakaoOAuth;

    private final List<Long> memberIds = new ArrayList<>();
    private Member owner;
    private Member viewer;
    private Long furnitureTypeId;

    @BeforeEach
    void setUp() {
        given(images.isUploadedBy(anyLong(), anyString())).willReturn(true);
        given(images.createViewUrl(anyString())).willReturn("https://view.example/photo.jpg");
        owner = member(true);
        viewer = member(true);
        furnitureTypeId = furnitureTypes.findByCode("mirror").orElseThrow().getId();
    }

    @AfterEach
    void cleanUp() {
        for (Long id : memberIds) {
            jdbc.update("delete from refresh_token where member_id = ?", id);
            jdbc.update("delete from local_account where member_id = ?", id);
            jdbc.update("delete from social_account where member_id = ?", id);
            jdbc.update("delete from follow where follower_id = ? or followee_id = ?", id, id);
            jdbc.update("delete from item where member_id = ?", id);
            deleteRoom(id);
            jdbc.update("delete from member where id = ?", id);
        }
    }

    @Test
    void 차단하면_양쪽_팔로우를_끊고_서로_볼_수_없으며_해제해도_팔로우는_돌아오지_않는다() throws Exception {
        follow(owner, viewer);
        follow(viewer, owner);
        String path = memberPath(viewer) + "/block";

        as(owner, put(memberPath(owner) + "/block")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BLOCK_SELF"));
        as(owner, put(path)).andExpect(status().isNoContent());
        as(owner, put(path)).andExpect(status().isNoContent());
        assertThat(follows.existsByFollowerIdAndFolloweeId(owner.getId(), viewer.getId())).isFalse();
        assertThat(follows.existsByFollowerIdAndFolloweeId(viewer.getId(), owner.getId())).isFalse();

        for (String suffix : List.of("", "/room", "/room/items?furnitureTypeId=" + furnitureTypeId)) {
            as(owner, get(memberPath(viewer) + suffix)).andExpect(status().isNotFound());
            as(viewer, get(memberPath(owner) + suffix)).andExpect(status().isNotFound());
        }
        as(owner, put(memberPath(viewer) + "/follow")).andExpect(status().isNotFound());
        as(viewer, put(memberPath(owner) + "/follow")).andExpect(status().isNotFound());
        assertSearchExcluded(owner, viewer);
        assertSearchExcluded(viewer, owner);
        as(owner, get(MEMBERS + "/me/blocks")).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].memberId").value(viewer.getId()))
                .andExpect(jsonPath("$[0].handle").value(viewer.getHandle()))
                .andExpect(jsonPath("$[0].nickname").value(viewer.getNickname()));

        as(owner, delete(path)).andExpect(status().isNoContent());
        as(owner, delete(path)).andExpect(status().isNoContent());
        as(owner, get(memberPath(viewer))).andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(false));
        as(owner, get(MEMBERS + "/me/blocks")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void 다른_회원의_팔로우_목록과_수에서도_조회자와_차단된_계정을_뺀다() throws Exception {
        Member third = member(true);
        for (Member contact : List.of(owner, viewer)) {
            follow(contact, third);
            follow(third, contact);
        }
        as(owner, put(memberPath(viewer) + "/block")).andExpect(status().isNoContent());

        for (Member observer : List.of(owner, viewer)) {
            as(observer, get(memberPath(third))).andExpect(jsonPath("$.followerCount").value(1))
                    .andExpect(jsonPath("$.followingCount").value(1));
            for (String list : List.of("/followers", "/following")) {
                as(observer, get(memberPath(third) + list)).andExpect(jsonPath("$.length()").value(1))
                        .andExpect(jsonPath("$[0].memberId").value(observer.getId()));
            }
        }
    }

    @Test
    void 자신과_자기_기록이나_볼_수_없는_대상은_신고할_수_없다() throws Exception {
        long itemId = createItem("PRIVATE");
        reportMember(owner, owner, "OTHER").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_SELF"));
        reportItem(owner, itemId, "OTHER").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_SELF"));
        reportItem(viewer, itemId, "OTHER").andExpect(status().isNotFound());
        Member withoutRoom = member(false);
        reportMember(viewer, withoutRoom, "OTHER").andExpect(status().isNotFound());
        as(owner, put(memberPath(viewer) + "/block")).andExpect(status().isNoContent());
        reportMember(viewer, owner, "OTHER").andExpect(status().isNotFound());
    }

    @Test
    void 다른_회원에게_보이지_않는_2층_기록은_신고할_수_없고_작성자에게_그대로_보인다() throws Exception {
        long itemId = createItem("PUBLIC");
        jdbc.update("update item set floor_number = 2 where id = ?", itemId);

        reportItem(viewer, itemId, "CHILD_SAFETY").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));

        assertThat(hiddenReason(itemId)).isNull();
        as(owner, get(ITEMS + "/" + itemId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.floorNumber").value(2));
    }

    @Test
    void 서로_다른_세_신고에서_숨기고_재신고만_허용하며_기각_후_대기_신고가_두_건이면_복구한다() throws Exception {
        long itemId = createItem("PUBLIC");
        Member second = member(true);
        Member third = member(true);
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        reportItem(viewer, itemId, "OTHER").andExpect(status().isNoContent());
        reportItem(second, itemId, "HATE").andExpect(status().isNoContent());
        assertRoomItems(viewer, 1);
        reportItem(third, itemId, "OTHER").andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("AUTO");
        assertRoomItems(viewer, 0);
        assertRoomItems(owner, 1);
        assertRoomTags(viewer, 0);
        assertRoomTags(owner, 1);
        reportItem(member(true), itemId, "OTHER").andExpect(status().isNotFound());
        reportItem(third, itemId, "OTHER").andExpect(status().isNoContent());

        admin(get(ADMIN_REPORTS).param("status", "PENDING").param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].target.imageUrl").value("https://view.example/photo.jpg"))
                .andExpect(jsonPath("$.content[0].target.memo").value("기록 메모"))
                .andExpect(jsonPath("$.content[0].target.tags[0]").value("산책"))
                .andExpect(jsonPath("$.content[0].target.handle").value(owner.getHandle()))
                .andExpect(jsonPath("$.content[0].reportCount").value(3))
                .andExpect(jsonPath("$.content[0].reasons.length()").value(3));

        long reportId = reportId(third);
        admin(post(ADMIN_REPORTS + "/" + reportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(reportId)).isEqualTo("DISMISSED");
        assertThat(hiddenReason(itemId)).isNull();
        assertRoomItems(viewer, 1);
    }

    @Test
    void 신고에는_신고당한_회원_번호가_남는다() throws Exception {
        long itemId = createItem("PUBLIC");
        Member second = member(true);
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        reportMember(second, owner, "OTHER").andExpect(status().isNoContent());

        assertThat(targetMemberId(viewer)).isEqualTo(owner.getId());
        assertThat(targetMemberId(second)).isEqualTo(owner.getId());
    }

    @Test
    void 관리자_신고_목록은_사진과_링크_각각의_이미지와_저장된_링크를_보여준다() throws Exception {
        long photoId = createItem("PUBLIC");
        YouTubeLink link = YouTubeLink.parse("https://youtu.be/dQw4w9WgXcQ");
        var tv = furnitureTypes.findByCode("tv").orElseThrow();
        Item item = Item.recordLink(owner, tv, LocalDate.now(SERVICE_ZONE), link, "영상 제목", null,
                ItemVisibility.PUBLIC);
        String firstExtraUrl = "https://www.youtube.com/watch?v=abcdefghijk";
        String secondExtraUrl = "https://www.youtube.com/shorts/lmnopqrstuv";
        item.replaceExtraLinks(List.of(new ExtraLink(firstExtraUrl, "다시 보기"), new ExtraLink(secondExtraUrl, null)));
        long linkId = items.save(item).getId();
        reportItem(viewer, photoId, "SPAM").andExpect(status().isNoContent());
        reportItem(viewer, linkId, "SPAM").andExpect(status().isNoContent());

        admin(get(ADMIN_REPORTS).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.targetId == %d)].target.imageUrl", photoId)
                        .value(contains("https://view.example/photo.jpg")))
                .andExpect(jsonPath("$.content[?(@.targetId == %d)].target.imageUrl", linkId)
                        .value(contains(link.thumbnailUrl())))
                .andExpect(jsonPath("$.content[?(@.targetId == %d)].target.linkUrl", linkId)
                        .value(contains(link.url())))
                .andExpect(jsonPath("$.content[?(@.targetId == %d)].target.extraLinks[*].url", linkId)
                        .value(contains(firstExtraUrl, secondExtraUrl)))
                .andExpect(jsonPath("$.content[?(@.targetId == %d)].target.extraLinks[*].memo", linkId)
                        .value(contains("다시 보기", null)));
    }

    @Test
    void 동시_중복_요청은_둘_다_204이고_신고와_카운터는_한_건만_남는다() throws Exception {
        long itemId = createItem("PUBLIC");
        var counter = metrics.counter("report.created", "reason", "SPAM");
        double before = counter.count();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> reportConcurrently(ready, start, itemId));
            var second = executor.submit(() -> reportConcurrently(ready, start, itemId));
            boolean readyInTime = ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            assertThat(readyInTime).isTrue();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(204);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(204);
        }
        assertThat(jdbc.queryForObject("select count(*) from report where reporter_id = ?", Long.class, viewer.getId()))
                .isEqualTo(1);
        assertThat(counter.count()).isEqualTo(before + 1);
    }

    @Test
    void 첫_신고가_아동_안전이면_한_건만으로도_기록을_격리한다() throws Exception {
        long itemId = createItem("PUBLIC");
        reportItem(viewer, itemId, "CHILD_SAFETY").andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("CHILD_SAFETY");
        assertRoomItems(owner, 0);
        admin(post(ADMIN_REPORTS + "/" + reportId(viewer) + "/dismiss")).andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isNull();
        assertRoomItems(owner, 1);
    }

    @Test
    void 기각_뒤에도_유효한_대기_신고가_세_건이면_자동_숨김을_유지한다() throws Exception {
        long itemId = createItem("PUBLIC");
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        reportItem(member(true), itemId, "SPAM").andExpect(status().isNoContent());
        reportItem(member(true), itemId, "OTHER").andExpect(status().isNoContent());
        admin(post(ADMIN + "/items/" + itemId + "/unhide")).andExpect(status().isNoContent());
        reportItem(member(true), itemId, "OTHER").andExpect(status().isNoContent());

        admin(post(ADMIN_REPORTS + "/" + reportId(viewer) + "/dismiss")).andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("AUTO");
        assertRoomItems(viewer, 0);
    }

    @Test
    void 아동_안전_신고는_즉시_격리하고_다른_신고를_기각해도_격리를_유지한다() throws Exception {
        long itemId = createItem("PUBLIC");
        Member childReporter = member(true);
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        reportItem(childReporter, itemId, "CHILD_SAFETY").andExpect(status().isNoContent());

        assertThat(hiddenReason(itemId)).isEqualTo("CHILD_SAFETY");
        assertRoomItems(viewer, 0);
        assertRoomItems(owner, 0);
        assertRoomTags(owner, 0);
        as(owner, get(ITEMS + "/" + itemId)).andExpect(status().isNotFound());
        as(owner, patch(ITEMS + "/" + itemId).content("""
                {"memo":"새 메모"}
                """)).andExpect(status().isNotFound());
        as(owner, get(ITEMS + "/all")).andExpect(jsonPath("$.length()").value(0));
        as(owner, get(ITEMS + "/feed").param("furnitureTypeId", furnitureTypeId.toString()).param("sort", "OLDEST"))
                .andExpect(jsonPath("$.length()").value(0));
        as(owner, get(ITEMS).param("furnitureTypeId", furnitureTypeId.toString())
                .param("date", LocalDate.now(SERVICE_ZONE).toString())).andExpect(jsonPath("$.length()").value(0));
        as(owner, get(ITEMS + "/calendar").param("furnitureTypeId", furnitureTypeId.toString())
                .param("month", YearMonth.now(SERVICE_ZONE).toString())).andExpect(jsonPath("$.length()").value(0));

        admin(post(ADMIN_REPORTS + "/" + reportId(viewer) + "/dismiss")).andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("CHILD_SAFETY");
        admin(post(ADMIN_REPORTS + "/" + reportId(childReporter) + "/hide")).andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("ADMIN_CHILD_SAFETY");
        assertRoomItems(owner, 0);
        admin(post(ADMIN + "/items/" + itemId + "/unhide")).andExpect(status().isNoContent());
        assertRoomItems(owner, 1);
        assertRoomItems(viewer, 1);
    }

    @Test
    void 관리자만_신고를_확정할_수_있고_기각해도_확정_숨김은_남는다() throws Exception {
        long itemId = createItem("PUBLIC");
        Member second = member(true);
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        reportItem(second, itemId, "OTHER").andExpect(status().isNoContent());
        long firstReport = reportId(viewer);
        long secondReport = reportId(second);
        String action = ADMIN_REPORTS + "/" + firstReport + "/hide";
        mvc.perform(get(ADMIN_REPORTS)).andExpect(status().isUnauthorized());
        mvc.perform(post(action)).andExpect(status().isUnauthorized());
        mvc.perform(post(ADMIN + "/items/" + itemId + "/unhide")).andExpect(status().isUnauthorized());
        mvc.perform(post(ADMIN + "/members/" + owner.getId() + "/unsuspend")).andExpect(status().isUnauthorized());
        mvc.perform(post(action).with(httpBasic("scraper", "test-scraper-password")))
                .andExpect(status().isForbidden());

        admin(post(action).header("Origin", "https://other.example")).andExpect(status().isForbidden());
        admin(post(action).header("Origin", "http://localhost")).andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("ADMIN");
        assertThat(reportStatus(firstReport)).isEqualTo("HIDDEN");
        assertThat(reportStatus(secondReport)).isEqualTo("HIDDEN");
        assertRoomItems(viewer, 0);
        assertRoomItems(owner, 1);
        admin(post(ADMIN_REPORTS + "/" + firstReport + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(firstReport)).isEqualTo("HIDDEN");
        assertThat(reportStatus(secondReport)).isEqualTo("HIDDEN");
        assertThat(hiddenReason(itemId)).isEqualTo("ADMIN");
        admin(post(ADMIN + "/items/" + itemId + "/unhide")).andExpect(status().isNoContent());
        assertRoomItems(viewer, 1);
    }

    @Test
    void 숨김_처리된_신고를_기각해도_신고와_대상_상태가_바뀌지_않는다() throws Exception {
        long itemId = createItem("PUBLIC");
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        long itemReportId = reportId(viewer);
        admin(post(ADMIN_REPORTS + "/" + itemReportId + "/hide")).andExpect(status().isNoContent());

        admin(post(ADMIN_REPORTS + "/" + itemReportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(itemReportId)).isEqualTo("HIDDEN");
        assertThat(hiddenReason(itemId)).isEqualTo("ADMIN");
        assertRoomItems(viewer, 0);

        Member memberReporter = member(true);
        reportMember(memberReporter, owner, "OTHER").andExpect(status().isNoContent());
        long memberReportId = reportId(memberReporter);
        admin(post(ADMIN_REPORTS + "/" + memberReportId + "/hide")).andExpect(status().isNoContent());

        admin(post(ADMIN_REPORTS + "/" + memberReportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(memberReportId)).isEqualTo("HIDDEN");
        assertThat(jdbc.queryForObject("select status from member where id = ?", String.class, owner.getId()))
                .isEqualTo("SUSPENDED");
        as(memberReporter, get(memberPath(owner))).andExpect(status().isNotFound());
    }

    @Test
    void 대기_신고_기각은_기존대로_동작하고_이미_기각된_신고를_다시_기각해도_상태가_유지된다() throws Exception {
        long itemId = createItem("PUBLIC");
        Member second = member(true);
        Member third = member(true);
        reportItem(viewer, itemId, "SPAM").andExpect(status().isNoContent());
        reportItem(second, itemId, "HATE").andExpect(status().isNoContent());
        reportItem(third, itemId, "OTHER").andExpect(status().isNoContent());
        assertThat(hiddenReason(itemId)).isEqualTo("AUTO");

        long itemReportId = reportId(third);
        admin(post(ADMIN_REPORTS + "/" + itemReportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(itemReportId)).isEqualTo("DISMISSED");
        assertThat(hiddenReason(itemId)).isNull();
        assertRoomItems(viewer, 1);

        admin(post(ADMIN_REPORTS + "/" + itemReportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(itemReportId)).isEqualTo("DISMISSED");
        assertThat(hiddenReason(itemId)).isNull();

        Member memberReporter = member(true);
        reportMember(memberReporter, owner, "OTHER").andExpect(status().isNoContent());
        long memberReportId = reportId(memberReporter);

        admin(post(ADMIN_REPORTS + "/" + memberReportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(memberReportId)).isEqualTo("DISMISSED");
        assertThat(jdbc.queryForObject("select status from member where id = ?", String.class, owner.getId()))
                .isEqualTo("ACTIVE");

        admin(post(ADMIN_REPORTS + "/" + memberReportId + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(memberReportId)).isEqualTo("DISMISSED");
        assertThat(jdbc.queryForObject("select status from member where id = ?", String.class, owner.getId()))
                .isEqualTo("ACTIVE");
    }

    @Test
    void 회원_아동_안전_신고는_알림만_남기고_관리자_정지_후에야_노출과_인증을_막는다() throws Exception {
        String loginId = owner.getHandle();
        localAccounts.save(LocalAccount.create(owner, loginId, loginId + "@example.test",
                Instant.now(), passwords.encode("example-password")));
        String kakaoId = UUID.randomUUID().toString();
        socialAccounts.save(SocialAccount.connect(owner, SocialProvider.KAKAO, kakaoId));
        given(kakao.getUserInfo("kakao-token")).willReturn(new KakaoUserInfo(kakaoId, "카카오닉네임"));
        given(kakaoOAuth.exchangeCode("kakao-code", "https://example.test/kakao")).willReturn("kakao-token");
        String refreshToken = tokens.issue(owner).refreshToken();
        follow(owner, viewer);
        follow(viewer, owner);

        var counter = metrics.counter("report.created", "reason", "CHILD_SAFETY");
        double before = counter.count();
        reportMember(viewer, owner, "CHILD_SAFETY").andExpect(status().isNoContent());
        assertThat(counter.count()).isEqualTo(before + 1);
        as(viewer, get(memberPath(owner))).andExpect(status().isOk());

        long reportId = reportId(viewer);
        admin(post(ADMIN_REPORTS + "/" + reportId + "/hide")).andExpect(status().isNoContent());
        reportMember(viewer, owner, "CHILD_SAFETY").andExpect(status().isNoContent());
        as(viewer, get(memberPath(owner))).andExpect(status().isNotFound());
        as(viewer, get(memberPath(owner) + "/room")).andExpect(status().isNotFound());
        assertSearchExcluded(viewer, owner);
        as(viewer, get(memberPath(viewer))).andExpect(jsonPath("$.followingCount").value(0))
                .andExpect(jsonPath("$.followerCount").value(0));
        as(viewer, get(memberPath(viewer) + "/followers")).andExpect(jsonPath("$.length()").value(0));
        as(viewer, get(memberPath(viewer) + "/following")).andExpect(jsonPath("$.length()").value(0));

        var login = post("/api/v1/auth/login").content("""
                {"loginId":"%s","password":"example-password"}
                """.formatted(loginId));
        assertSuspended(login);
        assertSuspended(post("/api/v1/auth/oauth/kakao").content("""
                {"accessToken":"kakao-token"}
                """));
        assertSuspended(post("/api/v1/auth/oauth/kakao/code").content("""
                {"code":"kakao-code","redirectUri":"https://example.test/kakao"}
                """));
        assertSuspended(post("/api/v1/auth/token/refresh").content("""
                {"refreshToken":"%s"}
                """.formatted(refreshToken)));

        admin(post(ADMIN + "/members/" + owner.getId() + "/unsuspend")).andExpect(status().isNoContent());
        mvc.perform(login.contentType(MediaType.APPLICATION_JSON)).andExpect(status().isOk());
        as(viewer, get(memberPath(owner))).andExpect(status().isOk());
    }

    @Test
    void 금칙어는_프로필과_기록에서_대소문자를_무시해_차단한다() throws Exception {
        String profile = MEMBERS + "/me/profile";
        assertContentRejected(owner, patch(profile).content("""
                {"handle":"new_handle","nickname":"앞 FuCk 뒤"}
                """));
        assertContentRejected(owner, patch(profile).content("""
                {"handle":"safe_fuck","nickname":"별명"}
                """));
        assertContentRejected(owner, post(ITEMS).content(itemBody("PUBLIC", "앞 FuCk 뒤", "산책")));
        assertContentRejected(owner, post(ITEMS).content(itemBody("PUBLIC", "메모", "FuCk")));
        assertContentRejected(owner, post(ITEMS).content(itemBody("PUBLIC", "병신!", "메모")));
        assertContentRejected(owner, post(ITEMS).content(itemBody("PUBLIC", "CuNt!", "메모")));

        long itemId = createItem("PUBLIC");
        assertContentRejected(owner, patch(ITEMS + "/" + itemId).content("""
                {"memo":"FuCk"}
                """));
        as(owner, patch(ITEMS + "/" + itemId).content("""
                {"memo":"새 메모","visibility":"PRIVATE","tags":["커피"]}
                """)).andExpect(status().isOk())
                .andExpect(jsonPath("$.memo").value("새 메모"))
                .andExpect(jsonPath("$.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.tags.length()").value(1))
                .andExpect(jsonPath("$.tags[0]").value("산책"));
        as(owner, get(ITEMS + "/" + itemId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.tags.length()").value(1))
                .andExpect(jsonPath("$.tags[0]").value("산책"));
    }

    @Test
    void 일반_표현이_들어간_메모는_저장할_수_있다() throws Exception {
        String body = as(owner, post(ITEMS).content(itemBody("PUBLIC", "분야 동아리", "산책")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memo").value("분야 동아리"))
                .andReturn().getResponse().getContentAsString();
        long itemId = ((Number) JsonPath.read(body, "$.id")).longValue();

        as(owner, patch(ITEMS + "/" + itemId).content("""
                {"memo":"Scunthorpe 질병신고"}
                """)).andExpect(status().isOk());
        as(owner, get(ITEMS + "/" + itemId))
                .andExpect(jsonPath("$.memo").value("Scunthorpe 질병신고"));
    }

    @Test
    void 회원을_삭제하면_신고자와_양쪽_차단은_정리되고_삭제된_신고_대상은_기각할_수_있다() throws Exception {
        Member deletedReporter = member(false);
        Member deletedTarget = member(true);
        reportMember(deletedReporter, owner, "OTHER").andExpect(status().isNoContent());
        as(deletedReporter, put(memberPath(owner) + "/block")).andExpect(status().isNoContent());
        as(viewer, put(memberPath(deletedReporter) + "/block")).andExpect(status().isNoContent());
        reportMember(viewer, deletedTarget, "OTHER").andExpect(status().isNoContent());

        assertThat(jdbc.update("delete from member where id = ?", deletedReporter.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from report where reporter_id = ?",
                Long.class, deletedReporter.getId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from member_block where blocker_id = ? or blocked_id = ?",
                Long.class, deletedReporter.getId(), deletedReporter.getId())).isZero();

        deleteRoom(deletedTarget.getId());
        jdbc.update("delete from member where id = ?", deletedTarget.getId());
        long reportId = reportId(viewer);
        String reportPath = ADMIN_REPORTS + "/" + reportId;
        admin(get(ADMIN_REPORTS)).andExpect(jsonPath("$.content[0].target.deleted").value(true))
                .andExpect(jsonPath("$.content[0].target.restricted").value(false))
                .andExpect(jsonPath("$.content[0].target.linkUrl").value(nullValue()))
                .andExpect(jsonPath("$.content[0].target.extraLinks").isEmpty())
                .andExpect(jsonPath("$.content[0].target.nickname").value("삭제됨"));
        admin(post(reportPath + "/dismiss")).andExpect(status().isNoContent());
        assertThat(reportStatus(reportId)).isEqualTo("DISMISSED");
    }

    @Test
    void 관리자_신고_목록은_대상의_숨김과_정지_상태를_restricted로_반환한다() throws Exception {
        long hiddenItemId = createItem("PUBLIC");
        Member itemReporter = member(true);
        reportItem(itemReporter, hiddenItemId, "SPAM").andExpect(status().isNoContent());
        long itemReportId = reportId(itemReporter);

        admin(get(ADMIN_REPORTS).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", itemReportId)
                        .value(contains(false)));

        admin(post(ADMIN_REPORTS + "/" + itemReportId + "/hide")).andExpect(status().isNoContent());
        admin(get(ADMIN_REPORTS).param("status", "HIDDEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", itemReportId)
                        .value(contains(true)));

        admin(post(ADMIN + "/items/" + hiddenItemId + "/unhide")).andExpect(status().isNoContent());
        admin(get(ADMIN_REPORTS).param("status", "HIDDEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", itemReportId)
                        .value(contains(false)));

        Member memberReporter = member(true);
        reportMember(memberReporter, owner, "HATE").andExpect(status().isNoContent());
        long memberReportId = reportId(memberReporter);

        admin(post(ADMIN_REPORTS + "/" + memberReportId + "/hide")).andExpect(status().isNoContent());
        admin(get(ADMIN_REPORTS).param("status", "HIDDEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", memberReportId)
                        .value(contains(true)))
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.linkUrl", memberReportId)
                        .value(contains((String) null)))
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.extraLinks", memberReportId)
                        .value(contains(equalTo(List.of()))));

        admin(post(ADMIN + "/members/" + owner.getId() + "/unsuspend")).andExpect(status().isNoContent());
        admin(get(ADMIN_REPORTS).param("status", "HIDDEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", memberReportId)
                        .value(contains(false)));

        long autoHiddenItemId = createItem("PUBLIC");
        Member second = member(true);
        Member third = member(true);
        reportItem(viewer, autoHiddenItemId, "SPAM").andExpect(status().isNoContent());
        reportItem(second, autoHiddenItemId, "HATE").andExpect(status().isNoContent());
        reportItem(third, autoHiddenItemId, "OTHER").andExpect(status().isNoContent());
        long autoHiddenReportId = reportId(third);

        admin(get(ADMIN_REPORTS).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", autoHiddenReportId)
                        .value(contains(true)));

        long deletedItemId = createItem("PUBLIC");
        Member deletedItemReporter = member(true);
        reportItem(deletedItemReporter, deletedItemId, "OTHER").andExpect(status().isNoContent());
        long deletedItemReportId = reportId(deletedItemReporter);
        jdbc.update("delete from item where id = ?", deletedItemId);

        admin(get(ADMIN_REPORTS).param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.deleted", deletedItemReportId)
                        .value(contains(true)))
                .andExpect(jsonPath("$.content[?(@.id == %d)].target.restricted", deletedItemReportId)
                        .value(contains(false)));
    }

    private void deleteRoom(Long memberId) {
        jdbc.update("""
                delete f from room_furniture f
                join room_floor rf on rf.id = f.floor_id join room r on r.id = rf.room_id
                where r.owner_id = ?
                """, memberId);
        jdbc.update("delete rf from room_floor rf join room r on r.id = rf.room_id where r.owner_id = ?", memberId);
        jdbc.update("delete from room where owner_id = ?", memberId);
    }

    private Member member(boolean withRoom) {
        String suffix = UUID.randomUUID().toString().substring(0, 12).replace("-", "");
        Member member = members.save(Member.create("test_" + suffix, "토글러"));
        memberIds.add(member.getId());
        ConsentFixtures.agreeRequired(consentService, member.getId());
        if (withRoom) {
            rooms.createRoomWithAllFurniture(member);
        }
        return member;
    }

    private ResultActions as(Member member, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + jwtTokens.createAccessToken(member.getId()))
                .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions admin(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(httpBasic("moderator", "test-dashboard-password")));
    }

    private void follow(Member follower, Member followee) throws Exception {
        as(follower, put(memberPath(followee) + "/follow")).andExpect(status().isNoContent());
    }

    private ResultActions reportItem(Member reporter, long itemId, String reason) throws Exception {
        return as(reporter, post(REPORTS).content("""
                {"targetType":"ITEM","itemId":%d,"reason":"%s"}
                """.formatted(itemId, reason)));
    }

    private ResultActions reportMember(Member reporter, Member target, String reason) throws Exception {
        return as(reporter, post(REPORTS).content("""
                {"targetType":"MEMBER","handle":"%s","reason":"%s"}
                """.formatted(target.getHandle(), reason)));
    }

    private int reportConcurrently(CountDownLatch ready, CountDownLatch start, long itemId) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("동시 신고 테스트를 시작하지 못했습니다.");
        }
        return reportItem(viewer, itemId, "SPAM").andReturn().getResponse().getStatus();
    }

    private long createItem(String visibility) throws Exception {
        String body = as(owner, post(ITEMS).content(itemBody(visibility, "기록 메모", "산책")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private String itemBody(String visibility, String memo, String tag) {
        return """
                {"imageKey":"images/%d/%s.jpg","furnitureTypeId":%d,"visibility":"%s","memo":"%s","tags":["%s"]}
                """.formatted(owner.getId(), UUID.randomUUID(), furnitureTypeId, visibility, memo, tag);
    }

    private long reportId(Member reporter) {
        return jdbc.queryForObject("select id from report where reporter_id = ?", Long.class, reporter.getId());
    }

    private Long targetMemberId(Member reporter) {
        return jdbc.queryForObject("select target_member_id from report where reporter_id = ?",
                Long.class, reporter.getId());
    }

    private String reportStatus(long reportId) {
        return jdbc.queryForObject("select status from report where id = ?", String.class, reportId);
    }

    private String hiddenReason(long itemId) {
        return jdbc.queryForObject("select hidden_reason from item where id = ?", String.class, itemId);
    }

    private String memberPath(Member member) {
        return MEMBERS + "/" + member.getHandle();
    }

    private void assertSearchExcluded(Member observer, Member target) throws Exception {
        as(observer, get(MEMBERS + "/search").param("keyword", target.getHandle()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    private void assertRoomItems(Member observer, int count) throws Exception {
        as(observer, get(memberPath(owner) + "/room/items").param("furnitureTypeId", furnitureTypeId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(count));
    }

    private void assertRoomTags(Member observer, int count) throws Exception {
        as(observer, get(memberPath(owner) + "/room"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tags.length()").value(count));
    }

    private void assertSuspended(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.contentType(MediaType.APPLICATION_JSON)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"));
    }

    private void assertContentRejected(Member member, MockHttpServletRequestBuilder request) throws Exception {
        as(member, request).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONTENT_NOT_ALLOWED"));
    }
}
