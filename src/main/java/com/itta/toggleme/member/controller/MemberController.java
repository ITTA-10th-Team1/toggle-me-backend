package com.itta.toggleme.member.controller;

import com.itta.toggleme.member.domain.ConsentType;
import com.itta.toggleme.member.dto.ConsentAgreeRequest;
import com.itta.toggleme.member.dto.OnboardingResponse;
import com.itta.toggleme.member.dto.HandleAvailabilityResponse;
import com.itta.toggleme.member.dto.MemberResponse;
import com.itta.toggleme.member.dto.MemberProfileUpdateRequest;
import com.itta.toggleme.member.service.ConsentService;
import com.itta.toggleme.member.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회원·온보딩", description = "내 정보, 프로필 설정, 온보딩")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members")
public class MemberController {

    private final MemberService memberService;
    private final ConsentService consentService;

    @Operation(summary = "고유 ID 사용 가능 여부 확인")
    @GetMapping("/handle-availability")
    public ResponseEntity<HandleAvailabilityResponse> checkHandle(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam String handle
    ) {
        MemberService.HandleAvailability result = memberService.checkHandleAvailability(
                Long.valueOf(jwt.getSubject()), handle);
        return ResponseEntity.ok(new HandleAvailabilityResponse(result.available(), result.reason()));
    }

    @Operation(summary = "내 정보 조회 (온보딩 단계 포함)")
    @GetMapping("/me")
    public ResponseEntity<MemberResponse> getMe(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(memberService.getMemberResponse(Long.valueOf(jwt.getSubject())));
    }

    @Operation(summary = "현재 버전 동의 기록")
    @PostMapping("/me/consents")
    public ResponseEntity<Void> agree(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ConsentAgreeRequest request
    ) {
        consentService.agree(Long.valueOf(jwt.getSubject()), request.types());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "현재 버전 AI 사진 분석 동의 철회")
    @DeleteMapping("/me/consents/{type}")
    public ResponseEntity<Void> withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable ConsentType type) {
        consentService.withdraw(Long.valueOf(jwt.getSubject()), type);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "프로필 설정 (닉네임·고유 ID)")
    @PatchMapping("/me/profile")
    public ResponseEntity<MemberResponse> updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody MemberProfileUpdateRequest request
    ) {
        return ResponseEntity.ok(memberService.updateProfile(
                Long.valueOf(jwt.getSubject()), request.handle(), request.nickname()));
    }

    @Operation(summary = "튜토리얼 봤음 처리", description = "온보딩을 마친 회원만 가능하다. 여러 번 불러도 204")
    @PatchMapping("/me/tutorial")
    public ResponseEntity<Void> completeTutorial(@AuthenticationPrincipal Jwt jwt) {
        memberService.completeTutorial(Long.valueOf(jwt.getSubject()));
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "온보딩 완료·방 생성", description = "켜진 가구를 모두 기본 디자인으로 둔 공개 방을 만든다. 요청 본문은 없다")
    @PostMapping("/onboarding")
    public ResponseEntity<OnboardingResponse> completeOnboarding(@AuthenticationPrincipal Jwt jwt) {
        Long roomId = memberService.completeOnboarding(Long.valueOf(jwt.getSubject()));
        return ResponseEntity.ok(new OnboardingResponse(roomId));
    }
}
