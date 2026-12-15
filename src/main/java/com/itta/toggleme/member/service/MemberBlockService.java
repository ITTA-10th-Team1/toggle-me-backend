package com.itta.toggleme.member.service;

import com.itta.toggleme.follow.repository.FollowRepository;
import com.itta.toggleme.member.dto.BlockedMemberResponse;
import com.itta.toggleme.member.exception.BlockSelfException;
import com.itta.toggleme.member.exception.MemberNotFoundException;
import com.itta.toggleme.member.repository.MemberBlockRepository;
import com.itta.toggleme.member.repository.MemberRepository;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberBlockService {

    private final MemberRepository memberRepository;
    private final MemberBlockRepository memberBlockRepository;
    private final FollowRepository followRepository;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void block(Long memberId, String handle) {
        Long targetId = findTargetId(memberId, handle);
        if (memberRepository.lockPair(memberId, targetId).size() != 2) {
            throw new MemberNotFoundException();
        }
        memberBlockRepository.insertIfAbsent(memberId, targetId);
        followRepository.deleteBetween(memberId, targetId);
    }

    @Transactional
    public void unblock(Long memberId, String handle) {
        Long targetId = findTargetId(memberId, handle);
        memberBlockRepository.deleteByBlockerIdAndBlockedId(memberId, targetId);
    }

    public List<BlockedMemberResponse> getBlocks(Long memberId) {
        return memberBlockRepository.findBlockedMembers(memberId);
    }

    private Long findTargetId(Long memberId, String handle) {
        Long targetId = memberRepository.findIdByHandle(handle.strip().toLowerCase(Locale.ROOT))
                .orElseThrow(MemberNotFoundException::new);
        if (targetId.equals(memberId)) {
            throw new BlockSelfException();
        }
        return targetId;
    }
}
