package com.itta.toggleme.room.repository;

import com.itta.toggleme.room.domain.RoomFloor;
import com.itta.toggleme.room.domain.RoomStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomFloorRepository extends JpaRepository<RoomFloor, Long> {

    List<RoomFloor> findAllByRoomIdOrderByFloorNumber(Long roomId);

    Optional<RoomFloor> findByIdAndRoomId(Long id, Long roomId);

    boolean existsByRoomOwnerIdAndRoomStatusAndFloorNumber(Long ownerId, RoomStatus roomStatus, int floorNumber);

    // 회원 탈퇴. room보다 먼저 지운다
    @Modifying
    @Query("delete from RoomFloor f where f.room.id in (select r.id from Room r where r.owner.id = :ownerId)")
    void deleteAllByOwnerId(@Param("ownerId") Long ownerId);
}
