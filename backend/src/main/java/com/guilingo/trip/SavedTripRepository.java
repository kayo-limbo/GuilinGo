package com.guilingo.trip;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SavedTripRepository extends JpaRepository<SavedTripEntity, String> {
    List<SavedTripEntity> findByUserIdOrderByUpdatedAtDesc(String userId);

    void deleteByUserId(String userId);
}
