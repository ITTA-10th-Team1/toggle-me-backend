package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.client.EmailSender;
import com.itta.toggleme.auth.domain.EmailVerification;
import com.itta.toggleme.auth.domain.EmailVerificationPurpose;
import com.itta.toggleme.auth.exception.EmailAlreadyExistsException;
import com.itta.toggleme.auth.exception.EmailSendFailedException;
import com.itta.toggleme.auth.exception.EmailVerificationCodeExpiredException;
import com.itta.toggleme.auth.exception.EmailVerificationCodeInvalidException;
import com.itta.toggleme.auth.exception.EmailVerificationRequiredException;
import com.itta.toggleme.auth.exception.EmailVerificationTooManyAttemptsException;
import com.itta.toggleme.auth.exception.EmailVerificationTooManyRequestsException;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 가입 전 이메일 소유 확인. 코드 발송 → 코드 확인(토큰 발급) → 가입 때 토큰 소비 순서다.
 * 코드는 6자리 숫자라 무차별 대입을 막기 위해 재요청 간격, 시간당 발송 수, 틀린 횟수를 제한한다.
 *
 * <p>메일 서버를 기다리는 동안 DB 연결을 잡지 않으려고, 발송이 있는 메서드는 트랜잭션을 걸지 않는다.
 * 기록을 먼저 저장(커밋)하고 보낸 뒤, 발송이 실패하면 그 기록을 지운다. 그래서 클래스 단위 @Transactional을 두지 않는다.
 */
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    static final Duration CODE_TTL = Duration.ofMinutes(10);
    static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    static final Duration RESEND_INTERVAL = Duration.ofSeconds(60);
    static final Duration HOURLY_WINDOW = Duration.ofHours(1);
    static final int MAX_REQUESTS_PER_HOUR = 5;
    static final int MAX_FAILED_ATTEMPTS = 5;

    private final EmailVerificationRepository emailVerificationRepository;
    private final LocalAccountRepository localAccountRepository;
    private final EmailSender emailSender;
    private final TransactionTemplate transactionTemplate;
    private final SecureRandom random = new SecureRandom();

    /** 가입용 코드를 저장하고 메일을 보낸다. */
    public void requestCode(String rawEmail) {
        String email = LocalAccount.normalizeEmail(rawEmail);
        if (localAccountRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException();
        }
        issueCode(email, EmailVerificationPurpose.SIGNUP);
    }

    /** 이미 정규화된 이메일에 코드를 만들어 보낸다. 재요청 간격과 시간당 횟수는 용도별로 센다. */
    public void issueCode(String email, EmailVerificationPurpose purpose) {
        String code = String.format("%06d", random.nextInt(1_000_000));
        // 코드가 없는 용도가 들어오면 다른 메일이 나가지 않게 저장 전에 거절한다
        Runnable send = switch (purpose) {
            case SIGNUP -> () -> emailSender.sendVerificationCode(email, code);
            case PASSWORD_RESET -> () -> emailSender.sendPasswordResetCode(email, code);
            case LOGIN_ID_REMINDER -> throw new IllegalArgumentException("코드를 보내지 않는 용도입니다: " + purpose);
        };
        recordAndSend(email, purpose, hashCode(email, code), CODE_TTL, send);
    }

    /** 아이디 안내 메일. 코드는 없지만 발송 제한을 같은 기준으로 세려고 바로 만료되는 기록을 남긴다. */
    public void sendLoginId(String email, String loginId) {
        recordAndSend(email, EmailVerificationPurpose.LOGIN_ID_REMINDER, hashCode(email, newToken()), Duration.ZERO,
                () -> emailSender.sendLoginId(email, loginId));
    }

    /** 발송 제한 확인과 저장을 커밋한 뒤 보낸다. 실패하면 기록을 지워 바로 다시 요청할 수 있게 한다. */
    private void recordAndSend(String email, EmailVerificationPurpose purpose, String codeHash, Duration ttl,
                               Runnable send) {
        EmailVerification record = transactionTemplate.execute(status -> {
            Instant now = Instant.now();
            checkSendLimit(email, purpose, now);
            return emailVerificationRepository.saveAndFlush(
                    EmailVerification.issue(email, purpose, codeHash, now.plus(ttl)));
        });
        try {
            send.run();
        } catch (EmailSendFailedException e) {
            emailVerificationRepository.deleteById(record.getId());
            throw e;
        }
    }

    private void checkSendLimit(String email, EmailVerificationPurpose purpose, Instant now) {
        emailVerificationRepository.findFirstByEmailAndPurposeOrderByIdDesc(email, purpose)
                .filter(latest -> latest.getCreatedAt().isAfter(now.minus(RESEND_INTERVAL)))
                .ifPresent(latest -> {
                    throw new EmailVerificationTooManyRequestsException();
                });
        if (emailVerificationRepository.countByEmailAndPurposeAndCreatedAtAfter(email, purpose,
                now.minus(HOURLY_WINDOW)) >= MAX_REQUESTS_PER_HOUR) {
            throw new EmailVerificationTooManyRequestsException();
        }
    }

    /** 코드가 맞으면 가입에 쓸 1회용 토큰을 돌려준다. 틀린 횟수는 예외가 나도 남겨야 해서 코드 틀림에는 롤백하지 않는다. */
    @Transactional(noRollbackFor = EmailVerificationCodeInvalidException.class)
    public String confirmCode(String rawEmail, String code) {
        String email = LocalAccount.normalizeEmail(rawEmail);
        Instant now = Instant.now();
        EmailVerification verification = checkCode(email, code, EmailVerificationPurpose.SIGNUP, now);

        String token = newToken();
        verification.markVerified(TokenService.hash(token), now.plus(TOKEN_TTL), now);
        return token;
    }

    /** 코드만 확인하고 토큰은 만들지 않는다. 확인을 마친 코드는 다시 쓸 수 없다. 이메일은 정규화된 값이어야 한다. */
    @Transactional(noRollbackFor = EmailVerificationCodeInvalidException.class)
    public void verifyCode(String email, String code, EmailVerificationPurpose purpose) {
        Instant now = Instant.now();
        checkCode(email, code, purpose, now).markVerified(now);
    }

    private EmailVerification checkCode(String email, String code, EmailVerificationPurpose purpose, Instant now) {
        EmailVerification verification = emailVerificationRepository.findLatestForUpdate(email, purpose)
                .orElseThrow(EmailVerificationCodeInvalidException::new);

        if (verification.isVerified()) {
            throw new EmailVerificationCodeInvalidException();
        }
        if (verification.isCodeExpired(now)) {
            throw new EmailVerificationCodeExpiredException();
        }
        if (verification.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            throw new EmailVerificationTooManyAttemptsException();
        }
        if (!MessageDigest.isEqual(hashCode(email, code).getBytes(StandardCharsets.UTF_8),
                verification.getCodeHash().getBytes(StandardCharsets.UTF_8))) {
            verification.recordFailure();
            throw new EmailVerificationCodeInvalidException();
        }
        return verification;
    }

    /** 가입 트랜잭션 안에서 호출한다. 가입이 실패해 롤백되면 토큰 소비도 함께 취소된다. */
    @Transactional
    public Instant consumeToken(String rawEmail, String token) {
        String email = LocalAccount.normalizeEmail(rawEmail);
        Instant now = Instant.now();
        EmailVerification verification = emailVerificationRepository
                .findByTokenHashForUpdate(TokenService.hash(token))
                .filter(found -> found.getPurpose() == EmailVerificationPurpose.SIGNUP)
                .filter(found -> found.getEmail().equals(email))
                .filter(found -> found.isTokenUsable(now))
                .orElseThrow(EmailVerificationRequiredException::new);
        verification.consume(now);
        return verification.getVerifiedAt();
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashCode(String email, String code) {
        return TokenService.hash(email + ":" + code);
    }
}
