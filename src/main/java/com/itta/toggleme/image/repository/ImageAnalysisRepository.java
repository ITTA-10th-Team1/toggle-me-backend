package com.itta.toggleme.image.repository;

import com.itta.toggleme.image.domain.ImageAnalysis;
import com.itta.toggleme.image.domain.ImageAnalysisStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ImageAnalysisRepository extends JpaRepository<ImageAnalysis, Long> {

    Optional<ImageAnalysis> findByIdAndMemberId(Long id, Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select analysis from ImageAnalysis analysis where analysis.id = :id and analysis.member.id = :memberId")
    Optional<ImageAnalysis> findByIdAndMemberIdForUpdate(@Param("id") Long id, @Param("memberId") Long memberId);

    // 분석 스레드는 트랜잭션 밖이라 가구를 함께 읽어 온다
    @Query("select analysis from ImageAnalysis analysis left join fetch analysis.furnitureType where analysis.id = :id")
    Optional<ImageAnalysis> findByIdWithFurnitureType(@Param("id") Long id);

    // 같은 사진·같은 가구의 재사용 가능한 분석을 최근 순으로 읽는다.
    // 자동 분석은 빈 후보도 정상 완료다. 후보 필드가 없던 옛 완료 행만 제외한다.
    @Query("""
            select analysis from ImageAnalysis analysis
            where analysis.member.id = :memberId
              and analysis.imageKey = :imageKey
              and ((:furnitureTypeId is null and analysis.furnitureType is null)
                   or analysis.furnitureType.id = :furnitureTypeId)
              and ((analysis.status = com.itta.toggleme.image.domain.ImageAnalysisStatus.COMPLETED
                    and (:furnitureTypeId is not null
                         or function('json_contains_path' as Integer, analysis.result, 'one', '$.candidates') = 1))
                   or (analysis.status = com.itta.toggleme.image.domain.ImageAnalysisStatus.PENDING
                       and analysis.createdAt > :pendingSince))
            order by analysis.id desc
            """)
    List<ImageAnalysis> findReusable(
            @Param("memberId") Long memberId,
            @Param("imageKey") String imageKey,
            @Param("furnitureTypeId") Long furnitureTypeId,
            @Param("pendingSince") Instant pendingSince
    );

    // 기록 상세에서 신고할 분석을 찾는다. 같은 사진의 완료된 분석 중 기록의 가구로 분석한 것을 먼저, 없으면 가구 없이 분석한 것을 쓴다.
    // 같은 순위에서는 최근 분석
    @Query("""
            select analysis.id from ImageAnalysis analysis
            where analysis.member.id = :memberId
              and analysis.imageKey = :imageKey
              and analysis.status = com.itta.toggleme.image.domain.ImageAnalysisStatus.COMPLETED
              and (analysis.furnitureType is null or analysis.furnitureType.id = :furnitureTypeId)
            order by case when analysis.furnitureType is null then 1 else 0 end, analysis.id desc
            """)
    List<Long> findCompletedIdsForItem(
            @Param("memberId") Long memberId,
            @Param("imageKey") String imageKey,
            @Param("furnitureTypeId") Long furnitureTypeId,
            Limit limit
    );

    // 대시보드용. 상태와 시작·끝 시각만 읽는다
    @Query("""
            select analysis.status as status, analysis.createdAt as createdAt, analysis.updatedAt as updatedAt
            from ImageAnalysis analysis
            where analysis.createdAt >= :from
            """)
    List<Timing> findTimingsSince(@Param("from") Instant from);

    interface Timing {
        ImageAnalysisStatus getStatus();

        Instant getCreatedAt();

        Instant getUpdatedAt();
    }

    long countByMemberIdAndStatusAndCreatedAtAfter(Long memberId, ImageAnalysisStatus status, Instant createdAt);

    long countByMemberIdAndCreatedAtGreaterThanEqual(Long memberId, Instant createdAt);

    // 회원 탈퇴
    @Modifying
    @Query("delete from ImageAnalysis a where a.member.id = :memberId")
    void deleteAllByMemberId(@Param("memberId") Long memberId);
}
