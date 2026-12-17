package com.itta.toggleme.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.itta.toggleme.auth.exception.GoogleApiException;
import com.itta.toggleme.auth.exception.InvalidGoogleTokenException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class GoogleIdTokenVerifierTest {

    private static final String CLIENT_ID = "web-client.apps.googleusercontent.com";
    private static final String IOS_CLIENT_ID = "ios-client.apps.googleusercontent.com";

    private final RSAKey signingKey = generateKey();
    private final GoogleIdTokenVerifier verifier = verifierFor(signingKey, List.of(CLIENT_ID, IOS_CLIENT_ID));

    @Test
    void 올바른_토큰이면_구글_회원번호와_이름을_돌려준다() throws Exception {
        String token = sign(signingKey, claims("1234567890", CLIENT_ID).claim("name", "구글닉네임").build());

        GoogleUserInfo info = verifier.verify(token);

        assertThat(info.googleId()).isEqualTo("1234567890");
        assertThat(info.nickname()).isEqualTo("구글닉네임");
    }

    @Test
    void 이름이_없으면_닉네임은_null이다() throws Exception {
        String token = sign(signingKey, claims("1", CLIENT_ID).build());

        assertThat(verifier.verify(token).nickname()).isNull();
    }

    @Test
    void 허용한_클라이언트_ID_여러_개_중_어느_것이든_받는다() throws Exception {
        String token = sign(signingKey, claims("1", IOS_CLIENT_ID).build());

        assertThat(verifier.verify(token).googleId()).isEqualTo("1");
    }

    @Test
    void 발급자가_accounts_google_com_형태여도_받는다() throws Exception {
        String token = sign(signingKey, claims("1", CLIENT_ID).issuer("accounts.google.com").build());

        assertThat(verifier.verify(token).googleId()).isEqualTo("1");
    }

    @Test
    void 다른_앱용_토큰이면_거부한다() throws Exception {
        String token = sign(signingKey, claims("1", "someone-elses-app").build());

        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 구글이_발급하지_않은_토큰이면_거부한다() throws Exception {
        String token = sign(signingKey, claims("1", CLIENT_ID).issuer("https://evil.example.com").build());

        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 만료된_토큰이면_거부한다() throws Exception {
        String token = sign(signingKey, claims("1", CLIENT_ID)
                .expirationTime(Date.from(Instant.now().minusSeconds(3600))).build());

        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 서명이_다른_키로_만든_토큰이면_거부한다() throws Exception {
        String token = sign(generateKey(), claims("1", CLIENT_ID).build());

        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 토큰_모양이_아니면_거부한다() {
        assertThatThrownBy(() -> verifier.verify("not-a-jwt")).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 회원번호가_없거나_너무_길면_거부한다() throws Exception {
        String noSubject = sign(signingKey, new JWTClaimsSet.Builder().issuer("https://accounts.google.com")
                .audience(CLIENT_ID).expirationTime(Date.from(Instant.now().plusSeconds(600))).build());
        String tooLong = sign(signingKey, claims("1".repeat(101), CLIENT_ID).build());

        assertThatThrownBy(() -> verifier.verify(noSubject)).isInstanceOf(InvalidGoogleTokenException.class);
        assertThatThrownBy(() -> verifier.verify(tooLong)).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 클라이언트_ID를_설정하지_않으면_모든_토큰을_거부한다() throws Exception {
        GoogleIdTokenVerifier unconfigured = verifierFor(signingKey, List.of());
        String token = sign(signingKey, claims("1", CLIENT_ID).build());

        assertThatThrownBy(() -> unconfigured.verify(token)).isInstanceOf(InvalidGoogleTokenException.class);
    }

    @Test
    void 구글_공개키를_가져오지_못하면_502_오류로_알린다() {
        GoogleIdTokenVerifier broken = new GoogleIdTokenVerifier(
                token -> {
                    throw new JwtException("공개키 조회 실패");
                }, new GoogleProperties(List.of(CLIENT_ID)));

        assertThatThrownBy(() -> broken.verify("any.jwt.token")).isInstanceOf(GoogleApiException.class);
    }

    private static GoogleIdTokenVerifier verifierFor(RSAKey key, List<String> clientIds) {
        try {
            return new GoogleIdTokenVerifier(
                    NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build(), new GoogleProperties(clientIds));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static JWTClaimsSet.Builder claims(String subject, String audience) {
        return new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject(subject)
                .audience(audience)
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)));
    }

    private static String sign(RSAKey key, JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).keyID(key.getKeyID()).build(),
                claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static RSAKey generateKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("test-key").generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
