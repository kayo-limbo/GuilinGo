package com.guilingo.catalog;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CatalogSeeder implements ApplicationRunner {
    private final PlaceRepository places;
    private final CultureRepository cultures;

    public CatalogSeeder(PlaceRepository places, CultureRepository cultures) {
        this.places = places;
        this.cultures = cultures;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (places.count() > 0) {
            return;
        }
        places.saveAll(DemoData.places().stream().map(this::toPlace).toList());
        cultures.saveAll(DemoData.cultures().stream().map(this::toCulture).toList());
    }

    private PlaceEntity toPlace(PlaceView view) {
        PlaceEntity entity = new PlaceEntity();
        entity.setId(view.id());
        entity.setName(view.name());
        entity.setRegion(view.region());
        entity.setLng(view.location().lng());
        entity.setLat(view.location().lat());
        entity.setSetting(view.setting());
        entity.setSuggestedStayMinutes(view.suggestedStayMinutes());
        entity.setEstimatedFeePerPersonFen(view.estimatedFeePerPersonFen());
        entity.setTags(new java.util.ArrayList<>(view.tags()));
        entity.setSources(view.sources().stream().map(this::toSource).toList());
        return entity;
    }

    private CultureEntity toCulture(CultureView view) {
        CultureEntity entity = new CultureEntity();
        entity.setId(view.id());
        entity.setTheme(view.theme());
        entity.setTitle(view.title());
        entity.setSummary(view.summary());
        entity.setStory(view.story());
        entity.setExperience(view.experience());
        entity.setCheckedOn(view.checkedOn());
        entity.setPlaceIds(new java.util.ArrayList<>(view.placeIds()));
        entity.setSources(view.sources().stream().map(this::toSource).toList());
        return entity;
    }

    private SourceEmbed toSource(SourceView view) {
        SourceEmbed source = new SourceEmbed();
        source.setSourceId(view.id());
        source.setTitle(view.title());
        source.setPublisher(view.publisher());
        source.setUrl(view.url());
        source.setCheckedOn(view.checkedOn());
        return source;
    }
}
