package com.guilingo.catalog;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "culture_entries")
public class CultureEntity {
    @Id
    private String id;
    private String theme;
    private String title;
    @Column(length = 2000)
    private String summary;
    @Column(length = 4000)
    private String story;
    @Column(length = 2000)
    private String experience;
    private String checkedOn;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "culture_places", joinColumns = @JoinColumn(name = "culture_id"))
    @Column(name = "place_id")
    private List<String> placeIds = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "culture_sources", joinColumns = @JoinColumn(name = "culture_id"))
    private List<SourceEmbed> sources = new ArrayList<>();
}
