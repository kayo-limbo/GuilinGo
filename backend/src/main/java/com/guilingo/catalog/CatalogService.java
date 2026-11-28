package com.guilingo.catalog;

import com.guilingo.common.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class CatalogService implements com.guilingo.trip.PlaceLookup {
    private static final Set<String> REGIONS = Set.of("guilin_urban", "yangshuo");
    private static final Set<String> THEMES = Set.of("landscape", "history", "heritage", "food");
    private static final Set<String> SETTINGS = Set.of("indoor", "outdoor", "mixed", "unknown");

    private final PlaceRepository places;
    private final CultureRepository cultures;

    public CatalogService(PlaceRepository places, CultureRepository cultures) {
        this.places = places;
        this.cultures = cultures;
    }

    @Transactional(readOnly = true)
    public List<PlaceView> searchPlaces(String query, String region) {
        String keyword = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return places.findAll().stream()
                .map(this::toPlace)
                .filter(place -> region == null || region.equals(place.region()))
                .filter(place -> keyword.isEmpty() || place.name().toLowerCase(Locale.ROOT).contains(keyword)
                        || place.tags().stream().anyMatch(tag -> tag.toLowerCase(Locale.ROOT).contains(keyword)))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<PlaceView> findPlace(String id) {
        return places.findById(id).map(this::toPlace);
    }

    @Transactional(readOnly = true)
    public List<CultureView> searchCulture(String theme, String query, String nearPlaceId) {
        PlaceView anchor = null;
        if (nearPlaceId != null) {
            anchor = findPlace(nearPlaceId).orElseThrow(() -> new ApiException(404, "PLACE_NOT_FOUND", "地点不在目录中", false, java.util.Map.of("placeId", nearPlaceId)));
        }
        String keyword = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<CultureView> entries = cultures.findAll().stream()
                .map(this::toCulture)
                .filter(entry -> theme == null || theme.equals(entry.theme()))
                .filter(entry -> keyword.isEmpty() || contains(entry, keyword))
                .sorted(nearComparator(anchor))
                .toList();
        return entries;
    }

    @Transactional(readOnly = true)
    public CultureView requireCulture(String id) {
        return cultures.findById(id).map(this::toCulture)
                .orElseThrow(() -> new ApiException(404, "CULTURE_ENTRY_NOT_FOUND", "文化条目不存在", false, java.util.Map.of("entryId", id)));
    }

    @Transactional
    public PlaceView createPlace(PlaceInput input) {
        PlaceEntity entity = new PlaceEntity();
        entity.setId(com.guilingo.common.Ids.id("place"));
        applyPlace(entity, input);
        places.save(entity);
        return toPlace(entity);
    }

    @Transactional
    public PlaceView updatePlace(String id, PlaceInput input) {
        PlaceEntity entity = places.findById(id).orElseThrow(() -> placeNotFound(id));
        applyPlace(entity, input);
        places.save(entity);
        return toPlace(entity);
    }

    @Transactional
    public void deletePlace(String id) {
        if (!places.existsById(id)) {
            throw placeNotFound(id);
        }
        List<String> entryIds = cultures.findAll().stream()
                .filter(entry -> entry.getPlaceIds().contains(id))
                .map(CultureEntity::getId)
                .toList();
        if (!entryIds.isEmpty()) {
            throw new ApiException(409, "PLACE_IN_USE", "仍有文化条目引用这个地点，请先改掉或删除那些条目", false, Map.of(
                    "placeId", id,
                    "entryIds", entryIds
            ));
        }
        places.deleteById(id);
    }

    @Transactional
    public CultureView createCulture(CultureInput input) {
        CultureEntity entity = new CultureEntity();
        entity.setId(com.guilingo.common.Ids.id("culture"));
        applyCulture(entity, input);
        cultures.save(entity);
        return toCulture(entity);
    }

    @Transactional
    public CultureView updateCulture(String id, CultureInput input) {
        CultureEntity entity = cultures.findById(id).orElseThrow(() -> cultureNotFound(id));
        applyCulture(entity, input);
        cultures.save(entity);
        return toCulture(entity);
    }

    @Transactional
    public void deleteCulture(String id) {
        if (!cultures.existsById(id)) {
            throw cultureNotFound(id);
        }
        cultures.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<PlaceView> placesFor(List<String> placeIds) {
        return placeIds.stream().distinct().map(places::findById).flatMap(Optional::stream).map(this::toPlace).toList();
    }

    private boolean contains(CultureView entry, String keyword) {
        return entry.title().toLowerCase(Locale.ROOT).contains(keyword)
                || entry.summary().toLowerCase(Locale.ROOT).contains(keyword)
                || entry.story().toLowerCase(Locale.ROOT).contains(keyword);
    }

    private Comparator<CultureView> nearComparator(PlaceView anchor) {
        if (anchor == null) {
            return Comparator.comparing(CultureView::id);
        }
        return Comparator.comparingDouble(entry -> distance(entry, anchor));
    }

    private double distance(CultureView entry, PlaceView anchor) {
        List<PlaceView> related = placesFor(entry.placeIds());
        if (related.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }
        return related.stream()
                .mapToDouble(place -> Math.pow(place.location().lng() - anchor.location().lng(), 2) + Math.pow(place.location().lat() - anchor.location().lat(), 2))
                .min()
                .orElse(Double.POSITIVE_INFINITY);
    }

    private PlaceView toPlace(PlaceEntity entity) {
        return new PlaceView(
                entity.getId(),
                entity.getName(),
                entity.getRegion(),
                new LocationView(entity.getLng(), entity.getLat()),
                List.copyOf(entity.getTags()),
                entity.getSetting(),
                entity.getSuggestedStayMinutes(),
                entity.getEstimatedFeePerPersonFen(),
                entity.getSources().stream().map(this::toSource).toList()
        );
    }

    private CultureView toCulture(CultureEntity entity) {
        return new CultureView(
                entity.getId(),
                entity.getTheme(),
                entity.getTitle(),
                entity.getSummary(),
                entity.getStory(),
                entity.getExperience(),
                null,
                List.copyOf(entity.getPlaceIds()),
                entity.getSources().stream().map(this::toSource).toList(),
                entity.getCheckedOn()
        );
    }

    private void applyPlace(PlaceEntity entity, PlaceInput input) {
        if (input == null || input.name() == null || input.name().isBlank()) {
            invalid("name", "请填写地点名称");
        }
        if (input.region() == null || !REGIONS.contains(input.region())) {
            invalid("region", "区域只能是 guilin_urban 或 yangshuo");
        }
        if (input.location() == null || input.location().lng() == null || input.location().lat() == null) {
            invalid("location", "请填写经纬度");
        }
        if (input.location().lng() < -180 || input.location().lng() > 180 || input.location().lat() < -90 || input.location().lat() > 90) {
            invalid("location", "经纬度超出范围");
        }
        if (input.setting() == null || !SETTINGS.contains(input.setting())) {
            invalid("setting", "场景只能是 indoor、outdoor、mixed 或 unknown");
        }
        if (input.suggestedStayMinutes() == null || input.suggestedStayMinutes() < 0) {
            invalid("suggestedStayMinutes", "建议停留时间需要是非负整数分钟");
        }
        if (input.estimatedFeePerPersonFen() != null && input.estimatedFeePerPersonFen() < 0) {
            invalid("estimatedFeePerPersonFen", "费用不能为负数");
        }
        entity.setName(input.name().trim());
        entity.setRegion(input.region());
        entity.setLng(input.location().lng());
        entity.setLat(input.location().lat());
        entity.setSetting(input.setting());
        entity.setSuggestedStayMinutes(input.suggestedStayMinutes());
        entity.setEstimatedFeePerPersonFen(input.estimatedFeePerPersonFen());
        entity.getTags().clear();
        entity.getTags().addAll(cleanTexts(input.tags()));
        entity.getSources().clear();
        entity.getSources().addAll(toEmbeds(input.sources()));
    }

    private void applyCulture(CultureEntity entity, CultureInput input) {
        if (input == null || input.title() == null || input.title().isBlank()) {
            invalid("title", "请填写标题");
        }
        if (input.theme() == null || !THEMES.contains(input.theme())) {
            invalid("theme", "主题只能是 landscape、history、heritage 或 food");
        }
        List<String> placeIds = cleanTexts(input.placeIds());
        List<String> missing = placeIds.stream().filter(id -> places.findById(id).isEmpty()).toList();
        if (!missing.isEmpty()) {
            invalid("placeIds", "这些地点不在目录中：" + String.join("、", missing));
        }
        if (input.checkedOn() != null && !input.checkedOn().isBlank()) {
            parseDate(input.checkedOn());
        }
        entity.setTheme(input.theme());
        entity.setTitle(input.title().trim());
        entity.setSummary(text(input.summary()));
        entity.setStory(text(input.story()));
        entity.setExperience(text(input.experience()));
        entity.setCheckedOn(input.checkedOn() == null || input.checkedOn().isBlank() ? null : input.checkedOn());
        entity.getPlaceIds().clear();
        entity.getPlaceIds().addAll(placeIds);
        entity.getSources().clear();
        entity.getSources().addAll(toEmbeds(input.sources()));
    }

    private List<SourceEmbed> toEmbeds(List<SourceInput> sources) {
        List<SourceEmbed> embeds = new ArrayList<>();
        if (sources == null) {
            return embeds;
        }
        for (SourceInput source : sources) {
            if (source == null) {
                continue;
            }
            if (source.title() == null || source.title().isBlank()) {
                invalid("sources", "来源需要标题");
            }
            if (source.checkedOn() != null && !source.checkedOn().isBlank()) {
                parseDate(source.checkedOn());
            }
            SourceEmbed embed = new SourceEmbed();
            embed.setSourceId(source.id() == null || source.id().isBlank() ? com.guilingo.common.Ids.id("src") : source.id().trim());
            embed.setTitle(source.title().trim());
            embed.setPublisher(text(source.publisher()));
            embed.setUrl(text(source.url()));
            embed.setCheckedOn(source.checkedOn() == null || source.checkedOn().isBlank() ? null : source.checkedOn());
            embeds.add(embed);
        }
        return embeds;
    }

    private List<String> cleanTexts(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(value -> value != null && !value.isBlank()).map(String::trim).toList();
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }

    private void parseDate(String value) {
        try {
            LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            invalid("checkedOn", "日期格式应为 YYYY-MM-DD");
        }
    }

    private ApiException placeNotFound(String id) {
        return new ApiException(404, "PLACE_NOT_FOUND", "地点不在目录中", false, Map.of("placeId", id));
    }

    private ApiException cultureNotFound(String id) {
        return new ApiException(404, "CULTURE_ENTRY_NOT_FOUND", "文化条目不存在", false, Map.of("entryId", id));
    }

    private void invalid(String path, String message) {
        throw new ApiException(400, "INVALID_REQUEST", "请求字段不完整", false, Map.of(
                "fields", List.of(Map.of("path", path, "message", message))
        ));
    }

    private SourceView toSource(SourceEmbed source) {
        return new SourceView(source.getSourceId(), source.getTitle(), source.getPublisher(), source.getUrl(), source.getCheckedOn());
    }

    public record LocationInput(Double lng, Double lat) {
    }

    public record SourceInput(String id, String title, String publisher, String url, String checkedOn) {
    }

    public record PlaceInput(
            String name,
            String region,
            LocationInput location,
            List<String> tags,
            String setting,
            Integer suggestedStayMinutes,
            Integer estimatedFeePerPersonFen,
            List<SourceInput> sources
    ) {
    }

    public record CultureInput(
            String theme,
            String title,
            String summary,
            String story,
            String experience,
            List<String> placeIds,
            String checkedOn,
            List<SourceInput> sources
    ) {
    }
}
