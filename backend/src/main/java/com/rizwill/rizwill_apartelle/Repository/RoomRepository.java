package com.rizwill.rizwill_apartelle.Repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;

public interface RoomRepository extends JpaRepository<Room, Long>, JpaSpecificationExecutor<Room> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Room r where r.id = :id")
	Optional<Room> findByIdForUpdate(@Param("id") Long id);

	Optional<Room> findByNormalizedRoomNumber(String normalizedRoomNumber);

	boolean existsByNormalizedRoomNumber(String normalizedRoomNumber);

	boolean existsByNormalizedRoomNumberAndIdNot(String normalizedRoomNumber, Long id);

	List<Room> findByStatus(RoomStatus status);

	long countByStatus(RoomStatus status);

	List<Room> findAllByOrderByRoomNumberAsc();
}
