package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.dto.LoginResponse;
import com.itta.toggleme.auth.exception.GuestSignupTooManyRequestsException;
import com.itta.toggleme.auth.exception.SocialAccountAlreadyLinkedException;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.SocialAccount;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.repository.SocialAccountRepository;
import com.itta.toggleme.member.service.MemberService;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 비회원(게스트) 시작과 소셜 계정으로의 전환. 게스트는 계정이 없는 임시 회원이고, 계정을 연결해도 같은 회원이라
 * 그때까지의 기록(방·아이템 등)이 그대로 이어진다. 아이디 가입으로의 전환은 {@link LocalAuthService}가 맡는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GuestService {

    private static final Duration LIMIT_WINDOW = Duration.ofHours(1);

    private final MemberService memberService;
    private final MemberRepository memberRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final TokenService tokenService;

    @Value("${auth.guest.hourly-limit:300}")
    private int hourlyLimit;

    /** 서버 전체 기준 한도다. 동시에 몰리면 한도를 조금 넘을 수 있다(엄밀한 상한이 아니라 남용 완충용). */
    @Transactional
    public LoginResponse start() {
        long recent = memberRepository.countByGuestTrueAndCreatedAtAfter(Instant.now().minus(LIMIT_WINDOW));
        if (recent >= hourlyLimit) {
            throw new GuestSignupTooManyRequestsException();
        }
        Member guest = memberService.registerGuest();
        return LoginResponse.of(tokenService.issue(guest), guest);
    }

    @Transactional
    public LoginResponse linkSocial(Long memberId, SocialProvider provider, String providerUserId) {
        Member member = memberService.lockGuest(memberId);
        if (socialAccountRepository.findWithMember(provider, providerUserId).isPresent()) {
            throw new SocialAccountAlreadyLinkedException();
        }
        try {
            socialAccountRepository.saveAndFlush(SocialAccount.connect(member, provider, providerUserId));
        } catch (DataIntegrityViolationException e) {
            // 확인과 저장 사이에 다른 회원이 같은 계정을 먼저 연결한 경우
            throw new SocialAccountAlreadyLinkedException();
        }
        member.convertFromGuest();
        // 게스트 때 발급한 토큰은 더 쓰지 못하게 하고 새로 발급한다
        tokenService.revokeAll(memberId);
        return LoginResponse.of(tokenService.issue(member), member);
    }
}
