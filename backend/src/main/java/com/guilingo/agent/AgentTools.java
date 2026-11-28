package com.guilingo.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.guilingo.catalog.CatalogService;
import com.guilingo.catalog.CultureView;
import com.guilingo.catalog.LocationView;
import com.guilingo.catalog.PlaceView;
import com.guilingo.travel.TravelData;
import com.guilingo.travel.TravelData.RouteQuote;
import com.guilingo.common.Issue;
import com.guilingo.trip.TripRules;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static com.guilingo.trip.TripModels.*;

@Component
class AgentTools {
    static final Set<String> REGIONS = TravelData.REGIONS;
    static final Set<String> MODES = TravelData.MODES;
    private static final Set<String> THEMES = Set.of("landscape", "history", "heritage", "food");
    private static final Map<String, String> TEXT = Map.of("type", "string");
    static final List<Object> DISCOVERY = List.of(
            tool("searchPlaces", "搜索桂林、阳朔的地点，query 可填地名或标签，留空可列出候选",
                    Map.of("query", TEXT, "region", enumeration(REGIONS)), List.of()),
            tool("getWeather", "查询某一天和某个区域的天气", Map.of("region", enumeration(REGIONS), "date", TEXT),
                    List.of("region", "date")),
            tool("getRoute", "查询目录内两个地点间的路线", Map.of("fromPlaceId", TEXT, "toPlaceId", TEXT, "mode", enumeration(MODES)),
                    List.of("fromPlaceId", "toPlaceId", "mode")),
            tool("searchCulture", "按主题、关键词或附近地点检索文化资料",
                    Map.of("theme", enumeration(THEMES), "query", TEXT, "nearPlaceId", TEXT), List.of()));
    static final Object CURRENT_TRIP = tool("getCurrentTrip", "读取待调整行程和事件", Map.of(), List.of());

    private final CatalogService catalog;
    private final TripRules rules;

    private final TravelData travel;

    AgentTools(CatalogService catalog, TripRules rules, TravelData travel) {
        this.catalog = catalog;
        this.rules = rules;
        this.travel = travel;
    }

    Session session(long deadline, Trip currentTrip, JsonNode event) {
        return new Session(deadline, currentTrip, event);
    }

    final class Session {
        private final long deadline;
        private final Trip currentTrip;
        private final JsonNode event;
        private final Map<String, ToolRun> runs = new LinkedHashMap<>();
        private final Map<String, PlaceView> found = new HashMap<>();
        private final Map<String, CultureView> foundCulture = new HashMap<>();
        private final TravelData.Session travelSession;

        private Session(long deadline, Trip currentTrip, JsonNode event) {
            this.deadline = deadline;
            this.currentTrip = currentTrip;
            this.event = event;
            this.travelSession = travel.session(deadline);
        }

        Object invoke(String name, JsonNode args) {
            return switch (name) {
                case "searchPlaces" -> {
                    fields(args, "query", "region");
                    yield search(text(args, "query", false), choice(args, "region", REGIONS, false));
                }
                case "getWeather" -> {
                    fields(args, "region", "date");
                    yield weather(choice(args, "region", REGIONS, true), date(args));
                }
                case "getRoute" -> {
                    fields(args, "fromPlaceId", "toPlaceId", "mode");
                    var from = catalog.findPlace(text(args, "fromPlaceId", true));
                    var to = catalog.findPlace(text(args, "toPlaceId", true));
                    String mode = choice(args, "mode", MODES, true);
                    if (from.isEmpty() || to.isEmpty()) {
                        throw new IllegalArgumentException();
                    }
                    RouteQuote quote = route(from.get().location(), to.get().location(), mode);
                    yield quote;
                }
                case "searchCulture" -> {
                    fields(args, "theme", "query", "nearPlaceId");
                    String anchor = text(args, "nearPlaceId", false);
                    if (anchor != null && catalog.findPlace(anchor).isEmpty()) {
                        throw new IllegalArgumentException();
                    }
                    String theme = choice(args, "theme", THEMES, false);
                    String query = text(args, "query", false);
                    yield track("searchCulture", "已查阅本地文化资料", () -> {
                        List<CultureView> entries = catalog.searchCulture(theme, query, anchor).stream().limit(8).toList();
                        entries.forEach(entry -> foundCulture.put(entry.id(), entry));
                        return entries;
                    });
                }
                case "getCurrentTrip" -> {
                    fields(args);
                    if (currentTrip == null) {
                        throw new IllegalArgumentException();
                    }
                    yield track("getCurrentTrip", "已读取当前行程和调整事件", () -> Map.of("trip", currentTrip, "event", event));
                }
                default -> throw new IllegalArgumentException();
            };
        }

        List<PlaceView> search(String query, String region) {
            return track("searchPlaces", "已查询本地地点目录", () -> {
                List<PlaceView> places = catalog.searchPlaces(query, region).stream()
                        .sorted(Comparator.comparing(PlaceView::id)).limit(40).toList();
                places.forEach(place -> found.put(place.id(), place));
                return places;
            });
        }

        PlaceView foundPlace(String id) {
            return found.get(id);
        }

        String cultureTitleFor(String cultureId, String placeId) {
            CultureView entry = foundCulture.get(cultureId);
            return entry != null && entry.placeIds().contains(placeId) ? entry.title() : null;
        }

        WeatherReport weather(String region, String date) {
            return track("getWeather", "已查询天气预报", () -> travelSession.weather(region, date));
        }

        RouteQuote route(LocationView from, LocationView to, String mode) {
            return track("getRoute", "已查询交通路段，缺失数据待确认", () -> travelSession.route(from, to, mode));
        }

        List<Issue> validate(Trip trip) {
            return track("validateTrip", "已校验时间、路线、预算和步行约束", () -> {
                rules.recomputeBudget(trip);
                return rules.collectIssues(trip);
            });
        }

        List<ToolRun> runs() {
            return new ArrayList<>(runs.values());
        }

        private <T> T track(String name, String message, Supplier<T> supplier) {
            DeepSeek.requireTime(deadline);
            long start = System.nanoTime();
            T value = supplier.get();
            DeepSeek.requireTime(deadline);
            boolean partial = (value instanceof RouteQuote route && ("unavailable".equals(route.leg().getStatus())
                    || TravelData.missingGeometry(route.leg())))
                    || (value instanceof WeatherReport weather && "unavailable".equals(weather.getStatus()))
                    || (value instanceof List<?> list && list.stream().anyMatch(
                            entry -> entry instanceof Issue issue && "blocking".equals(issue.severity())));
            ToolRun run = runs.computeIfAbsent(name, ignored -> {
                ToolRun next = new ToolRun();
                next.setTool(name);
                next.setStatus("success");
                next.setMessage(message);
                next.setDurationMs(0);
                return next;
            });
            run.setDurationMs(run.getDurationMs() + (int) ((System.nanoTime() - start) / 1_000_000));
            if (partial) {
                run.setStatus("partial");
            }
            return value;
        }
    }

    private static Object tool(String name, String description, Map<String, Object> properties, List<String> required) {
        return Map.of("type", "function", "function", Map.of("name", name, "description", description,
                "parameters", Map.of("type", "object", "properties", properties, "required", required, "additionalProperties", false)));
    }

    private static Object enumeration(Set<String> values) {
        return Map.of("type", "string", "enum", values.stream().sorted().toList());
    }

    private static void fields(JsonNode args, String... allowed) {
        Set<String> keys = Set.of(allowed);
        args.fieldNames().forEachRemaining(name -> {
            if (!keys.contains(name)) {
                throw new IllegalArgumentException();
            }
        });
    }

    private static String text(JsonNode args, String field, boolean required) {
        JsonNode value = args.get(field);
        if (value == null && !required) {
            return null;
        }
        if (value == null || !value.isTextual() || value.textValue().length() > 100 || (required && value.textValue().isBlank())) {
            throw new IllegalArgumentException();
        }
        return value.textValue();
    }

    private static String choice(JsonNode args, String field, Set<String> allowed, boolean required) {
        String value = text(args, field, required);
        if (value != null && !allowed.contains(value)) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    private static String date(JsonNode args) {
        try {
            return LocalDate.parse(text(args, "date", true)).toString();
        } catch (java.time.DateTimeException error) {
            throw new IllegalArgumentException(error);
        }
    }

}
