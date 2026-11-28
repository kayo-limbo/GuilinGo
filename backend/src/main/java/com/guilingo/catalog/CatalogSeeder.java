package com.guilingo.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CatalogSeeder implements ApplicationRunner {
    private final PlaceRepository places;
    private final CultureRepository cultures;
    private final boolean live;

    public CatalogSeeder(PlaceRepository places, CultureRepository cultures,
                         @Value("${guilingo.data-mode:mock}") String mode) {
        this.places = places;
        this.cultures = cultures;
        this.live = "live".equals(mode);
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        boolean empty = places.count() == 0 && cultures.count() == 0;
        if (live) {
            boolean demoCatalog = places.findAll().stream().anyMatch(entity -> seedOwned(entity.getSources()))
                    || cultures.findAll().stream().anyMatch(entity -> seedOwned(entity.getSources()));
            if (!empty && !demoCatalog) {
                return;
            }
            var seedPlaces = LiveCatalog.places().stream().filter(view -> places.findById(view.id())
                    .map(entity -> seedOwned(entity.getSources())).orElse(true)).map(this::toPlace).toList();
            var seedCulture = LiveCatalog.cultures().stream().filter(view -> cultures.findById(view.id())
                    .map(entity -> seedOwned(entity.getSources())).orElse(true)).map(this::toCulture).toList();
            places.saveAll(seedPlaces);
            cultures.saveAll(seedCulture);
        } else if (empty) {
            places.saveAll(DemoData.places().stream().map(this::toPlace).toList());
            cultures.saveAll(DemoData.cultures().stream().map(this::toCulture).toList());
        }
    }

    private static boolean seedOwned(java.util.List<SourceEmbed> sources) {
        return sources.size() == 1 && "src_demo_catalog".equals(sources.get(0).getSourceId());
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
