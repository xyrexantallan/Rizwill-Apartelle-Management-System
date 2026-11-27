package com.rizwill.rizwill_apartelle.Repository;

import java.util.Optional;

import com.rizwill.rizwill_apartelle.Entity.ReceiptSequence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptSequenceRepository extends JpaRepository<ReceiptSequence, String> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select rs from ReceiptSequence rs where rs.yearMonthKey = :yearMonthKey")
	Optional<ReceiptSequence> findByYearMonthKeyForUpdate(@Param("yearMonthKey") String yearMonthKey);
}
