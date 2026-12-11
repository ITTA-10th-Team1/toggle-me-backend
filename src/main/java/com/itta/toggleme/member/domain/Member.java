package com.itta.toggleme.member.domain;

import com.itta.toggleme.global.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import com.itta.toggleme.member.exception.MemberSuspendedException;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

@Getter
@Entity
@DynamicUpdate
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String handle;

    @Column(nullable = false, length = 30)
    private String nickname;

    @Column(length = 500)
    private String profileObjectKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberStatus status;

    @Column(nullable = false)
    private boolean onboardingCompleted;

    @Column(nullable = false)
    private boolean profileCompleted;

    // 값은 MemberRepository.completeTutorial로만 바꾼다
    @Column(nullable = false)
    private boolean tutorialCompleted;

    private Member(String handle, String nickname) {
        this.handle = handle;
        this.nickname = nickname;
        this.status = MemberStatus.ACTIVE;
        this.onboardingCompleted = false;
    }

    public static Member create(String handle, String nickname) {
        return new Member(handle, nickname);
    }

    public void completeOnboarding() {
        this.onboardingCompleted = true;
    }

    public void updateProfile(String handle, String nickname) {
        this.handle = handle;
        this.nickname = nickname;
        this.profileCompleted = true;
    }

    public void requireNotSuspended() {
        if (status == MemberStatus.SUSPENDED) {
            throw new MemberSuspendedException();
        }
    }

    public void suspend() {
        if (status == MemberStatus.ACTIVE) {
            status = MemberStatus.SUSPENDED;
        }
    }

    public void unsuspend() {
        if (status == MemberStatus.SUSPENDED) {
            status = MemberStatus.ACTIVE;
        }
    }

    public OnboardingStep getOnboardingStep() {
        if (!profileCompleted) {
            return OnboardingStep.PROFILE;
        }
        return onboardingCompleted ? OnboardingStep.DONE : OnboardingStep.FURNITURE;
    }
}
