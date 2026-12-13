package com.itta.toggleme.member.repository;

import com.itta.toggleme.member.domain.LocalAccount;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LocalAccountRepository extends JpaRepository<LocalAccount, Long> {

    @Query("""
            select la from LocalAccount la
            join fetch la.member
            where la.loginId = :loginId
            """)
    Optional<LocalAccount> findWithMemberByLoginId(String loginId);

    @Query("""
            select la from LocalAccount la
            join fetch la.member
            where la.email = :email
            """)
    Optional<LocalAccount> findWithMemberByEmail(String email);

    boolean existsByLoginId(String loginId);

    boolean existsByEmail(String email);

    @Query("select la from LocalAccount la where la.member.id = :memberId")
    Optional<LocalAccount> findByMemberId(@Param("memberId") Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select la from LocalAccount la where la.member.id = :memberId")
    Optional<LocalAccount> findByMemberIdForUpdate(@Param("memberId") Long memberId);

    // 회원 탈퇴
    @Modifying
    @Query("delete from LocalAccount la where la.member.id = :memberId")
    void deleteAllByMemberId(@Param("memberId") Long memberId);
}
