package com.guilingo.trip;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SavedTripRepository extends JpaRepository<SavedTripEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select trip from SavedTripEntity trip where trip.id = :id")
    Optional<SavedTripEntity> findLockedById(@Param("id") String id);

    List<SavedTripEntity> findByUserIdOrderByUpdatedAtDesc(String userId);

    void deleteByUserId(String userId);
}
