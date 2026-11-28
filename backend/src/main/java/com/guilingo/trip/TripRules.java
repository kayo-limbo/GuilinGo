package com.guilingo.trip;

import com.guilingo.catalog.PlaceView;
import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import com.guilingo.travel.TravelData;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.guilingo.trip.TripModels.*;

@Component
public class TripRules {
    private final PlaceLookup places;

    public TripRules(PlaceLookup places) {
        this.places = places;
    }

    public void recomputeBudget(Trip trip) {
        Set<String> included = new HashSet<>(trip.getBudget().getIncludedCategories());
        long known = 0;
        long plannedKnown = 0;
        boolean unknown = false;
        for (TripItem item : items(trip)) {
            for (Cost cost : item.getCosts()) {
                if (!included.contains(cost.getCategory())) {
                    continue;
                }
                if (cost.getAmountFen() == null) {
                    unknown = true;
                    continue;
                }
                known += cost.getAmountFen();
                if ("planned".equals(item.getStatus())) {
                    plannedKnown += cost.getAmountFen();
                }
            }
        }
        known += trip.getBudget().getSpentOutsidePlanFen();
        if (known > Integer.MAX_VALUE) {
            throw conflict(List.of(Issue.of("OVER_BUDGET", "已知费用超过可处理的金额范围", "blocking", List.of(), "budget")));
        }
        trip.getBudget().setKnownTotalFen((int) known);
        trip.getBudget().setHasUnknownCosts(unknown);
        Integer remaining = trip.getBudget().getRemainingLimitFen();
        trip.getBudget().setKnownRemainingFen(remaining == null ? null : remaining - (int) plannedKnown);
    }

    public List<Issue> collectIssues(Trip trip) {
        List<Issue> issues = new ArrayList<>();
        List<TripDay> days = trip.getDays();
        for (int dayIndex = 0; dayIndex < days.size(); dayIndex++) {
            TripDay day = days.get(dayIndex);
            List<TripItem> dayItems = day.getItems();
            for (int itemIndex = 0; itemIndex < dayItems.size(); itemIndex++) {
                TripItem item = dayItems.get(itemIndex);
                if (!TripInput.onDate(Ids.plusMinutes(item.getStartsAt(), item.getStayMinutes() - 1), day.getDate())) {
                    issues.add(Issue.of("TIME_OVERLAP", "「" + name(item) + "」超出当天可安排时段", "blocking", List.of(item.getId()), "startsAt"));
                }
                if (item.getIncomingLeg() == null) {
                    if (!(dayIndex == 0 && itemIndex == 0)) {
                        issues.add(Issue.of("ORIGIN_UNCONFIRMED", day.getDate() + " 的「" + name(item) + "」还没有确认出发点", "pending", List.of(item.getId()), "incomingLeg"));
                    }
                } else if ("unavailable".equals(item.getIncomingLeg().getStatus())) {
                    issues.add(Issue.of("ROUTE_UNKNOWN", "前往「" + name(item) + "」的路线待确认", "pending", List.of(item.getId()), "incomingLeg"));
                } else if (TravelData.missingGeometry(item.getIncomingLeg())) {
                    issues.add(Issue.of("ROUTE_UNKNOWN", "前往「" + name(item) + "」的路线缺少地图轨迹", "pending", List.of(item.getId()), "incomingLeg.path"));
                }
                if (item.getCosts().stream().anyMatch(cost -> cost.getAmountFen() == null)) {
                    issues.add(Issue.of("COST_UNKNOWN", "「" + name(item) + "」有费用待确认", "pending", List.of(item.getId()), "costs"));
                }
                if (item.getOpening() == null || "unknown".equals(item.getOpening().getStatus())) {
                    issues.add(Issue.of("OPENING_UNKNOWN", "「" + name(item) + "」该时段开放状态待确认", "pending", List.of(item.getId()), "opening"));
                } else if ("closed".equals(item.getOpening().getStatus())) {
                    issues.add(Issue.of("PLACE_CLOSED", "「" + name(item) + "」该时段关闭", "blocking", List.of(item.getId()), "opening"));
                }
                if (itemIndex > 0) {
                    TripItem previous = dayItems.get(itemIndex - 1);
                    long previousEnd = java.time.OffsetDateTime.parse(previous.getStartsAt()).toInstant().toEpochMilli() + previous.getStayMinutes() * 60_000L;
                    long currentStart = java.time.OffsetDateTime.parse(item.getStartsAt()).toInstant().toEpochMilli();
                    if (currentStart < previousEnd) {
                        issues.add(Issue.of("TIME_OVERLAP", "「" + name(previous) + "」和「" + name(item) + "」的时间重叠", "blocking", List.of(previous.getId(), item.getId()), "startsAt"));
                    } else if (item.getIncomingLeg() != null && item.getIncomingLeg().getDurationMinutes() != null
                            && previousEnd + item.getIncomingLeg().getDurationMinutes() * 60_000L > currentStart) {
                        issues.add(Issue.of("TRANSIT_INFEASIBLE", "从「" + name(previous) + "」赶到「" + name(item) + "」的时间不够", "blocking", List.of(previous.getId(), item.getId()), "incomingLeg"));
                    }
                }
            }
            Integer limit = trip.getPreferences().getMaxWalkingMetersPerDay();
            if (limit != null && !dayItems.isEmpty()) {
                boolean missing = dayItems.stream().anyMatch(item -> item.getIncomingLeg() == null || item.getIncomingLeg().getWalkingDistanceMeters() == null);
                long knownWalking = dayItems.stream().map(TripItem::getIncomingLeg)
                        .filter(Objects::nonNull).map(RouteLeg::getWalkingDistanceMeters)
                        .filter(Objects::nonNull).mapToLong(Integer::longValue).sum();
                if (knownWalking > limit) {
                    issues.add(Issue.of("WALKING_LIMIT_EXCEEDED", day.getDate() + " 的已知步行距离超过每日上限", "blocking", dayItems.stream().map(TripItem::getId).toList(), "incomingLeg"));
                } else if (missing) {
                    issues.add(Issue.of("ROUTE_UNKNOWN", day.getDate() + " 的步行距离不完整，无法核对每日上限", "pending", dayItems.stream().map(TripItem::getId).toList(), "incomingLeg"));
                }
            }
        }
        if (trip.getBudget().getLimitFen() != null && trip.getBudget().getKnownTotalFen() > trip.getBudget().getLimitFen()) {
            issues.add(Issue.of("OVER_BUDGET", "已知费用已超过预算上限", "blocking", List.of(), "budget"));
        }
        if (trip.getBudget().getRemainingLimitFen() != null && trip.getBudget().getKnownRemainingFen() != null && trip.getBudget().getKnownRemainingFen() < 0) {
            issues.add(Issue.of("OVER_BUDGET", "已知的未出行费用已超过剩余额度", "blocking", items(trip).stream().filter(item -> "planned".equals(item.getStatus())).map(TripItem::getId).toList(), "budget"));
        }
        return issues;
    }

    void requireFeasible(Trip trip) {
        List<Issue> blocking = collectIssues(trip).stream().filter(issue -> "blocking".equals(issue.severity())).toList();
        if (!blocking.isEmpty()) {
            throw conflict(blocking);
        }
    }

    private static ApiException conflict(List<Issue> issues) {
        return new ApiException(422, "TRIP_CONFLICT", "行程与限制冲突", false, java.util.Map.of("issues", issues));
    }

    public List<PlaceView> placesForTrip(Trip trip) {
        Set<String> ids = new HashSet<>();
        if (trip.getOrigin() != null && trip.getOrigin().getPlaceId() != null) {
            ids.add(trip.getOrigin().getPlaceId());
        }
        items(trip).forEach(item -> ids.add(item.getPlaceId()));
        List<PlaceView> result = new ArrayList<>();
        for (String id : ids) {
            places.findPlace(id).ifPresent(result::add);
        }
        return result;
    }

    public WeatherReport mockWeather(String region, String date) {
        boolean rainy = "yangshuo".equals(region);
        WeatherCondition condition = new WeatherCondition();
        condition.setText(rainy ? "小雨" : "多云");
        condition.setTempMinC(rainy ? 13 : 11);
        condition.setTempMaxC(rainy ? 17 : 18);
        condition.setPrecipProbabilityPercent(rainy ? 70 : 20);
        WeatherReport report = new WeatherReport();
        report.setRegion(region);
        report.setDate(date);
        report.setCondition(condition);
        report.setSource("演示天气");
        report.setFetchedAt(Ids.MOCK_TIME);
        report.setStatus("available");
        return report;
    }

    public List<WeatherReport> weatherForTrip(Trip trip) {
        List<WeatherReport> reports = new ArrayList<>();
        for (TripDay day : trip.getDays()) {
            Set<String> regions = new HashSet<>();
            for (TripItem item : day.getItems()) {
                places.findPlace(item.getPlaceId()).ifPresent(place -> regions.add(place.region()));
            }
            if (regions.isEmpty()) {
                regions.add("guilin_urban");
            }
            for (String region : regions) {
                reports.add(mockWeather(region, day.getDate()));
            }
        }
        return reports;
    }

    public SummaryDelta summaryDelta(Trip before, Trip after) {
        Travel beforeTravel = travel(before);
        Travel afterTravel = travel(after);
        SummaryDelta delta = new SummaryDelta();
        delta.setKnownCostDeltaFen(after.getBudget().getKnownTotalFen() - before.getBudget().getKnownTotalFen());
        delta.setKnownTravelDeltaMinutes(afterTravel.minutes - beforeTravel.minutes);
        delta.setHasUnknownCosts(before.getBudget().isHasUnknownCosts() || after.getBudget().isHasUnknownCosts());
        delta.setHasUnknownTravel(beforeTravel.unknown || afterTravel.unknown);
        return delta;
    }

    public List<Change> diffTrip(Trip before, Trip after) {
        List<Change> changes = new ArrayList<>();
        List<TripItem> beforeItems = items(before);
        List<TripItem> afterItems = items(after);
        for (TripItem previous : beforeItems) {
            TripItem next = afterItems.stream().filter(item -> item.getId().equals(previous.getId())).findFirst().orElse(null);
            Change change = new Change();
            if (next == null) {
                change.setKind("removed");
                change.setBeforeItemId(previous.getId());
                change.setReason("已移除「" + name(previous) + "」");
            } else if (!previous.getPlaceId().equals(next.getPlaceId())) {
                change.setKind("replaced");
                change.setBeforeItemId(previous.getId());
                change.setAfterItemId(next.getId());
                change.setReason("「" + name(previous) + "」已替换");
            } else if (!previous.getStartsAt().equals(next.getStartsAt()) || previous.getStayMinutes() != next.getStayMinutes() || previous.isLocked() != next.isLocked()) {
                change.setKind("updated");
                change.setBeforeItemId(previous.getId());
                change.setAfterItemId(next.getId());
                change.setReason("「" + name(next) + "」的安排已调整");
            } else {
                change.setKind("kept");
                change.setBeforeItemId(previous.getId());
                change.setAfterItemId(next.getId());
                change.setReason("保留「" + name(next) + "」");
            }
            changes.add(change);
        }
        for (TripItem next : afterItems) {
            if (beforeItems.stream().anyMatch(item -> item.getId().equals(next.getId()))) {
                continue;
            }
            Change change = new Change();
            change.setKind("added");
            change.setAfterItemId(next.getId());
            change.setReason("新增「" + name(next) + "」");
            changes.add(change);
        }
        return changes;
    }

    public boolean isProtected(TripItem item) {
        return item.isLocked() || !"planned".equals(item.getStatus());
    }

    public String name(TripItem item) {
        return places.findPlace(item.getPlaceId()).map(PlaceView::name).orElse(item.getPlaceId());
    }

    public List<TripItem> items(Trip trip) {
        return trip.getDays().stream().flatMap(day -> day.getItems().stream()).toList();
    }

    private Travel travel(Trip trip) {
        int minutes = 0;
        boolean unknown = false;
        for (TripItem item : items(trip)) {
            RouteLeg leg = item.getIncomingLeg();
            if (leg == null || "not_needed".equals(leg.getStatus())) {
                continue;
            }
            if (leg.getDurationMinutes() == null) {
                unknown = true;
            } else {
                minutes += leg.getDurationMinutes();
            }
        }
        return new Travel(minutes, unknown);
    }

    private record Travel(int minutes, boolean unknown) {
    }
}
