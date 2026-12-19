package com.itta.toggleme.member.service;

import com.itta.toggleme.auth.client.GoogleIdTokenVerifier;
import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoOAuthClient;
import com.itta.toggleme.auth.client.KakaoUnlinkClient;
import com.itta.toggleme.auth.exception.InvalidGoogleTokenException;
import com.itta.toggleme.auth.exception.InvalidKakaoTokenException;
import com.itta.toggleme.auth.repository.EmailVerificationRepository;
import com.itta.toggleme.auth.repository.RefreshTokenRepository;
import com.itta.toggleme.follow.repository.FollowRepository;
import com.itta.toggleme.image.repository.ImageAnalysisRepository;
import com.itta.toggleme.image.service.ImageService;
import com.itta.toggleme.item.repository.ItemRepository;
import com.itta.toggleme.member.domain.LocalAccount;
import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.SocialAccount;
import com.itta.toggleme.member.domain.SocialProvider;
import com.itta.toggleme.member.dto.MemberDeleteRequest;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.exception.WithdrawalReauthFailedException;
import com.itta.toggleme.member.repository.LocalAccountRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import com.itta.toggleme.member.repository.SocialAccountRepository;
import com.itta.toggleme.report.repository.ReportRepository;
import com.itta.toggleme.room.repository.RoomFloorRepository;
import com.itta.toggleme.room.repository.RoomFurnitureRepository;
import com.itta.toggleme.room.repository.RoomRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * 회원 탈퇴. 회원 행과 회원이 만든 데이터를 모두 지운다(기준 데이터인 room_style·furniture_*는 남긴다).
 * 다른 회원이 이 회원을 대상으로 접수한 신고는 탈퇴 시각만 남기고 1년 뒤 ReportRetentionScheduler가 지운다.
 * 토큰만 훔쳐서는 탈퇴할 수 없게 본인 확인(비밀번호 또는 카카오 재로그인)을 먼저 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberWithdrawalService {

    private final MemberRepository memberRepository;
    private final LocalAccountRepository localAccountRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final ItemRepository itemRepository;
    private final ImageAnalysisRepository imageAnalysisRepository;
    private final RoomFurnitureRepository roomFurnitureRepository;
    private final RoomFloorRepository roomFloorRepository;
    private final RoomRepository roomRepository;
    private final FollowRepository followRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final ReportRepository reportRepository;
    private final PasswordEncoder passwordEncoder;
    private final KakaoClient kakaoClient;
    private final KakaoOAuthClient kakaoOAuthClient;
    private final KakaoUnlinkClient kakaoUnlinkClient;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final ImageService imageService;
    private final PlatformTransactionManager transactionManager;

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void withdraw(Long memberId, MemberDeleteRequest request) {
        TransactionTemplate readTransaction = new TransactionTemplate(transactionManager);
        readTransaction.setReadOnly(true);
        WithdrawalAccounts accounts = readTransaction.execute(status -> {
            Member member = memberRepository.findById(memberId).orElseThrow(MemberNotFoundException::new);
            return snapshotAccounts(member.isGuest(), localAccountRepository.findByMemberId(memberId),
                    socialAccountRepository.findAllByMemberId(memberId));
        });

        // 비밀번호 비교와 카카오 HTTP 요청은 DB 연결과 행 잠금 없이 수행한다
        verifyIdentity(accounts, request);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> deleteMember(memberId, accounts));
    }

    private void deleteMember(Long memberId, WithdrawalAccounts verifiedAccounts) {
        // 트랜잭션의 첫 읽기로 회원 행을 잠가 동시 탈퇴·기록 저장과 섞이지 않게 한다
        Member lockedMember = memberRepository.findByIdForUpdate(memberId).orElseThrow(MemberNotFoundException::new);
        // 자체 계정 행도 잠가 비밀번호 재확인과 삭제 사이에 재설정되지 않게 한다
        WithdrawalAccounts accounts = snapshotAccounts(lockedMember.isGuest(),
                localAccountRepository.findByMemberIdForUpdate(memberId),
                socialAccountRepository.findAllByMemberId(memberId));
        if (!accounts.equals(verifiedAccounts)) {
            throw new WithdrawalReauthFailedException();
        }

        itemRepository.deleteAllByMemberId(memberId);
        // 기록 삭제 뒤에 찍는다. 기록 신고는 기록 행을 잠그므로, 동시에 들어오던 신고까지 빠짐없이 잡힌다
        reportRepository.markTargetWithdrawn(memberId, Instant.now());
        imageAnalysisRepository.deleteAllByMemberId(memberId);
        roomFurnitureRepository.deleteAllByOwnerId(memberId);
        roomFloorRepository.deleteAllByOwnerId(memberId);
        roomRepository.deleteAllByOwnerId(memberId);
        followRepository.deleteAllByMemberId(memberId);
        refreshTokenRepository.deleteAllByMemberId(memberId);
        socialAccountRepository.deleteAllByMemberId(memberId);
        if (accounts.local() != null) {
            emailVerificationRepository.deleteAllByEmail(accounts.local().email());
        }
        localAccountRepository.deleteAllByMemberId(memberId);
        memberRepository.deleteMemberById(memberId);

        List<String> kakaoUserIds = accounts.social().stream()
                .filter(account -> account.provider() == SocialProvider.KAKAO)
                .map(SocialCredentials::providerUserId)
                .toList();
        // DB 삭제가 확정된 뒤에만 외부를 정리한다. 실패해도 탈퇴는 그대로 성공이고 로그만 남긴다(키·회원번호는 남기지 않는다)
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    imageService.deleteAllUploadedBy(memberId);
                } catch (RuntimeException e) {
                    log.warn("Withdrawal image cleanup failed for member {}: {}", memberId,
                            e.getClass().getSimpleName());
                }
                kakaoUserIds.forEach(kakaoUnlinkClient::unlink);
            }
        });
    }

    private WithdrawalAccounts snapshotAccounts(
            boolean guest, Optional<LocalAccount> localAccount, List<SocialAccount> socialAccounts
    ) {
        LocalCredentials local = localAccount
                .map(account -> new LocalCredentials(account.getId(), account.getEmail(), account.getPasswordHash()))
                .orElse(null);
        Set<SocialCredentials> social = socialAccounts.stream()
                .map(account -> new SocialCredentials(
                        account.getId(), account.getProvider(), account.getProviderUserId()))
                .collect(Collectors.toUnmodifiableSet());
        return new WithdrawalAccounts(guest, local, social);
    }

    // 게스트는 증명할 계정이 없어 토큰만으로 지울 수 있다. 아이디·비밀번호 계정이 있으면 비밀번호로, 없으면 구글 또는 카카오 재로그인으로 확인한다.
    // 확인 뒤 삭제 전에 게스트가 계정을 연결하면 deleteMember의 스냅숏 비교에서 걸린다
    private void verifyIdentity(WithdrawalAccounts accounts, MemberDeleteRequest request) {
        if (accounts.guest()) {
            return;
        }
        if (accounts.local() != null) {
            String password = request == null ? null : request.password();
            if (password == null || !passwordEncoder.matches(password, accounts.local().passwordHash())) {
                throw new WithdrawalReauthFailedException();
            }
            return;
        }
        if (request != null && StringUtils.hasText(request.googleIdToken())) {
            String googleUserId = reauthenticatedGoogleUserId(request.googleIdToken());
            boolean ownsGoogleAccount = accounts.social().stream().anyMatch(account ->
                    account.provider() == SocialProvider.GOOGLE && account.providerUserId().equals(googleUserId));
            if (!ownsGoogleAccount) {
                throw new WithdrawalReauthFailedException();
            }
            return;
        }
        String kakaoUserId = reauthenticatedKakaoUserId(request);
        boolean ownsAccount = accounts.social().stream().anyMatch(account ->
                account.provider() == SocialProvider.KAKAO && account.providerUserId().equals(kakaoUserId));
        if (!ownsAccount) {
            throw new WithdrawalReauthFailedException();
        }
    }

    // 구글 공개키 조회 실패는 502(GOOGLE_API_ERROR) 그대로, 토큰이 틀렸으면 400으로 바꾼다
    private String reauthenticatedGoogleUserId(String idToken) {
        try {
            return googleIdTokenVerifier.verify(idToken).googleId();
        } catch (InvalidGoogleTokenException e) {
            throw new WithdrawalReauthFailedException();
        }
    }

    // 카카오 서버 장애는 502(KAKAO_API_ERROR) 그대로, 토큰·코드가 틀렸으면 400으로 바꾼다
    private String reauthenticatedKakaoUserId(MemberDeleteRequest request) {
        if (request == null) {
            throw new WithdrawalReauthFailedException();
        }
        try {
            String accessToken = request.kakaoAccessToken();
            if (!StringUtils.hasText(accessToken)) {
                if (!StringUtils.hasText(request.kakaoCode()) || !StringUtils.hasText(request.redirectUri())) {
                    throw new WithdrawalReauthFailedException();
                }
                accessToken = kakaoOAuthClient.exchangeCode(request.kakaoCode(), request.redirectUri());
            }
            return kakaoClient.getUserInfo(accessToken).kakaoId();
        } catch (InvalidKakaoTokenException e) {
            throw new WithdrawalReauthFailedException();
        }
    }

    private record WithdrawalAccounts(boolean guest, LocalCredentials local, Set<SocialCredentials> social) {
    }

    private record LocalCredentials(Long id, String email, String passwordHash) {
    }

    private record SocialCredentials(Long id, SocialProvider provider, String providerUserId) {
    }
}
