package com.itta.toggleme.report.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.service.MemberService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ReportRetentionServiceTest {

    private static final Instant NOW = Instant.parse("2028-06-15T00:00:00Z");

    @Autowired
    private ReportRetentionService retentionService;

    @Autowired
    private MemberService memberService;

    @Autowired
    private JdbcTemplate jdbc;

    private Long reporterId;
    private long nextTargetId;

    @BeforeEach
    void setUp() {
        Member reporter = memberService.register("보관테스트");
        reporterId = reporter.getId();
        nextTargetId = 1;
        // 다른 테스트나 로컬 데이터가 개수에 섞이지 않게 한다(테스트가 끝나면 롤백된다)
        jdbc.update("delete from report");
    }

    @Test
    void 대상_회원이_탈퇴한_지_1년이_지난_신고만_지운다() {
        long old = save(Instant.parse("2027-06-14T23:59:59Z"));
        long exactlyOneYear = save(Instant.parse("2027-06-15T00:00:00Z"));
        long recent = save(Instant.parse("2028-06-14T00:00:00Z"));

        int deleted = retentionService.deleteExpired(NOW);

        assertThat(deleted).isEqualTo(1);
        assertThat(exists(old)).isFalse();
        assertThat(exists(exactlyOneYear)).isTrue();
        assertThat(exists(recent)).isTrue();
    }

    @Test
    void 대상_회원이_탈퇴하지_않은_신고는_오래됐어도_지우지_않는다() {
        long active = save(null);

        assertThat(retentionService.deleteExpired(NOW)).isZero();
        assertThat(exists(active)).isTrue();
    }

    @Test
    void 처리_상태와_상관없이_지운다() {
        long hidden = save(Instant.parse("2026-01-01T00:00:00Z"), "HIDDEN");
        long dismissed = save(Instant.parse("2026-01-01T00:00:00Z"), "DISMISSED");

        assertThat(retentionService.deleteExpired(NOW)).isEqualTo(2);
        assertThat(exists(hidden)).isFalse();
        assertThat(exists(dismissed)).isFalse();
    }

    @Test
    void 한_번에_지우는_개수를_넘어도_전부_나눠서_지운다() {
        for (int i = 0; i < 5; i++) {
            save(Instant.parse("2026-01-01T00:00:00Z"));
        }
        long active = save(null);

        assertThat(retentionService.deleteExpired(NOW, 2)).isEqualTo(5);
        assertThat(exists(active)).isTrue();
    }

    private long save(Instant withdrawnAt) {
        return save(withdrawnAt, "PENDING");
    }

    private long save(Instant withdrawnAt, String status) {
        long targetId = nextTargetId++;
        jdbc.update("""
                insert into report (reporter_id, target_type, target_id, target_member_id, target_withdrawn_at,
                                    reason, status, created_at, updated_at)
                values (?, 'MEMBER', ?, ?, ?, 'OTHER', ?, '2020-01-01', '2020-01-01')
                """, reporterId, targetId, targetId,
                withdrawnAt == null ? null : LocalDateTime.ofInstant(withdrawnAt, ZoneOffset.UTC), status);
        return jdbc.queryForObject("select id from report where reporter_id = ? and target_id = ?",
                Long.class, reporterId, targetId);
    }

    private boolean exists(long id) {
        return jdbc.queryForObject("select count(*) from report where id = ?", Long.class, id) == 1;
    }
}
