package com.itta.toggleme.auth.controller;

import com.itta.toggleme.auth.dto.GoogleLoginRequest;
import com.itta.toggleme.auth.dto.KakaoCodeLoginRequest;
import com.itta.toggleme.auth.dto.KakaoLoginRequest;
import com.itta.toggleme.auth.dto.LocalLoginRequest;
import com.itta.toggleme.auth.dto.LocalSignUpRequest;
import com.itta.toggleme.auth.dto.LoginIdAvailabilityRequest;
import com.itta.toggleme.auth.dto.LoginIdAvailabilityResponse;
import com.itta.toggleme.auth.dto.LoginIdReminderRequest;
import com.itta.toggleme.auth.dto.LoginResponse;
import com.itta.toggleme.auth.dto.RefreshTokenRequest;
import com.itta.toggleme.auth.dto.TokenResponse;
import com.itta.toggleme.auth.service.AuthService;
import com.itta.toggleme.auth.service.GuestService;
import com.itta.toggleme.auth.service.LocalAuthService;
import com.itta.toggleme.auth.service.LoginIdReminderService;
import com.itta.toggleme.auth.service.TokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "인증", description = "카카오·자체 계정 로그인, 토큰 갱신, 로그아웃")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final LocalAuthService localAuthService;
    private final TokenService tokenService;
    private final LoginIdReminderService loginIdReminderService;
    private final GuestService guestService;

    @Operation(summary = "카카오 로그인·회원가입 (첫 로그인이면 자동 가입)")
    @PostMapping("/oauth/kakao")
    public ResponseEntity<LoginResponse> loginWithKakao(@Valid @RequestBody KakaoLoginRequest request) {
        return ResponseEntity.ok(authService.loginWithKakao(request.accessToken()));
    }

    @Operation(summary = "웹 카카오 로그인·회원가입 (인가 코드, redirectUri는 코드를 받을 때 쓴 값과 같아야 함)")
    @PostMapping("/oauth/kakao/code")
    public ResponseEntity<LoginResponse> loginWithKakaoCode(@Valid @RequestBody KakaoCodeLoginRequest request) {
        return ResponseEntity.ok(authService.loginWithKakaoCode(request.code(), request.redirectUri()));
    }

    @Operation(summary = "구글 로그인·회원가입 (구글에서 받은 ID 토큰, 첫 로그인이면 자동 가입)")
    @PostMapping("/oauth/google")
    public ResponseEntity<LoginResponse> loginWithGoogle(@Valid @RequestBody GoogleLoginRequest request) {
        return ResponseEntity.ok(authService.loginWithGoogle(request.idToken()));
    }

    @Operation(summary = "비회원(게스트)으로 시작 (계정 없는 임시 회원, 로그인한 뒤 계정을 연결하면 기록이 이어진다)")
    @PostMapping("/guest")
    public ResponseEntity<LoginResponse> startGuest() {
        return ResponseEntity.ok(guestService.start());
    }

    @Operation(summary = "게스트를 아이디 계정으로 전환 (이메일 인증 후 받은 verificationToken 필요, nickname은 쓰지 않는다)")
    @PostMapping("/guest/convert/local")
    public ResponseEntity<LoginResponse> convertGuestToLocal(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody LocalSignUpRequest request
    ) {
        return ResponseEntity.ok(localAuthService.convertGuest(
                Long.valueOf(jwt.getSubject()), request.loginId(), request.email(),
                request.emailVerificationToken(), request.password()));
    }

    @Operation(summary = "게스트에 카카오 계정 연결 (이미 다른 회원이 쓰는 카카오 계정이면 409)")
    @PostMapping("/guest/convert/kakao")
    public ResponseEntity<LoginResponse> convertGuestToKakao(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody KakaoLoginRequest request
    ) {
        return ResponseEntity.ok(authService.convertGuestToKakao(Long.valueOf(jwt.getSubject()), request.accessToken()));
    }

    @Operation(summary = "웹에서 게스트에 카카오 계정 연결 (인가 코드, redirectUri는 코드를 받을 때 쓴 값과 같아야 함. "
            + "이미 다른 회원이 쓰는 카카오 계정이면 409)",
            description = "409 SOCIAL_ACCOUNT_ALREADY_LINKED: 이미 가입한 계정. 인가 코드는 이미 사용했으므로 "
                    + "일반 로그인하려면 카카오 인증을 다시 받아야 함. 409 GUEST_ONLY: 게스트가 아닌 회원")
    @PostMapping("/guest/convert/kakao/code")
    public ResponseEntity<LoginResponse> convertGuestToKakaoWithCode(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody KakaoCodeLoginRequest request
    ) {
        return ResponseEntity.ok(authService.convertGuestToKakaoWithCode(
                Long.valueOf(jwt.getSubject()), request.code(), request.redirectUri()));
    }

    @Operation(summary = "게스트에 구글 계정 연결 (이미 다른 회원이 쓰는 구글 계정이면 409)",
            description = "409 SOCIAL_ACCOUNT_ALREADY_LINKED: 이미 가입한 계정. 409 GUEST_ONLY: 게스트가 아닌 회원")
    @PostMapping("/guest/convert/google")
    public ResponseEntity<LoginResponse> convertGuestToGoogle(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        return ResponseEntity.ok(authService.convertGuestToGoogle(Long.valueOf(jwt.getSubject()), request.idToken()));
    }

    @Operation(summary = "자체 회원가입 (이메일 인증 후 받은 verificationToken 필요, 가입 즉시 토큰 발급)")
    @PostMapping("/signup")
    public ResponseEntity<LoginResponse> signUp(@Valid @RequestBody LocalSignUpRequest request) {
        LoginResponse response = localAuthService.signUp(
                request.loginId(), request.email(), request.emailVerificationToken(), request.password(),
                request.nickname());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "가입 전 아이디 사용 가능 여부 확인 (로그인 불필요)")
    @GetMapping("/login-id-availability")
    public ResponseEntity<LoginIdAvailabilityResponse> checkLoginId(
            @Valid @ModelAttribute LoginIdAvailabilityRequest request) {
        return ResponseEntity.ok(new LoginIdAvailabilityResponse(
                localAuthService.isLoginIdAvailable(request.loginId())));
    }

    @Operation(summary = "아이디 찾기 (가입된 자체 계정 이메일이면 아이디를 메일로 발송, 아니어도 204로 같은 응답)")
    @PostMapping("/login-id-reminder")
    public ResponseEntity<Void> sendLoginId(@Valid @RequestBody LoginIdReminderRequest request) {
        loginIdReminderService.sendLoginId(request.email());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "자체 로그인 (아이디·비밀번호)",
            description = "같은 곳에서 한 아이디를 5번(아이디를 바꿔 가며 30번) 틀리면 15분 동안 429 LOGIN_TOO_MANY_ATTEMPTS")
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LocalLoginRequest request,
                                               HttpServletRequest httpRequest) {
        // Nginx 뒤에서도 실제 접속 IP다(server.forward-headers-strategy: native)
        return ResponseEntity.ok(localAuthService.login(
                request.loginId(), request.password(), httpRequest.getRemoteAddr()));
    }

    @Operation(summary = "토큰 갱신 (Refresh Token은 1회용)")
    @PostMapping("/token/refresh")
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(tokenService.reissue(request.refreshToken()));
    }

    @Operation(summary = "로그아웃 (Refresh Token 폐기)")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        tokenService.revoke(Long.valueOf(jwt.getSubject()), request.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
