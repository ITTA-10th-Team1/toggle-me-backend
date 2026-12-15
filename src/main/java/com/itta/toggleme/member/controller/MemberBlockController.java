package com.itta.toggleme.member.controller;

import com.itta.toggleme.member.dto.BlockedMemberResponse;
import com.itta.toggleme.member.service.MemberBlockService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members")
public class MemberBlockController {

    private final MemberBlockService memberBlockService;

    @PutMapping("/{handle}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@AuthenticationPrincipal Jwt jwt, @PathVariable String handle) {
        memberBlockService.block(Long.valueOf(jwt.getSubject()), handle);
    }

    @DeleteMapping("/{handle}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@AuthenticationPrincipal Jwt jwt, @PathVariable String handle) {
        memberBlockService.unblock(Long.valueOf(jwt.getSubject()), handle);
    }

    @GetMapping("/me/blocks")
    public List<BlockedMemberResponse> getBlocks(@AuthenticationPrincipal Jwt jwt) {
        return memberBlockService.getBlocks(Long.valueOf(jwt.getSubject()));
    }
}
