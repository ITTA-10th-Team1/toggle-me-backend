package com.itta.toggleme.member.repository;

import com.itta.toggleme.member.domain.MemberBlock;
import com.itta.toggleme.member.dto.BlockedMemberResponse;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface MemberBlockRepository extends Repository<MemberBlock, Long> {

    @Modifying
    @Query(value = """
            insert ignore into member_block (blocker_id, blocked_id, created_at, updated_at)
            values (:blockerId, :blockedId, utc_timestamp(6), utc_timestamp(6))
            """, nativeQuery = true)
    void insertIfAbsent(Long blockerId, Long blockedId);

    @Modifying
    @Query("delete from MemberBlock b where b.blocker.id = :blockerId and b.blocked.id = :blockedId")
    void deleteByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    boolean existsByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    @Query("""
            select count(b) > 0 from MemberBlock b
            where (b.blocker.id = :firstId and b.blocked.id = :secondId)
               or (b.blocker.id = :secondId and b.blocked.id = :firstId)
            """)
    boolean existsBetween(Long firstId, Long secondId);

    @Query("""
            select new com.itta.toggleme.member.dto.BlockedMemberResponse(m.id, m.handle, m.nickname)
            from MemberBlock b join b.blocked m
            where b.blocker.id = :blockerId
            order by b.id desc
            """)
    List<BlockedMemberResponse> findBlockedMembers(Long blockerId);
}
