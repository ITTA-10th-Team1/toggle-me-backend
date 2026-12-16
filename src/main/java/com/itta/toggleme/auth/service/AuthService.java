package com.itta.toggleme.auth.service;

import com.itta.toggleme.auth.client.KakaoClient;
import com.itta.toggleme.auth.client.KakaoOAuthClient;
import com.itta.toggleme.auth.client.KakaoUserInfo;
import com.itta.toggleme.auth.dto.LoginResponse;
import com.itta.toggleme.member.domain.SocialProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 카카오 API 호출은 트랜잭션 밖에서 하고, 가입·로그인은 {@link SocialLoginService}에 맡긴다. */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final KakaoClient kakaoClient;
    private final KakaoOAuthClient kakaoOAuthClient;
    private final SocialLoginService socialLoginService;
    private final GuestService guestService;

    public LoginResponse loginWithKakao(String kakaoAccessToken) {
        KakaoUserInfo kakaoUser = kakaoClient.getUserInfo(kakaoAccessToken);
        return socialLoginService.login(SocialProvider.KAKAO, kakaoUser.kakaoId(), kakaoUser.nickname());
    }

    // 웹: 인가 코드를 카카오 토큰으로 바꾼 뒤 앱 로그인과 같은 흐름(앱 ID 확인 → 가입·로그인)을 탄다
    public LoginResponse loginWithKakaoCode(String code, String redirectUri) {
        return loginWithKakao(kakaoOAuthClient.exchangeCode(code, redirectUri));
    }

    // 게스트가 카카오 계정을 연결한다. 카카오 확인(외부 호출)은 트랜잭션 밖에서 한다
    public LoginResponse convertGuestToKakao(Long memberId, String kakaoAccessToken) {
        KakaoUserInfo kakaoUser = kakaoClient.getUserInfo(kakaoAccessToken);
        return guestService.linkSocial(memberId, SocialProvider.KAKAO, kakaoUser.kakaoId());
    }
}
