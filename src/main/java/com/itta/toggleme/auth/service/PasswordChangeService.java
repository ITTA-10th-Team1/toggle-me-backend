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
        LocalAccount account = localAccountRepository.findByMemberIdForUpdate(memberId)
                .orElseThrow(LocalAccountRequiredException::new);
        if (!passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            throw new CurrentPasswordMismatchException();
        }

        account.changePasswordHash(passwordEncoder.encode(newPassword));
        tokenService.revokeAll(memberId);
        return tokenService.issue(member);
    }
}
