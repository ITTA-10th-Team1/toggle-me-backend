package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.dto.TokenResponse;
import com.itta.toggleme.auth.exception.CurrentPasswordMismatchException;
import com.itta.toggleme.auth.exception.LocalAccountRequiredException;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로그인한 회원의 비밀번호 변경. 다른 기기는 로그아웃시키고, 요청한 기기는 새 토큰을 받아 로그인을 유지한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PasswordChangeService {

    private final MemberRepository memberRepository;
    private final LocalAccountRepository localAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    @Transactional
    public TokenResponse change(Long memberId, String currentPassword, String newPassword) {
        // 탈퇴와 같은 순서(회원 → 자체 계정)로 잠가 교착이 생기지 않게 한다
        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
        // 정지 회원은 자체 계정 잠금과 BCrypt 비교를 하기 전에 거절한다
        member.requireNotSuspended();
        LocalAccount account = localAccountRepository.findByMemberIdForUpdate(memberId)
                .orElseThrow(LocalAccountRequiredException::new);
        if (!passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            throw new CurrentPasswordMismatchException();
        }

        // 순서 유지: revokeAll의 벌크 쿼리가 변경 내용을 먼저 반영(flush)하고 영속성 컨텍스트를 비운다.
        // revokeAll을 비밀번호 변경보다 먼저 호출하면 변경이 유실될 수 있다
        account.changePasswordHash(passwordEncoder.encode(newPassword));
        tokenService.revokeAll(memberId);
        return tokenService.issue(member);
    }
}
