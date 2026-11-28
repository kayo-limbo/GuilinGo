package com.guilingo.travel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.guilingo.catalog.LocationView;
import com.guilingo.common.Ids;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.guilingo.trip.TripModels.*;

@Component
class AmapClient {
    private static final Map<String, String> DISTRICTS = Map.of("guilin_urban", "450300", "yangshuo", "450321");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper mapper;
    private final String key;
    private final String origin;

    AmapClient(ObjectMapper mapper, @Value("${AMAP_WEB_SERVICE_KEY:}") String key,
               @Value("${AMAP_API_ORIGIN:https://restapi.amap.com}") String origin) {
        this.mapper = mapper;
        this.key = key.trim();
        this.origin = origin.replaceAll("/+$", "");
    }

    Map<String, WeatherCondition> forecast(String region, long deadline) {
        String city = DISTRICTS.get(region);
        if (city == null) {
            return Map.of();
        }
        JsonNode casts = get("/v3/weather/weatherInfo", Map.of("city", city, "extensions", "all"), deadline)
                .path("forecasts").path(0).path("casts");
        Map<String, WeatherCondition> conditions = new HashMap<>();
        for (JsonNode cast : casts) {
            String date = cast.path("date").asText("");
            String day = cast.path("dayweather").asText("").strip();
            String night = cast.path("nightweather").asText("").strip();
            if (day.isBlank() || !validDate(date)) {
                continue;
            }
            var condition = new WeatherCondition();
            condition.setText(!night.isBlank() && !day.equals(night) ? day + "转" + night : day);
            Integer dayTemp = number(cast.path("daytemp"), -90, 65);
            Integer nightTemp = number(cast.path("nighttemp"), -90, 65);
            if (dayTemp != null && nightTemp != null) {
                condition.setTempMinC(Math.min(dayTemp, nightTemp));
                condition.setTempMaxC(Math.max(dayTemp, nightTemp));
            }
            conditions.put(date, condition);
        }
        return conditions;
    }

    TravelData.RouteQuote route(LocationView from, LocationView to, String mode, long deadline) {
        boolean transit = "transit".equals(mode);
        var parameters = new HashMap<>(Map.of("origin", coordinate(from), "destination", coordinate(to), "extensions", "all"));
        if (transit) {
            // The two supported regions both belong to Guilin.
            parameters.put("city", "0773");
            parameters.put("cityd", "0773");
        }
        JsonNode route = get("/v3/direction/" + (transit ? "transit/integrated" : mode), parameters, deadline).path("route");
        JsonNode choices = route.path(transit ? "transits" : "paths");
        JsonNode choice = choices.path(0);
        List<LocationView> path = routePath(choice, transit);
        if (path.size() < 2) {
            for (int index = 1; index < choices.size(); index++) {
                JsonNode alternative = choices.path(index);
                List<LocationView> alternativePath = routePath(alternative, transit);
                if (alternativePath.size() >= 2 && number(alternative.path("duration"), 0, 86400) != null
                        && (transit || number(alternative.path("distance"), 0, 1000000) != null)) {
                    choice = alternative;
                    path = alternativePath;
                    break;
                }
            }
        }
        Integer seconds = number(choice.path("duration"), 0, 86400);
        Integer distance = number(choice.path("distance"), 0, 1000000);
        if (transit && distance == null) {
            distance = transitDistance(choice.path("segments"));
        }
        if (seconds == null || (!transit && distance == null)) {
            return TravelData.unavailable(mode);
        }
        var leg = new RouteLeg();
        leg.setMode(mode);
        leg.setStatus("available");
        leg.setDistanceMeters(distance);
        leg.setDurationMinutes((seconds + 59) / 60);
        Integer walking = transit ? number(choice.path("walking_distance"), 0, 1000000)
                : "walking".equals(mode) ? distance : null;
        leg.setWalkingDistanceMeters(walking);
        leg.setPath(path);
        leg.setSource("高德路线");
        leg.setFetchedAt(Ids.now());
        Integer price = transit ? fareFen(choice.path("cost")) : "walking".equals(mode) ? Integer.valueOf(0) : null;
        return new TravelData.RouteQuote(leg, price);
    }

    private JsonNode get(String path, Map<String, String> parameters, long deadline) {
        long remaining = deadline - System.nanoTime();
        if (key.isBlank() || remaining <= 0 || Thread.currentThread().isInterrupted()) {
            return MissingNode.getInstance();
        }
        var params = new HashMap<>(parameters);
        params.put("key", key);
        String query = params.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        var request = HttpRequest.newBuilder(URI.create(origin + path + "?" + query))
                .timeout(Duration.ofNanos(Math.min(remaining, Duration.ofSeconds(3).toNanos())))
                .GET().build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 200) {
                JsonNode body = mapper.readTree(response.body());
                if (body != null && "1".equals(body.path("status").asText())) {
                    return body;
                }
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // Provider failures are represented as unavailable without exposing the request URL.
        }
        return MissingNode.getInstance();
    }

    private static Integer transitDistance(JsonNode segments) {
        if (!segments.isArray() || segments.isEmpty()) {
            return null;
        }
        int total = 0;
        for (JsonNode segment : segments) {
            JsonNode walking = segment.path("walking");
            JsonNode bus = segment.path("bus").path("buslines");
            JsonNode railway = segment.path("railway");
            if (bus.size() > 1) {
                return null;
            }
            for (JsonNode part : List.of(walking, bus.path(0), railway)) {
                if (part.isObject() && !part.isEmpty()) {
                    Integer distance = number(part.path("distance"), 0, 1000000);
                    if (distance == null || total > 1000000 - distance) {
                        return null;
                    }
                    total += distance;
                }
            }
        }
        return total > 0 ? total : null;
    }

    private static List<LocationView> routePath(JsonNode choice, boolean transit) {
        return transit ? transitPath(choice.path("segments")) : stepsPath(choice.path("steps"));
    }

    private static List<LocationView> transitPath(JsonNode segments) {
        List<LocationView> path = new ArrayList<>();
        for (JsonNode segment : segments) {
            append(path, stepsPath(segment.path("walking").path("steps")));
            JsonNode lines = segment.path("bus").path("buslines");
            if (lines.size() > 1 || !segment.path("railway").path("id").asText("").isBlank()) {
                return List.of();
            }
            append(path, polyline(lines.path(0).path("polyline").asText("")));
        }
        return path;
    }

    private static List<LocationView> stepsPath(JsonNode steps) {
        List<LocationView> path = new ArrayList<>();
        for (JsonNode step : steps) {
            append(path, polyline(step.path("polyline").asText("")));
        }
        return path;
    }

    private static void append(List<LocationView> path, List<LocationView> points) {
        for (LocationView point : points) {
            if (path.isEmpty() || !path.get(path.size() - 1).equals(point)) {
                path.add(point);
            }
        }
    }

    private static List<LocationView> polyline(String text) {
        if (text.isBlank()) {
            return List.of();
        }
        var points = new ArrayList<LocationView>();
        for (String part : text.split(";")) {
            String[] pair = part.split(",");
            if (pair.length != 2) {
                return List.of();
            }
            try {
                double lng = Double.parseDouble(pair[0]);
                double lat = Double.parseDouble(pair[1]);
                if (!(Math.abs(lng) <= 180 && Math.abs(lat) <= 90)) {
                    return List.of();
                }
                points.add(new LocationView(lng, lat));
            } catch (NumberFormatException error) {
                return List.of();
            }
        }
        return points;
    }

    private static String coordinate(LocationView point) {
        return String.format(Locale.ROOT, "%.6f,%.6f", point.lng(), point.lat());
    }

    private static boolean validDate(String value) {
        try {
            return LocalDate.parse(value).toString().equals(value);
        } catch (java.time.DateTimeException error) {
            return false;
        }
    }

    private static Integer number(JsonNode value, int min, int max) {
        try {
            int parsed = Integer.parseInt(value.asText());
            return parsed >= min && parsed <= max ? parsed : null;
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private static Integer fareFen(JsonNode value) {
        try {
            var fare = new BigDecimal(value.asText());
            return fare.signum() < 0 || fare.compareTo(BigDecimal.valueOf(10000)) > 0 ? null
                    : fare.movePointRight(2).setScale(0, RoundingMode.HALF_UP).intValueExact();
        } catch (ArithmeticException | NumberFormatException error) {
            return null;
        }
    }
}
