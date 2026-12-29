package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.dto.LoginResponse;
import com.itta.toggleme.auth.exception.CredentialsInvalidException;
import com.itta.toggleme.auth.exception.EmailAlreadyExistsException;
import com.itta.toggleme.auth.exception.LoginIdAlreadyExistsException;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.MemberStatus;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.service.MemberService;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LocalAuthService {

    private static final String MISSING_ACCOUNT_HASH = "$2a$10$5pX4fhb9fdyZLoo9JxLWWuIcgF.bhi6j3WD3ibNpr4CYfiWX1bL12";
    private static final String EMAIL_UNIQUE_CONSTRAINT = "uk_local_account_email";

    private final LocalAccountRepository localAccountRepository;
    private final MemberService memberService;
    private final TokenService tokenService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptLimiter loginAttemptLimiter;

    @Transactional
    public LoginResponse signUp(String loginId, String email, String emailVerificationToken, String password,
                                String nickname) {
        String normalizedLoginId = LocalAccount.normalizeLoginId(loginId);
        String normalizedEmail = LocalAccount.normalizeEmail(email);
        checkNotTaken(normalizedLoginId, normalizedEmail);

        // 가입이 실패해 롤백되면 토큰 소비도 취소되어 같은 토큰으로 다시 시도할 수 있다
        Instant emailVerifiedAt = emailVerificationService.consumeToken(normalizedEmail, emailVerificationToken);

        Member member = memberService.register(nickname);
        saveAccount(member, normalizedLoginId, normalizedEmail, emailVerifiedAt, passwordEncoder.encode(password));
        return LoginResponse.of(tokenService.issue(member), member);
    }

    /** 게스트가 아이디로 가입한다. 새 회원을 만들지 않고 같은 회원에 계정을 붙여 기록이 그대로 이어진다. */
    @Transactional
    public LoginResponse convertGuest(Long memberId, String loginId, String email, String emailVerificationToken,
                                      String password) {
        String normalizedLoginId = LocalAccount.normalizeLoginId(loginId);
        String normalizedEmail = LocalAccount.normalizeEmail(email);
        Member member = memberService.lockGuest(memberId);
        checkNotTaken(normalizedLoginId, normalizedEmail);

        Instant emailVerifiedAt = emailVerificationService.consumeToken(normalizedEmail, emailVerificationToken);

        saveAccount(member, normalizedLoginId, normalizedEmail, emailVerifiedAt, passwordEncoder.encode(password));
        member.convertFromGuest();
        // 게스트 때 발급한 토큰은 더 쓰지 못하게 하고 새로 발급한다
        tokenService.revokeAll(memberId);
        return LoginResponse.of(tokenService.issue(member), member);
    }

    private void checkNotTaken(String normalizedLoginId, String normalizedEmail) {
        if (localAccountRepository.existsByLoginId(normalizedLoginId)) {
            throw new LoginIdAlreadyExistsException();
        }
        if (localAccountRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyExistsException();
        }
    }

    /** 가입 전 중복확인용. 확인 뒤 가입 전에 다른 사람이 먼저 가입할 수 있어 가입 API의 409 확인은 그대로 둔다. */
    public boolean isLoginIdAvailable(String loginId) {
        return !localAccountRepository.existsByLoginId(LocalAccount.normalizeLoginId(loginId));
    }

    @Transactional
    public LoginResponse login(String loginId, String password, String clientIp) {
        String normalizedLoginId = LocalAccount.normalizeLoginId(loginId);
        Optional<LocalAccount> found = localAccountRepository.findWithMemberByLoginId(normalizedLoginId);
        // DB는 악센트가 다른 글자(m, ḿ)도 같은 아이디로 찾으므로 입력이 아니라 찾은 계정의 아이디로 센다
        String attemptKey = found.map(account -> LocalAccount.normalizeLoginId(account.getLoginId()))
                .orElse(normalizedLoginId);
        loginAttemptLimiter.acquire(attemptKey, clientIp);
        // 계정이 없어도 해시 비교를 수행해서 응답 시간으로 가입 여부를 알 수 없게 한다
        String storedHash = found.map(LocalAccount::getPasswordHash).orElse(MISSING_ACCOUNT_HASH);
        boolean passwordMatches = passwordEncoder.matches(password, storedHash);

        Member member = found
                .filter(account -> passwordMatches)
                .map(LocalAccount::getMember)
                .orElseThrow(CredentialsInvalidException::new);
        loginAttemptLimiter.succeeded(attemptKey, clientIp);
        member.requireNotSuspended();
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new CredentialsInvalidException();
        }
        return LoginResponse.of(tokenService.issue(member), member);
    }

    private void saveAccount(Member member, String loginId, String email, Instant emailVerifiedAt,
                             String passwordHash) {
        try {
            localAccountRepository.saveAndFlush(LocalAccount.create(member, loginId, email, emailVerifiedAt, passwordHash));
        } catch (DataIntegrityViolationException e) {
            // 중복 확인과 저장 사이에 같은 값이 먼저 저장된 경우. 어느 unique 제약인지로 구분한다
            throw isEmailConflict(e) ? new EmailAlreadyExistsException() : new LoginIdAlreadyExistsException();
        }
    }

    private boolean isEmailConflict(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(EMAIL_UNIQUE_CONSTRAINT);
    }
}
