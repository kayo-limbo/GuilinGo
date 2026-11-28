package com.guilingo.trip;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "saved_trips")
public class SavedTripEntity {
    @Id
    private String id;
    @Column(nullable = false)
    private String userId;
    @Column(nullable = false)
    private String tripId;
    private int version;
    private String startDate;
    private String endDate;
    private int partySize;
    private String createdAt;
    private String updatedAt;

    @Lob
    @Column(nullable = false, columnDefinition = "LONGTEXT")
    private String payload;
}
