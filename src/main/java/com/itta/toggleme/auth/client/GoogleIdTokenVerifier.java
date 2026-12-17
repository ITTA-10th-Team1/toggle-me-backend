package com.itta.toggleme.auth.client;

import com.itta.toggleme.auth.exception.GoogleApiException;
import com.itta.toggleme.auth.exception.InvalidGoogleTokenException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * 앱·웹이 구글에서 받은 ID 토큰을 확인한다. 구글이 공개한 키로 서명과 만료를 확인하고(키는 받아서 캐시한다),
 * 발급자와 "우리 앱용인지(aud)"를 직접 검사한다. 우리 앱용인지 보지 않으면 다른 앱에서 받은 토큰으로 로그인할 수 있다.
 * 같은 이메일이라도 회원을 합치지 않으므로 이메일은 쓰지 않고, 구글 계정 고유번호(sub)와 이름만 쓴다.
 */
@Component
@EnableConfigurationProperties(GoogleProperties.class)
public class GoogleIdTokenVerifier {

    private static final String GOOGLE_JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";
    private static final List<String> ISSUERS = List.of("https://accounts.google.com", "accounts.google.com");
    // social_account.provider_user_id 길이(100)
    private static final int MAX_SUBJECT_LENGTH = 100;

    private final JwtDecoder decoder;
    private final GoogleProperties properties;

    @Autowired
    public GoogleIdTokenVerifier(GoogleProperties properties) {
        this(NimbusJwtDecoder.withJwkSetUri(GOOGLE_JWK_SET_URI).build(), properties);
    }

    // 테스트에서 서명 키를 바꿔 끼우려고 열어 둔다. 발급자·aud 검사는 같은 규칙을 쓴다
    GoogleIdTokenVerifier(JwtDecoder decoder, GoogleProperties properties) {
        this.decoder = decoder;
        this.properties = properties;
    }

    public GoogleUserInfo verify(String idToken) {
        Jwt jwt = decode(idToken);
        String subject = jwt.getSubject();
        boolean issuedByGoogle = ISSUERS.contains(jwt.getClaimAsString("iss"));
        boolean issuedForThisApp = jwt.getAudience() != null
                && jwt.getAudience().stream().anyMatch(properties.clientIds()::contains);
        boolean validSubject = subject != null && !subject.isBlank() && subject.length() <= MAX_SUBJECT_LENGTH;
        if (!issuedByGoogle || !issuedForThisApp || !validSubject) {
            throw new InvalidGoogleTokenException();
        }
        return new GoogleUserInfo(subject, jwt.getClaimAsString("name"));
    }

    private Jwt decode(String idToken) {
        try {
            return decoder.decode(idToken);
        } catch (BadJwtException e) {
            throw new InvalidGoogleTokenException();
        } catch (JwtException e) {
            // 서명용 공개키를 구글에서 받아 오지 못한 경우 등
            throw new GoogleApiException();
        }
    }
}
