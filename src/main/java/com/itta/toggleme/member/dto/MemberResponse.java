package com.itta.toggleme.member.dto;

import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.OnboardingStep;
import java.util.List;

public record MemberResponse(
        Long memberId,
        String handle,
        String nickname,
        boolean profileCompleted,
        OnboardingStep onboardingStep,
        boolean tutorialCompleted,
        boolean guest,
        List<ConsentType> missingConsents,
        boolean aiPhotoConsented
) {
    public static MemberResponse from(Member member, List<ConsentType> missingConsents, boolean aiPhotoConsented) {
        return new MemberResponse(
                member.getId(),
                member.getHandle(),
                member.getNickname(),
                member.isProfileCompleted(),
                member.getOnboardingStep(),
                member.isTutorialCompleted(),
                member.isGuest(),
                missingConsents,
                aiPhotoConsented
        );
    }
}
