package com.itta.toggleme.item.repository;

import com.itta.toggleme.item.domain.Item;
import com.itta.toggleme.item.domain.ItemVisibility;
import com.itta.toggleme.member.domain.MemberStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemRepository extends JpaRepository<Item, Long> {

    String OWNER_CAN_SEE = " (item.hiddenReason is null "
            + "or item.hiddenReason not in ('CHILD_SAFETY', 'ADMIN_CHILD_SAFETY')) ";

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select item from Item item where item.id = :id")
    Optional<Item> findByIdForUpdate(Long id);

    @Query("select item from Item item where item.member.id = :memberId "
            + "and (:furnitureTypeId is null or item.furnitureType.id = :furnitureTypeId) "
            + "and (:floorNumber is null or item.floorNumber = :floorNumber) "
            + "and item.recordedOn = :recordedOn and " + OWNER_CAN_SEE + "order by item.id")
    List<Item> findOwnerItemsByDate(
            Long memberId,
            Long furnitureTypeId,
            Integer floorNumber,
            LocalDate recordedOn
    );

    @Query("select item from Item item where item.member.id = :memberId "
            + "and (:furnitureTypeId is null or item.furnitureType.id = :furnitureTypeId) "
            + "and (:floorNumber is null or item.floorNumber = :floorNumber) "
            + "and item.recordedOn between :from and :to and " + OWNER_CAN_SEE + "order by item.recordedOn, item.id")
    List<Item> findOwnerItemsByDateRange(
            Long memberId,
            Long furnitureTypeId,
            Integer floorNumber,
            LocalDate from,
            LocalDate to
    );

    @Query("""
            select type.id as furnitureTypeId, type.name as name, count(item) as itemCount
            from Item item join item.furnitureType type
            where item.member.id = :memberId
              and item.recordedOn between :from and :to
              and """ + OWNER_CAN_SEE + """
            group by type.id, type.name, type.displayOrder
            order by count(item) desc, type.displayOrder, type.id
            """)
    List<CalendarFurnitureCount> countOwnerItemsByFurniture(Long memberId, LocalDate from, LocalDate to);

    interface CalendarFurnitureCount {
        Long getFurnitureTypeId();

        String getName();

        long getItemCount();
    }

    Optional<Item> findByIdAndMemberId(Long id, Long memberId);

    boolean existsByImageKey(String imageKey);

    @Query("select count(item) from Item item where item.member.id = :memberId and item.visibility = :visibility "
            + "and item.recordedOn between :from and :to and " + OWNER_CAN_SEE)
    long countByMemberIdAndVisibilityAndRecordedOnBetween(
            Long memberId, ItemVisibility visibility, LocalDate from, LocalDate to);

    long countByMemberIdAndFurnitureTypeIdAndRecordedOn(Long memberId, Long furnitureTypeId, LocalDate recordedOn);

    @Query("select item.createdAt from Item item where item.createdAt >= :from")
    List<Instant> findCreatedAtSince(@Param("from") Instant from);

    // 기간 안에 가입한 회원마다 기록한 서로 다른 날짜 수. 기록이 없는 회원은 행이 없다
    @Query("""
            select count(distinct item.recordedOn) from Item item
            where item.member.createdAt >= :from and item.member.status <> :excludedStatus
            group by item.member.id
            """)
    List<Long> countRecordedDaysPerMemberJoinedSince(
            @Param("from") Instant from, @Param("excludedStatus") MemberStatus excludedStatus);

    // 사용 중인 가구마다 기간 안의 기록 수. 기록이 없는 가구도 0으로 나온다
    @Query("""
            select type.code as code, type.name as name, count(item) as items
            from FurnitureType type
            left join Item item on item.furnitureType = type and item.createdAt >= :from
            where type.status = com.itta.toggleme.room.domain.CatalogStatus.ACTIVE
            group by type.id, type.code, type.name, type.displayOrder
            order by count(item) desc, type.displayOrder
            """)
    List<FurnitureItemCount> countByFurnitureTypeSince(@Param("from") Instant from);

    interface FurnitureItemCount {
        String getCode();

        String getName();

        long getItems();
    }

    // 가구별 기록 목록, 최근에 올린 순. before가 있으면 그 id보다 앞선 기록부터
    @Query("""
            select item from Item item
            where item.member.id = :ownerId and item.furnitureType.id = :furnitureTypeId
              and item.floorNumber = :floorNumber
              and ((:includePrivate = true and """ + OWNER_CAN_SEE + """
                   ) or (item.visibility = 'PUBLIC' and item.hiddenReason is null))
              and (:before is null or item.id < :before)
            order by item.id desc
            """)
    List<Item> findRoomItems(
            @Param("ownerId") Long ownerId,
            @Param("furnitureTypeId") Long furnitureTypeId,
            @Param("floorNumber") int floorNumber,
            @Param("includePrivate") boolean includePrivate,
            @Param("before") Long before,
            Limit limit
    );

    // 내 가구별 기록, 오래된 순. cursor보다 큰 id부터
    @Query("""
            select item from Item item
            where item.member.id = :memberId and item.furnitureType.id = :furnitureTypeId
              and item.floorNumber = :floorNumber
              and (:cursor is null or item.id > :cursor)
              and """ + OWNER_CAN_SEE + """
            order by item.id asc
            """)
    List<Item> findMyItemsByFurnitureOldest(
            @Param("memberId") Long memberId,
            @Param("furnitureTypeId") Long furnitureTypeId,
            @Param("floorNumber") int floorNumber,
            @Param("cursor") Long cursor,
            Limit limit
    );

    // 내 기록 전체(모든 가구·모든 날짜). 최신순은 cursor보다 작은 id부터, 오래된 순은 큰 id부터
    @Query("""
            select item from Item item
            where item.member.id = :memberId and (:cursor is null or item.id < :cursor)
              and """ + OWNER_CAN_SEE + """
            order by item.id desc
            """)
    List<Item> findMyItemsLatest(@Param("memberId") Long memberId, @Param("cursor") Long cursor, Limit limit);

    @Query("""
            select item from Item item
            where item.member.id = :memberId and (:cursor is null or item.id > :cursor)
              and """ + OWNER_CAN_SEE + """
            order by item.id asc
            """)
    List<Item> findMyItemsOldest(@Param("memberId") Long memberId, @Param("cursor") Long cursor, Limit limit);

    // 회원 탈퇴. item_tag는 FK ON DELETE CASCADE로 같이 지워진다
    @Modifying
    @Query("delete from Item i where i.member.id = :memberId")
    void deleteAllByMemberId(@Param("memberId") Long memberId);
}
