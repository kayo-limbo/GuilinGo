package com.guilingo.trip;

import com.guilingo.catalog.LocationView;
import com.guilingo.catalog.PlaceView;
import com.guilingo.common.Issue;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

public final class TripModels {
    private TripModels() {
    }

    @Data
    @NoArgsConstructor
    public static class Cost {
        private String category;
        private Integer amountFen;
    }

    @Data
    @NoArgsConstructor
    public static class Opening {
        private String status;
        private String source;
        private String fetchedAt;
    }

    @Data
    @NoArgsConstructor
    public static class RouteLeg {
        private String mode;
        private Integer durationMinutes;
        private Integer distanceMeters;
        private Integer walkingDistanceMeters;
        private List<LocationView> path = new ArrayList<>();
        private String status;
        private String source;
        private String fetchedAt;
    }

    @Data
    @NoArgsConstructor
    public static class TripItem {
        private String id;
        private String placeId;
        private String startsAt;
        private int stayMinutes;
        private RouteLeg incomingLeg;
        private List<Cost> costs = new ArrayList<>();
        private Opening opening;
        private String status;
        private boolean locked;
        private String reason;
        private List<String> cultureTags = new ArrayList<>();
        private List<com.guilingo.catalog.SourceView> sources = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    public static class TripDay {
        private String date;
        private List<TripItem> items = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    public static class Preferences {
        private List<String> interests = new ArrayList<>();
        private String transportMode;
        private String pace;
        private Integer maxWalkingMetersPerDay;
    }

    @Data
    @NoArgsConstructor
    public static class Origin {
        private String placeId;
        private String name;
        private LocationView location;
    }

    @Data
    @NoArgsConstructor
    public static class Budget {
        private Integer limitFen;
        private List<String> includedCategories = new ArrayList<>();
        private int spentOutsidePlanFen;
        private Integer remainingLimitFen;
        private int knownTotalFen;
        private Integer knownRemainingFen;
        private boolean hasUnknownCosts;
    }

    @Data
    @NoArgsConstructor
    public static class Trip {
        private String id;
        private int version;
        private String startDate;
        private String endDate;
        private int partySize;
        private Origin origin;
        private Preferences preferences;
        private Budget budget;
        private List<TripDay> days = new ArrayList<>();
        private String updatedAt;
    }

    @Data
    @NoArgsConstructor
    public static class ToolRun {
        private String tool;
        private String status;
        private String message;
        private int durationMs;
    }

    @Data
    @NoArgsConstructor
    public static class WeatherCondition {
        private String text;
        private Integer tempMinC;
        private Integer tempMaxC;
        private Integer precipProbabilityPercent;
    }

    @Data
    @NoArgsConstructor
    public static class WeatherReport {
        private String region;
        private String date;
        private WeatherCondition condition;
        private String source;
        private String fetchedAt;
        private String status;
    }

    @Data
    @NoArgsConstructor
    public static class TripResult {
        private Trip trip;
        private List<PlaceView> places = new ArrayList<>();
        private List<Issue> issues = new ArrayList<>();
        private List<WeatherReport> weather = new ArrayList<>();
        private List<ToolRun> toolRuns = new ArrayList<>();
    }

    @Data
    @NoArgsConstructor
    public static class Change {
        private String kind;
        private String beforeItemId;
        private String afterItemId;
        private String reason;
    }

    @Data
    @NoArgsConstructor
    public static class SummaryDelta {
        private int knownCostDeltaFen;
        private int knownTravelDeltaMinutes;
        private boolean hasUnknownCosts;
        private boolean hasUnknownTravel;
    }
}
