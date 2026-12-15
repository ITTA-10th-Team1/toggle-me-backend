package com.itta.toggleme.follow.repository;

import com.itta.toggleme.follow.dto.MemberSearchResponse;
import com.itta.toggleme.member.domain.Member;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MemberSearchRepository extends Repository<Member, Long> {

    // 고유 ID 또는 닉네임 앞부분 일치(각각 인덱스 사용). 탈퇴·방 OFF 회원은 빼고, 나는 OFF여도 나온다
    @Query("""
            select new com.itta.toggleme.follow.dto.MemberSearchResponse(
                m.id, m.handle, m.nickname,
                case when exists (select 1 from Follow f where f.follower.id = :viewerId and f.followee = m)
                     then true else false end)
            from Member m
            where (m.handle like :prefix escape '!' or m.nickname like :prefix escape '!')
              and m.status = 'ACTIVE'
              and (m.id = :viewerId
                   or exists (select 1 from Room r where r.owner = m
                              and r.status = 'ACTIVE' and r.visibility = 'SOCIAL_ON'))
              and not exists (select 1 from MemberBlock b
                              where (b.blocker.id = :viewerId and b.blocked = m)
                                 or (b.blocked.id = :viewerId and b.blocker = m))
            order by m.handle
            """)
    List<MemberSearchResponse> searchByPrefix(
            @Param("viewerId") Long viewerId,
            @Param("prefix") String prefix,
            Limit limit
    );
}
