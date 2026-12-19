package com.itta.toggleme.member.dto;

import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.OnboardingStep;
import java.time.Instant;
import java.util.List;

/**
 * @param loginType 로그인 방식. 연결된 계정이 하나도 없는 일반 회원이면 null
 * @param email     아이디·비밀번호 계정의 이메일. 그 외 로그인 방식은 null
 */
public record MemberResponse(
        Long memberId,
        String handle,
        String nickname,
        boolean profileCompleted,
        OnboardingStep onboardingStep,
        boolean tutorialCompleted,
        boolean guest,
        Instant createdAt,
        LoginType loginType,
        String email,
        List<ConsentType> missingConsents,
        boolean aiPhotoConsented
) {
    public static MemberResponse of(
            Member member,
            LoginType loginType,
            String email,
            List<ConsentType> missingConsents,
            boolean aiPhotoConsented
    ) {
        return new MemberResponse(
                member.getId(),
                member.getHandle(),
                member.getNickname(),
                member.isProfileCompleted(),
                member.getOnboardingStep(),
                member.isTutorialCompleted(),
                member.isGuest(),
                member.getCreatedAt(),
                loginType,
                email,
                missingConsents,
                aiPhotoConsented
        );
    }
}
