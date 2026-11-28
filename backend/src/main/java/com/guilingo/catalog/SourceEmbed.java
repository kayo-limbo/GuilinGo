package com.guilingo.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Embeddable
public class SourceEmbed {
    @Column(name = "source_id")
    private String sourceId;
    private String title;
    private String publisher;
    private String url;
    @Column(name = "checked_on")
    private String checkedOn;
}
