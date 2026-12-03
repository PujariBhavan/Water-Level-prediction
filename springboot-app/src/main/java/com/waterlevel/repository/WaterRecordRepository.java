package com.waterlevel.repository;

import com.waterlevel.entity.WaterRecord;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface WaterRecordRepository extends JpaRepository<WaterRecord, Long> {
    Optional<WaterRecord> findByRecordDate(LocalDate date);
    Optional<WaterRecord> findFirstByOrderByRecordDateDesc();
    Optional<WaterRecord> findFirstByOrderByRecordDateAsc();
    List<WaterRecord> findAllByOrderByRecordDateDesc(Pageable pageable);
    List<WaterRecord> findAllByOrderByRecordDateAsc();
    /** Most recent 45 days up to (and including) a date: the history window sent to the ML model. */
    List<WaterRecord> findTop45ByRecordDateLessThanEqualOrderByRecordDateDesc(LocalDate date);
}
