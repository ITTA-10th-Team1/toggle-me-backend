package com.itta.toggleme.member.service;

import com.itta.toggleme.global.validation.DisallowedWordFilter;
import com.itta.toggleme.image.service.ImageCleanupService;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.dto.HandleUnavailableReason;
import com.itta.toggleme.member.dto.LoginType;
import com.itta.toggleme.member.dto.MemberResponse;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.repository.SocialAccountRepository;
import com.itta.toggleme.member.exception.HandleAlreadyExistsException;
import com.itta.toggleme.member.exception.HandleInvalidException;
import com.itta.toggleme.member.exception.HandleReservedException;
import com.itta.toggleme.member.exception.HandleGenerationFailedException;
import com.itta.toggleme.member.exception.GuestOnlyException;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.exception.MemberOnboardingAlreadyCompletedException;
import com.itta.toggleme.member.exception.MemberOnboardingRequiredException;
import com.itta.toggleme.member.exception.MemberProfileImageInvalidException;
import com.itta.toggleme.member.exception.MemberProfileRequiredException;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.room.service.RoomService;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {

    private static final String DEFAULT_NICKNAME = "토글러";
    private static final String GUEST_NICKNAME = "게스트";
    private static final int NICKNAME_MAX_LENGTH = 30;
    private static final String HANDLE_PREFIX = "user_";
    private static final String HANDLE_CHARACTERS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int HANDLE_RANDOM_LENGTH = 8;
    private static final int HANDLE_MAX_ATTEMPTS = 5;
    private static final int HANDLE_MIN_LENGTH = 3;
    private static final int HANDLE_MAX_LENGTH = 20;
    private static final Set<String> RESERVED_HANDLES = Set.of(
            "admin", "administrator", "root", "system", "support", "official", "toggleme", "toggle_me",
            "null", "undefined", "search"
    );

    private final MemberRepository memberRepository;
    private final LocalAccountRepository localAccountRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final RoomService roomService;
    private final ConsentService consentService;
    private final DisallowedWordFilter disallowedWordFilter;
    private final ItemRepository itemRepository;
    private final ImageService imageService;
    private final ImageCleanupService imageCleanupService;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public Member register(String nickname) {
        String normalizedNickname = normalizeNickname(nickname);
        disallowedWordFilter.validate(normalizedNickname);
        return saveNewMember(normalizedNickname);
    }

    @Transactional
    public Member registerSocial(String nickname) {
        String normalizedNickname = normalizeNickname(nickname);
        String safeNickname = disallowedWordFilter.containsDisallowedWord(normalizedNickname)
                ? DEFAULT_NICKNAME : normalizedNickname;
        return saveNewMember(safeNickname);
    }

    @Transactional
    public Member registerGuest() {
        return memberRepository.save(Member.createGuest(generateUniqueHandle(), GUEST_NICKNAME));
    }

    /** 게스트의 계정 전환 때 쓴다. 회원 행을 잠가 동시 전환·탈퇴와 섞이지 않게 하고, 게스트가 아니면 거부한다. */
    @Transactional
    public Member lockGuest(Long memberId) {
        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
        member.requireNotSuspended();
        if (!member.isGuest()) {
            throw new GuestOnlyException();
        }
        return member;
    }

    private Member saveNewMember(String nickname) {
        Member member = Member.create(generateUniqueHandle(), nickname);
        return memberRepository.save(member);
    }

    @Transactional
    public Long completeOnboarding(Long memberId) {
        // 트랜잭션의 첫 DB 읽기여야 동시 요청이 앞선 요청이 만든 방을 본다. 앞에 일반 조회를 추가하지 말 것
        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
        consentService.requireRequired(memberId);
        if (!member.isProfileCompleted()) {
            throw new MemberProfileRequiredException();
        }
        Long roomId = roomService.createRoomWithAllFurniture(member);
        member.completeOnboarding();
        return roomId;
    }

    // 여러 번 불러도 결과가 같다. 바뀐 행이 없으면 없는 회원(404)·온보딩 전(409)·이미 봄(그대로 성공)을 구분한다
    @Transactional
    public void completeTutorial(Long memberId) {
        if (memberRepository.completeTutorial(memberId) > 0) {
            return;
        }
        if (!getMember(memberId).isOnboardingCompleted()) {
            throw new MemberOnboardingRequiredException();
        }
    }

    public Member getMember(Long memberId) {
        return memberRepository.findById(memberId).orElseThrow(MemberNotFoundException::new);
    }

    public MemberResponse getMemberResponse(Long memberId) {
        return toMyResponse(getMember(memberId));
    }

    /** 본인에게만 내려주는 응답이다. 이메일이 들어 있으므로 다른 회원 조회에 쓰지 않는다. */
    public MemberResponse toMyResponse(Member member) {
        String imageKey = member.getProfileObjectKey();
        String imageUrl = imageKey == null ? null : imageService.createViewUrl(imageKey);
        ConsentService.ConsentStatus status = consentService.getStatus(member.getId());
        if (member.isGuest()) {
            return MemberResponse.of(member, LoginType.GUEST, null, imageUrl,
                    status.missingConsents(), status.aiPhotoConsented());
        }
        Optional<LocalAccount> localAccount = localAccountRepository.findByMemberId(member.getId());
        if (localAccount.isPresent()) {
            return MemberResponse.of(member, LoginType.LOCAL, localAccount.get().getEmail(), imageUrl,
                    status.missingConsents(), status.aiPhotoConsented());
        }
        LoginType loginType = socialAccountRepository.findAllByMemberId(member.getId()).stream()
                .findFirst()
                .map(account -> toLoginType(account.getProvider()))
                .orElse(null);
        return MemberResponse.of(member, loginType, null, imageUrl,
                status.missingConsents(), status.aiPhotoConsented());
    }

    private LoginType toLoginType(SocialProvider provider) {
        return switch (provider) {
            case KAKAO -> LoginType.KAKAO;
            case GOOGLE -> LoginType.GOOGLE;
        };
    }

    @Transactional
    public MemberResponse updateProfileImage(Long memberId, String imageKey) {
        Member member = lockMemberForProfileImageChange(memberId);
        if (itemRepository.existsByImageKey(imageKey) || !imageService.isUploadedBy(memberId, imageKey)) {
            throw new MemberProfileImageInvalidException();
        }
        String previousKey = member.getProfileObjectKey();
        if (!imageKey.equals(previousKey)) {
            member.changeProfileImage(imageKey);
            imageCleanupService.deleteIfUnusedAfterCommit(memberId, previousKey);
        }
        return toMyResponse(member);
    }

    @Transactional
    public void deleteProfileImage(Long memberId) {
        Member member = lockMemberForProfileImageChange(memberId);
        String imageKey = member.getProfileObjectKey();
        member.changeProfileImage(null);
        imageCleanupService.deleteIfUnusedAfterCommit(memberId, imageKey);
    }

    private Member lockMemberForProfileImageChange(Long memberId) {
        // 기록 생성·사진 정리와 같은 회원 행을 먼저 잠근다.
        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
        member.requireNotSuspended();
        return member;
    }

    /** 닉네임만 바꾼다. 온보딩 단계와 상관없이 되고, 닉네임은 중복을 허용한다. */
    @Transactional
    public Member updateNickname(Long memberId, String rawNickname) {
        Member member = getMember(memberId);
        member.requireNotSuspended();
        String nickname = rawNickname.strip();
        disallowedWordFilter.validate(nickname);
        member.changeNickname(nickname);
        return member;
    }

    public HandleAvailability checkHandleAvailability(Long memberId, String candidate) {
        Member member = getMember(memberId);
        String handle = normalizeHandle(candidate);
        HandleUnavailableReason reason = handleReason(handle);
        if (reason != null) {
            return new HandleAvailability(false, reason);
        }
        if (handle.equals(member.getHandle())) {
            return new HandleAvailability(true, null);
        }
        boolean exists = memberRepository.existsByHandle(handle);
        return new HandleAvailability(!exists, exists ? HandleUnavailableReason.DUPLICATED : null);
    }

    @Transactional
    public MemberResponse updateProfile(Long memberId, String rawHandle, String rawNickname) {
        Member member = getMember(memberId);
        if (member.isProfileCompleted() && member.isOnboardingCompleted()) {
            throw new MemberOnboardingAlreadyCompletedException();
        }
        String handle = normalizeHandle(rawHandle);
        disallowedWordFilter.validate(handle);
        disallowedWordFilter.validate(rawNickname);
        HandleUnavailableReason reason = handleReason(handle);
        if (reason == HandleUnavailableReason.INVALID_FORMAT) {
            throw new HandleInvalidException();
        }
        if (reason == HandleUnavailableReason.RESERVED) {
            throw new HandleReservedException();
        }
        if (!handle.equals(member.getHandle()) && memberRepository.existsByHandle(handle)) {
            throw new HandleAlreadyExistsException();
        }
        String nickname = rawNickname.strip();
        member.updateProfile(handle, nickname);
        try {
            memberRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new HandleAlreadyExistsException();
        }
        return toMyResponse(member);
    }

    private String normalizeHandle(String candidate) {
        return candidate.strip().toLowerCase(Locale.ROOT);
    }

    private HandleUnavailableReason handleReason(String handle) {
        if (handle.length() < HANDLE_MIN_LENGTH || handle.length() > HANDLE_MAX_LENGTH
                || !handle.matches("[a-z0-9_]+")) {
            return HandleUnavailableReason.INVALID_FORMAT;
        }
        if (handle.startsWith(HANDLE_PREFIX) || RESERVED_HANDLES.contains(handle)) {
            return HandleUnavailableReason.RESERVED;
        }
        return null;
    }

    public record HandleAvailability(boolean available, HandleUnavailableReason reason) { }

    private String generateUniqueHandle() {
        for (int attempt = 0; attempt < HANDLE_MAX_ATTEMPTS; attempt++) {
            String handle = HANDLE_PREFIX + randomString(HANDLE_RANDOM_LENGTH);
            if (!memberRepository.existsByHandle(handle)) {
                return handle;
            }
        }
        throw new HandleGenerationFailedException();
    }

    private String randomString(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(HANDLE_CHARACTERS.charAt(random.nextInt(HANDLE_CHARACTERS.length())));
        }
        return builder.toString();
    }

    private String normalizeNickname(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            return DEFAULT_NICKNAME;
        }
        String trimmed = nickname.strip();
        return trimmed.length() > NICKNAME_MAX_LENGTH ? trimmed.substring(0, NICKNAME_MAX_LENGTH) : trimmed;
    }
}
