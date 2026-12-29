package com.itta.toggleme.room.repository;

import com.itta.toggleme.room.domain.RoomFurniture;
import com.itta.toggleme.room.domain.RoomStatus;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomFurnitureRepository extends JpaRepository<RoomFurniture, Long> {

    List<RoomFurniture> findAllByFloorId(Long floorId);

    @Query("""
            select count(furniture) > 0 from RoomFurniture furniture
            where furniture.floor.room.id = :roomId
              and furniture.floor.id <> :floorId
              and furniture.active = true
              and furniture.variant.id in :variantIds
            """)
    boolean existsActiveDesignOnOtherFloor(
            @Param("roomId") Long roomId,
            @Param("floorId") Long floorId,
            @Param("variantIds") Set<Long> variantIds
    );

    @Query("""
            select count(furniture) > 0 from RoomFurniture furniture
            where furniture.floor.room.owner.id = :ownerId
              and furniture.floor.room.status = :roomStatus
              and furniture.floor.floorNumber = :floorNumber
              and furniture.active = true
              and furniture.variant.furnitureType.id = :furnitureTypeId
            """)
    boolean existsActiveByOwnerIdAndFloorNumberAndFurnitureTypeId(
            @Param("ownerId") Long ownerId,
            @Param("roomStatus") RoomStatus roomStatus,
            @Param("floorNumber") int floorNumber,
            @Param("furnitureTypeId") Long furnitureTypeId
    );

    // 회원 탈퇴. room_floor보다 먼저 지운다
    @Modifying
    @Query("""
            delete from RoomFurniture rf
            where rf.floor.id in (select f.id from RoomFloor f where f.room.owner.id = :ownerId)
            """)
    void deleteAllByOwnerId(@Param("ownerId") Long ownerId);
}
