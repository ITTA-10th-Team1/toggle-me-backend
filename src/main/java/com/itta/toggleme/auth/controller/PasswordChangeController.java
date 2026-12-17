package com.itta.toggleme.auth.controller;

import com.itta.toggleme.auth.dto.PasswordChangeRequest;
import com.itta.toggleme.auth.dto.TokenResponse;
import com.itta.toggleme.auth.service.PasswordChangeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "인증", description = "카카오·자체 계정 로그인, 토큰 갱신, 로그아웃")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth/password")
public class PasswordChangeController {

    private final PasswordChangeService passwordChangeService;

    @Operation(summary = "비밀번호 변경 (다른 기기는 로그아웃, 이 기기는 응답의 새 토큰으로 교체)")
    @PutMapping
    public ResponseEntity<TokenResponse> change(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody PasswordChangeRequest request
    ) {
        return ResponseEntity.ok(passwordChangeService.change(
                Long.valueOf(jwt.getSubject()), request.currentPassword(), request.newPassword()));
    }
}
