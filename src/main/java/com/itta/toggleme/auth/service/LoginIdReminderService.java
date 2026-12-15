package com.itta.toggleme.auth.service;

import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.domain.MemberStatus;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자체 계정의 아이디 찾기. 아이디는 화면에 돌려주지 않고 가입한 이메일로만 보낸다.
 * 가입 여부를 알 수 없게, 계정이 없거나 탈퇴한 이메일도 요청은 성공으로 응답하고 메일만 보내지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoginIdReminderService {

    private final LocalAccountRepository localAccountRepository;
    private final EmailVerificationService emailVerificationService;

    @Transactional
    public void sendLoginId(String rawEmail) {
        String email = LocalAccount.normalizeEmail(rawEmail);
        localAccountRepository.findWithMemberByEmail(email)
                .filter(account -> account.getMember().getStatus() != MemberStatus.WITHDRAWN)
                .ifPresent(account -> emailVerificationService.sendLoginId(email, account.getLoginId()));
    }
}
