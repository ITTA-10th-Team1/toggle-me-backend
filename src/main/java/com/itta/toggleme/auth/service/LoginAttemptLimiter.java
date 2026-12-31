package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.exception.LoginTooManyAttemptsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 아이디·비밀번호 로그인의 시도 횟수 제한. 같은 IP에서 한 아이디를 5번, 또는 아이디를 바꿔 가며 30번 틀리면
 * 첫 실패부터 15분 동안 막는다. 아이디만으로는 막지 않는다(남이 일부러 틀려서 주인을 잠그지 못하게).
 * 서버 메모리로 세므로 재시작하면 초기화된다(서버 1대 기준). 여러 대로 늘리면 DB나 Redis로 옮긴다.
 */
@Component
public class LoginAttemptLimiter {

    static final int ACCOUNT_LIMIT = 5;
    static final int IP_LIMIT = 30;
    static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int CLEANUP_THRESHOLD = 10_000;

    private record Attempts(Instant since, int count) {
    }

    private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    @Autowired
    public LoginAttemptLimiter() {
        this(Clock.systemUTC());
    }

    LoginAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /**
     * 비밀번호를 확인하기 전에 부른다. 먼저 세어 두어야 동시에 여러 번 보내도 한도를 넘지 못한다.
     * 한도를 넘었으면 예외이고, 비밀번호가 맞았으면 {@link #succeeded}로 되돌린다.
     */
    public void acquire(String loginId, String ip) {
        Instant now = clock.instant();
        if (attempts.size() > CLEANUP_THRESHOLD) {
            attempts.values().removeIf(value -> expired(value, now));
        }
        // IP부터 본다. 막힌 IP가 아이디를 바꿔 가며 항목을 계속 늘리지 못한다
        increment(ipKey(ip), IP_LIMIT, now);
        try {
            increment(accountKey(loginId, ip), ACCOUNT_LIMIT, now);
        } catch (LoginTooManyAttemptsException e) {
            // 아이디 한도에서 막힌 요청은 IP에 세지 않는다. 같은 IP의 다른 사람까지 막히지 않게
            release(ip);
            throw e;
        }
    }

    public void succeeded(String loginId, String ip) {
        attempts.remove(accountKey(loginId, ip));
        // 성공한 시도는 IP의 실패 횟수에서 뺀다. 그전의 실패는 남긴다
        release(ip);
    }

    private void release(String ip) {
        attempts.computeIfPresent(ipKey(ip), (key, value) ->
                value.count() <= 1 ? null : new Attempts(value.since(), value.count() - 1));
    }

    private void increment(String key, int limit, Instant now) {
        boolean[] exceeded = {false};
        attempts.compute(key, (ignored, value) -> {
            if (value == null || expired(value, now)) {
                return new Attempts(now, 1);
            }
            if (value.count() >= limit) {
                exceeded[0] = true;
                return value;
            }
            return new Attempts(value.since(), value.count() + 1);
        });
        if (exceeded[0]) {
            throw new LoginTooManyAttemptsException();
        }
    }

    private boolean expired(Attempts value, Instant now) {
        return !now.isBefore(value.since().plus(WINDOW));
    }

    private static String accountKey(String loginId, String ip) {
        return "account|" + ip + "|" + loginId;
    }

    private static String ipKey(String ip) {
        return "ip|" + ip;
    }
}
