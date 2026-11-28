package com.guilingo.catalog;

import com.guilingo.auth.AuthService;
import com.guilingo.common.ApiException;
import com.guilingo.common.ApiSuccess;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
public class CatalogController {
    private static final Set<String> REGIONS = Set.of("guilin_urban", "yangshuo");
    private static final Set<String> THEMES = Set.of("landscape", "history", "heritage", "food");

    private final CatalogService catalog;
    private final AuthService auth;
    private final boolean mock;

    public CatalogController(CatalogService catalog, AuthService auth, @Value("${guilingo.data-mode:mock}") String dataMode) {
        this.catalog = catalog;
        this.auth = auth;
        this.mock = !"live".equals(dataMode);
    }

    @GetMapping("/api/v1/places")
    public ApiSuccess<Map<String, Object>> places(@RequestParam(required = false) String q, @RequestParam(required = false) String region) {
        if (region != null && !REGIONS.contains(region)) {
            throw new com.guilingo.common.ApiException(400, "INVALID_REQUEST", "区域只能是 guilin_urban 或 yangshuo", false, Map.of(
                    "fields", List.of(Map.of("path", "region", "message", "区域只能是 guilin_urban 或 yangshuo"))
            ));
        }
        return ok(Map.of("places", catalog.searchPlaces(q, region)));
    }

    @GetMapping("/api/v1/places/{placeId}")
    public ApiSuccess<Map<String, Object>> place(@PathVariable String placeId) {
        PlaceView place = catalog.findPlace(placeId).orElseThrow(() -> new com.guilingo.common.ApiException(
                404, "PLACE_NOT_FOUND", "地点不在目录中", false, Map.of("placeId", placeId)
        ));
        return ok(Map.of("place", (Object) place));
    }

    @PostMapping("/api/v1/places")
    public ApiSuccess<Map<String, PlaceView>> createPlace(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody CatalogService.PlaceInput input
    ) {
        requireCatalogEditor(authorization);
        return stored(Map.of("place", catalog.createPlace(input)));
    }

    @PutMapping("/api/v1/places/{placeId}")
    public ApiSuccess<Map<String, PlaceView>> updatePlace(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String placeId,
            @RequestBody CatalogService.PlaceInput input
    ) {
        requireCatalogEditor(authorization);
        return stored(Map.of("place", catalog.updatePlace(placeId, input)));
    }

    @DeleteMapping("/api/v1/places/{placeId}")
    public ApiSuccess<Map<String, Boolean>> deletePlace(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String placeId
    ) {
        requireCatalogEditor(authorization);
        catalog.deletePlace(placeId);
        return stored(Map.of("deleted", true));
    }

    @GetMapping("/api/v1/culture")
    public ApiSuccess<Map<String, Object>> culture(
            @RequestParam(required = false) String theme,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String nearPlaceId
    ) {
        if (theme != null && !THEMES.contains(theme)) {
            throw new com.guilingo.common.ApiException(400, "INVALID_REQUEST", "主题无效", false, Map.of(
                    "fields", List.of(Map.of("path", "theme", "message", "主题只能是 landscape、history、heritage 或 food"))
            ));
        }
        List<CultureView> entries = catalog.searchCulture(theme, q, nearPlaceId);
        List<String> placeIds = entries.stream().flatMap(entry -> entry.placeIds().stream()).distinct().toList();
        return ok(Map.of("entries", entries, "places", catalog.placesFor(placeIds)));
    }

    @GetMapping("/api/v1/culture/{entryId}")
    public ApiSuccess<Map<String, Object>> cultureDetail(@PathVariable String entryId) {
        CultureView entry = catalog.requireCulture(entryId);
        return ok(Map.of("entry", entry, "places", catalog.placesFor(entry.placeIds())));
    }

    @PostMapping("/api/v1/culture")
    public ApiSuccess<Map<String, Object>> createCulture(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody CatalogService.CultureInput input
    ) {
        requireCatalogEditor(authorization);
        CultureView entry = catalog.createCulture(input);
        return stored(Map.of("entry", entry, "places", catalog.placesFor(entry.placeIds())));
    }

    @PutMapping("/api/v1/culture/{entryId}")
    public ApiSuccess<Map<String, Object>> updateCulture(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String entryId,
            @RequestBody CatalogService.CultureInput input
    ) {
        requireCatalogEditor(authorization);
        CultureView entry = catalog.updateCulture(entryId, input);
        return stored(Map.of("entry", entry, "places", catalog.placesFor(entry.placeIds())));
    }

    @DeleteMapping("/api/v1/culture/{entryId}")
    public ApiSuccess<Map<String, Boolean>> deleteCulture(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String entryId
    ) {
        requireCatalogEditor(authorization);
        catalog.deleteCulture(entryId);
        return stored(Map.of("deleted", true));
    }

    private void requireCatalogEditor(String authorization) {
        if (!auth.requireUserFromHeader(authorization).isCatalogEditor()) {
            throw new ApiException(403, "CATALOG_WRITE_FORBIDDEN", "当前账号没有目录维护权限", false, Map.of());
        }
    }

    private ApiSuccess<Map<String, Object>> ok(Map<String, Object> data) {
        boolean containsDemo = data.values().stream().anyMatch(CatalogController::includesDemo);
        List<Issue> warnings = mock || containsDemo
                ? List.of(Issue.of("DEMO_DATA", "当前结果包含演示数据", "warning", List.of())) : List.of();
        return new ApiSuccess<>(Ids.requestId(), data, warnings);
    }

    private static boolean includesDemo(Object data) {
        if (data instanceof PlaceView place) {
            return DemoData.hasDemoSource(place.sources());
        }
        if (data instanceof CultureView entry) {
            return DemoData.hasDemoSource(entry.sources());
        }
        return data instanceof List<?> list && list.stream().anyMatch(CatalogController::includesDemo);
    }

    private <T> ApiSuccess<T> stored(T data) {
        return new ApiSuccess<>(Ids.requestId(), data, List.of());
    }
}
