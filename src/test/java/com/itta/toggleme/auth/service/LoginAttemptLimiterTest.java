package com.itta.toggleme.auth.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.itta.toggleme.auth.exception.LoginTooManyAttemptsException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginAttemptLimiterTest {

    private Instant now = Instant.parse("2026-12-29T00:00:00Z");
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    @Test
    void 같은_IP에서_한_아이디를_5번_넘게_시도하면_막고_15분_뒤에_풀린다() {
        fail("victim", "1.1.1.1", 5);

        assertThatThrownBy(() -> limiter.acquire("victim", "1.1.1.1"))
                .isInstanceOf(LoginTooManyAttemptsException.class);
        now = now.plus(LoginAttemptLimiter.WINDOW).minusSeconds(1);
        assertThatThrownBy(() -> limiter.acquire("victim", "1.1.1.1"))
                .isInstanceOf(LoginTooManyAttemptsException.class);
        now = now.plusSeconds(1);
        assertThatCode(() -> limiter.acquire("victim", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void 다른_IP에서_틀린_것은_주인을_막지_않는다() {
        fail("victim", "1.1.1.1", 5);

        assertThatCode(() -> limiter.acquire("victim", "2.2.2.2")).doesNotThrowAnyException();
    }

    @Test
    void 아이디를_바꿔_가며_30번_넘게_시도하면_그_IP를_막는다() {
        for (int i = 0; i < LoginAttemptLimiter.IP_LIMIT; i++) {
            limiter.acquire("user" + i, "1.1.1.1");
        }

        assertThatThrownBy(() -> limiter.acquire("another", "1.1.1.1"))
                .isInstanceOf(LoginTooManyAttemptsException.class);
    }

    @Test
    void 성공하면_그_아이디의_횟수를_지우고_성공한_시도는_IP에도_세지_않는다() {
        fail("me", "1.1.1.1", 4);
        for (int i = 0; i < 100; i++) {
            limiter.acquire("me", "1.1.1.1");
            limiter.succeeded("me", "1.1.1.1");
        }

        fail("me", "1.1.1.1", 5);
    }

    @Test
    void 막힌_아이디로_계속_시도해도_같은_IP의_다른_아이디는_막히지_않는다() {
        fail("me", "1.1.1.1", 5);
        for (int i = 0; i < LoginAttemptLimiter.IP_LIMIT; i++) {
            assertThatThrownBy(() -> limiter.acquire("me", "1.1.1.1"))
                    .isInstanceOf(LoginTooManyAttemptsException.class);
        }

        assertThatCode(() -> limiter.acquire("other", "1.1.1.1")).doesNotThrowAnyException();
    }

    private void fail(String loginId, String ip, int times) {
        for (int i = 0; i < times; i++) {
            limiter.acquire(loginId, ip);
        }
    }
}
