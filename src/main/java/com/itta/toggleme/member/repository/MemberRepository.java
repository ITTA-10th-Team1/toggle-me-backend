package com.itta.toggleme.member.repository;

import com.itta.toggleme.member.domain.Member;
import com.itta.toggleme.member.domain.MemberStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    long countByGuestTrueAndCreatedAtAfter(Instant since);

    // outer join·DISTINCT·집계를 넣으면 follow-on locking으로 바뀌어 잠금 보장이 깨진다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findByIdForUpdate(@Param("id") Long id);

    // 이 컬럼만 바꾸는 조건부 UPDATE라 동시에 다른 회원 정보가 바뀌어도 서로 덮어쓰지 않는다. 바뀐 행 수를 돌려준다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Member m set m.tutorialCompleted = true where m.id = :id and m.onboardingCompleted = true")
    int completeTutorial(@Param("id") Long id);

    // 팔로우와 차단이 같은 두 회원을 동시에 수정할 때 낮은 ID부터 잠근다
    @Query(value = "select id from member where id in (:firstId, :secondId) order by id for update", nativeQuery = true)
    List<Long> lockPair(Long firstId, Long secondId);

    @Query("select m.id from Member m where m.handle = :handle")
    Optional<Long> findIdByHandle(String handle);

    boolean existsByHandle(String handle);

    Optional<Member> findByHandleAndStatus(String handle, MemberStatus status);

    long countByStatusNot(MemberStatus status);

    @Query("select m.createdAt from Member m where m.createdAt >= :from")
    List<Instant> findCreatedAtSince(@Param("from") Instant from);

    long countByStatusNotAndCreatedAtGreaterThanEqual(MemberStatus status, Instant from);

    long countByStatusNotAndProfileCompletedTrueAndCreatedAtGreaterThanEqual(MemberStatus status, Instant from);

    // 회원 탈퇴의 마지막 삭제. 앞에서 읽어 둔 엔티티(지워진 회원을 가리키는 계정 등)가 커밋 때 다시 저장되지 않게 비운다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Member m where m.id = :id")
    void deleteMemberById(@Param("id") Long id);
}
