package com.guilingo.travel;

import com.guilingo.catalog.LocationView;
import com.guilingo.common.Ids;
import com.guilingo.trip.TripRules;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.guilingo.trip.TripModels.*;

@Service
public class TravelData {
    public static final Set<String> REGIONS = Set.of("guilin_urban", "yangshuo");
    public static final Set<String> MODES = Set.of("walking", "transit", "driving", "mixed");
    private final TripRules rules;
    private final AmapClient amap;
    private final boolean demo;

    TravelData(TripRules rules, AmapClient amap, @Value("${guilingo.data-mode:mock}") String mode) {
        if (!Set.of("mock", "live").contains(mode)) {
            throw new IllegalArgumentException("Invalid GUILINGO_DATA_MODE");
        }
        this.rules = rules;
        this.amap = amap;
        this.demo = "mock".equals(mode);
    }

    public boolean demo() {
        return demo;
    }

    public Session session() {
        return session(System.nanoTime() + Duration.ofSeconds(12).toNanos());
    }

    public Session session(long deadline) {
        return new Session(deadline);
    }

    public final class Session {
        private final long deadline;
        private final Map<String, Map<String, WeatherCondition>> forecasts = new HashMap<>();
        private final Map<RouteKey, RouteQuote> routes = new HashMap<>();

        private Session(long deadline) {
            this.deadline = deadline;
        }

        public WeatherReport weather(String region, String date) {
            if (demo) {
                return rules.mockWeather(region, date);
            }
            WeatherCondition condition = forecasts.computeIfAbsent(region, key -> amap.forecast(key, deadline)).get(date);
            var report = new WeatherReport();
            report.setRegion(region);
            report.setDate(date);
            report.setFetchedAt(Ids.now());
            report.setCondition(condition);
            report.setStatus(condition == null ? "unavailable" : "available");
            report.setSource(condition == null ? null : "高德天气");
            return report;
        }

        public RouteQuote route(LocationView from, LocationView to, String mode) {
            return routes.computeIfAbsent(new RouteKey(from, to, mode), key -> {
                if (!valid(from) || !valid(to)) {
                    return unavailable(mode);
                }
                if (from.equals(to)) {
                    var leg = new RouteLeg();
                    leg.setMode(mode);
                    leg.setStatus("not_needed");
                    leg.setDurationMinutes(0);
                    leg.setDistanceMeters(0);
                    leg.setWalkingDistanceMeters(0);
                    return new RouteQuote(leg, 0);
                }
                if (demo) {
                    return mockRoute(key);
                }
                if ("mixed".equals(mode)) {
                    var transit = amap.route(from, to, "transit", deadline);
                    return "available".equals(transit.leg().getStatus()) ? transit : amap.route(from, to, "walking", deadline);
                }
                return MODES.contains(mode) ? amap.route(from, to, mode, deadline) : unavailable(mode);
            });
        }
    }

    public record RouteQuote(RouteLeg leg, Integer farePerPersonFen) {}

    public static void applyRoute(TripItem item, RouteQuote quote, int partySize) {
        item.setIncomingLeg(quote == null ? null : quote.leg());
        Integer fare = quote == null ? null : quote.farePerPersonFen();
        Integer total = fare == null || partySize < 1 || (long) fare * partySize > Integer.MAX_VALUE ? null : fare * partySize;
        var costs = new java.util.ArrayList<>(item.getCosts());
        costs.removeIf(cost -> "local_transport".equals(cost.getCategory()));
        var transport = new Cost();
        transport.setCategory("local_transport");
        transport.setAmountFen(total);
        costs.add(transport);
        item.setCosts(costs);
    }

    public static boolean missingGeometry(RouteLeg leg) {
        return "available".equals(leg.getStatus()) && (leg.getPath() == null || leg.getPath().size() < 2);
    }

    static RouteQuote unavailable(String mode) {
        var leg = new RouteLeg();
        leg.setMode(mode);
        leg.setStatus("unavailable");
        return new RouteQuote(leg, null);
    }

    private static boolean valid(LocationView point) {
        return point != null && Math.abs(point.lng()) <= 180 && Math.abs(point.lat()) <= 90;
    }

    private static RouteQuote mockRoute(RouteKey key) {
        double midLatitude = Math.toRadians((key.from().lat() + key.to().lat()) / 2);
        double lng = (key.to().lng() - key.from().lng()) * Math.cos(midLatitude);
        double lat = key.to().lat() - key.from().lat();
        int distance = (int) Math.ceil(Math.hypot(lng, lat) * 111_000 * 1.25);
        if ("walking".equals(key.mode()) && distance > 12_000) {
            return unavailable(key.mode());
        }
        int metersPerMinute = switch (key.mode()) {
            case "walking" -> 75;
            case "driving" -> 650;
            default -> 450;
        };
        var leg = new RouteLeg();
        leg.setMode(key.mode());
        leg.setDistanceMeters(distance);
        leg.setDurationMinutes((distance + metersPerMinute - 1) / metersPerMinute + ("transit".equals(key.mode()) ? 8 : 0));
        leg.setWalkingDistanceMeters("walking".equals(key.mode()) ? distance : Math.min(distance, 600));
        leg.setPath(java.util.List.of(key.from(), key.to()));
        leg.setStatus("available");
        leg.setSource("演示路线估算");
        leg.setFetchedAt(Ids.MOCK_TIME);
        return new RouteQuote(leg, "walking".equals(key.mode()) ? 0 : null);
    }

    private record RouteKey(LocationView from, LocationView to, String mode) {}
}
