package com.itta.toggleme.member.dto;

import jakarta.validation.constraints.Size;

/**
 * 탈퇴 전 본인 확인. 계정 종류에 맞는 값 하나만 보낸다. 토큰만 훔쳐서는 탈퇴할 수 없게 한다.
 * - 아이디·비밀번호 계정: password
 * - 카카오 계정(앱): 카카오 SDK로 다시 로그인해 받은 kakaoAccessToken
 * - 구글 계정: 구글로 다시 로그인해 받은 googleIdToken
 * - 카카오 계정(웹): 다시 로그인해 받은 인가 코드 kakaoCode와 그때 쓴 redirectUri
 */
public record MemberDeleteRequest(
        @Size(max = 100) String password,
        @Size(max = 2000) String kakaoAccessToken,
        @Size(max = 1000) String kakaoCode,
        @Size(max = 500) String redirectUri,
        @Size(max = 4000) String googleIdToken
) {
    @Override
    public String toString() {
        return "MemberDeleteRequest[password=***, kakaoAccessToken=***, kakaoCode=***, googleIdToken=***, redirectUri="
                + redirectUri + "]";
    }
}
