package com.guilingo.trip;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guilingo.catalog.PlaceView;
import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import lombok.Data;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.guilingo.trip.TripModels.*;

@Service
public class ReplanService {
    private final PlaceLookup places;
    private final TripRules rules;
    private final PlanService plans;
    private final ObjectMapper mapper;

    public ReplanService(PlaceLookup places, TripRules rules, PlanService plans, ObjectMapper mapper) {
        this.places = places;
        this.rules = rules;
        this.plans = plans;
        this.mapper = mapper;
    }

    public Proposal replan(ReplanBody request) {
        if (request.getBaseVersion() != request.getTrip().getVersion()) {
            throw new ApiException(409, "STALE_TRIP_VERSION", "行程版本已变化，请按最新行程重新生成调整方案", true, Map.of("currentVersion", request.getTrip().getVersion()));
        }
        Trip original = request.getTrip();
        Trip next = mapper.convertValue(original, Trip.class);
        JsonNode event = request.getEvent();
        String type = event.path("type").asText();
        if ("weather_changed".equals(type) && !plans.mock()) {
            throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "暂时无法获取用于判断的天气预报", true, Map.of("tool", "getWeather"));
        }
        if ("budget_changed".equals(type) && !event.has("remainingLimitFen") && !event.has("spentOutsidePlanFen")) {
            throw new ApiException(400, "INVALID_REQUEST", "预算变更至少提供一项", false, Map.of(
                    "fields", List.of(Map.of("path", "event", "message", "请提供剩余额度或计划外支出"))
            ));
        }
        List<Issue> extra = apply(next, event);
        next.setVersion(next.getVersion() + 1);
        rules.recomputeBudget(next);
        if ("budget_changed".equals(type)) {
            boolean overLimit = next.getBudget().getLimitFen() != null && next.getBudget().getKnownTotalFen() > next.getBudget().getLimitFen();
            boolean overRemaining = next.getBudget().getKnownRemainingFen() != null && next.getBudget().getKnownRemainingFen() < 0;
            if (overLimit || overRemaining) {
                throw new ApiException(422, "TRIP_CONFLICT", "调整后的已知费用超过预算", false, Map.of(
                        "issues", List.of(Issue.of("OVER_BUDGET", overLimit ? "已知费用已超过预算上限" : "已知的未出行费用已超过剩余额度", "blocking", List.of(), "budget"))
                ));
            }
        }
        TripResult candidate = plans.toResult(next);
        candidate.getIssues().addAll(extra);
        Proposal proposal = new Proposal();
        proposal.setId(Ids.id("proposal"));
        proposal.setTripId(next.getId());
        proposal.setBaseVersion(request.getBaseVersion());
        proposal.setEvent(event);
        proposal.setReason(reason(event, extra));
        proposal.setChanges(rules.diffTrip(original, next));
        proposal.setCandidate(candidate);
        proposal.setSummaryDelta(rules.summaryDelta(original, next));
        return proposal;
    }

    private List<Issue> apply(Trip trip, JsonNode event) {
        return switch (event.path("type").asText()) {
            case "place_unavailable" -> unavailable(trip, event.path("itemId").asText(), event.path("reason").isMissingNode() || event.path("reason").isNull() ? null : event.path("reason").asText());
            case "delayed" -> delay(trip, event.path("date").asText(), event.path("minutes").asInt(), event.hasNonNull("itemId") ? event.path("itemId").asText() : null);
            case "budget_changed" -> {
                if (event.has("remainingLimitFen")) {
                    trip.getBudget().setRemainingLimitFen(event.get("remainingLimitFen").isNull() ? null : event.get("remainingLimitFen").asInt());
                }
                if (event.has("spentOutsidePlanFen")) {
                    trip.getBudget().setSpentOutsidePlanFen(event.get("spentOutsidePlanFen").asInt());
                }
                yield List.of();
            }
            case "weather_changed" -> weather(trip, event.path("region").asText(), event.path("date").asText());
            default -> throw new ApiException(400, "INVALID_REQUEST", "不支持的重规划事件", false, null);
        };
    }

    private List<Issue> unavailable(Trip trip, String itemId, String reasonText) {
        Located located = locate(trip, itemId);
        TripItem item = located.item();
        if (item.isLocked()) {
            throw new ApiException(422, "TRIP_CONFLICT", "锁定活动与本次景点不可用事件冲突", false, Map.of(
                    "issues", List.of(Issue.of("LOCKED_ITEM_UNAVAILABLE", "该活动已锁定。可解锁后重新生成调整方案。", "blocking", List.of(item.getId())))
            ));
        }
        if (!"planned".equals(item.getStatus())) {
            throw new ApiException(422, "TRIP_CONFLICT", "进行中或已完成的活动不能因为景点不可用被移除", false, Map.of(
                    "issues", List.of(Issue.of("PROTECTED_ITEM_CONFLICT", "该活动已经开始或完成，调整方案不会删除它。", "blocking", List.of(item.getId())))
            ));
        }
        located.day().getItems().remove(located.itemIndex());
        if (located.itemIndex() < located.day().getItems().size()) {
            TripItem following = located.day().getItems().get(located.itemIndex());
            if (!rules.isProtected(following)) {
                following.setIncomingLeg(located.itemIndex() > 0 || located.dayIndex() == 0 ? plans.unknownLeg(trip.getPreferences().getTransportMode()) : null);
            }
        }
        return List.of();
    }

    private List<Issue> delay(Trip trip, String date, int minutes, String itemId) {
        TripDay day = trip.getDays().stream().filter(candidate -> candidate.getDate().equals(date)).findFirst()
                .orElseThrow(() -> new ApiException(400, "INVALID_REQUEST", "日期不在行程内", false, Map.of(
                        "fields", List.of(Map.of("path", "event.date", "message", "日期不在行程内"))
                )));
        int startIndex = -1;
        for (int index = 0; index < day.getItems().size(); index++) {
            if ("planned".equals(day.getItems().get(index).getStatus())) {
                startIndex = index;
                break;
            }
        }
        if (itemId != null) {
            startIndex = -1;
            for (int index = 0; index < day.getItems().size(); index++) {
                if (day.getItems().get(index).getId().equals(itemId)) {
                    startIndex = index + 1;
                    break;
                }
            }
            if (startIndex < 0) {
                throw new ApiException(400, "INVALID_REQUEST", "当天没有这个活动", false, Map.of(
                        "fields", List.of(Map.of("path", "event.itemId", "message", "当天没有这个活动"))
                ));
            }
        }
        if (startIndex < 0) {
            throw new ApiException(422, "TRIP_CONFLICT", "当天没有尚未开始的活动可以顺延", false, Map.of(
                    "issues", List.of(Issue.of("PROTECTED_ITEM_CONFLICT", "当天活动都已开始或完成。", "blocking", day.getItems().stream().map(TripItem::getId).toList()))
            ));
        }
        List<TripItem> affected = new ArrayList<>(day.getItems().subList(startIndex, day.getItems().size()));
        List<TripItem> blocked = affected.stream().filter(rules::isProtected).toList();
        if (!blocked.isEmpty()) {
            throw new ApiException(422, "TRIP_CONFLICT", "顺延会改动受保护的活动", false, Map.of(
                    "issues", List.of(Issue.of("PROTECTED_ITEM_CONFLICT", "锁定、进行中或已完成的活动不能被顺延。", "blocking", blocked.stream().map(TripItem::getId).toList()))
            ));
        }
        for (TripItem item : affected) {
            item.setStartsAt(Ids.plusMinutes(item.getStartsAt(), minutes));
        }
        return List.of();
    }

    private List<Issue> weather(Trip trip, String region, String date) {
        List<Issue> issues = new ArrayList<>();
        for (TripDay day : trip.getDays()) {
            if (!day.getDate().equals(date)) {
                continue;
            }
            for (TripItem item : day.getItems()) {
                PlaceView place = places.findPlace(item.getPlaceId()).orElse(null);
                if (place == null || !region.equals(place.region())) {
                    continue;
                }
                if (!"outdoor".equals(place.setting()) && !"mixed".equals(place.setting())) {
                    continue;
                }
                issues.add(Issue.of("WEATHER_IMPACT", place.name() + "在 " + date + " 可能受天气影响", "warning", List.of(item.getId())));
            }
        }
        return issues;
    }

    private String reason(JsonNode event, List<Issue> extra) {
        return switch (event.path("type").asText()) {
            case "place_unavailable" -> (event.path("reason").isMissingNode() || event.path("reason").isNull() ? "用户标记该次到访暂时不可用" : "原因：" + event.path("reason").asText()) + "。已保留其余活动，并标出需要重新确认的路段。";
            case "delayed" -> "已处理延误。";
            case "budget_changed" -> "已按新的预算绝对值重新计算已知费用。";
            case "weather_changed" -> extra.isEmpty() ? "这个区域和日期没有需要标出的户外活动。" : "已根据演示天气预报标出可能受影响的活动。确认前正式行程不会被替换。";
            default -> "已生成调整方案。";
        };
    }

    private Located locate(Trip trip, String itemId) {
        for (int dayIndex = 0; dayIndex < trip.getDays().size(); dayIndex++) {
            TripDay day = trip.getDays().get(dayIndex);
            for (int itemIndex = 0; itemIndex < day.getItems().size(); itemIndex++) {
                if (day.getItems().get(itemIndex).getId().equals(itemId)) {
                    return new Located(dayIndex, itemIndex, day, day.getItems().get(itemIndex));
                }
            }
        }
        throw new ApiException(400, "INVALID_REQUEST", "行程中没有这个活动", false, Map.of(
                "fields", List.of(Map.of("path", "event.itemId", "message", "找不到活动 " + itemId))
        ));
    }

    private record Located(int dayIndex, int itemIndex, TripDay day, TripItem item) {
    }

    @Data
    public static class ReplanBody {
        private Trip trip;
        private int baseVersion;
        private JsonNode event;
    }

    @Data
    public static class Proposal {
        private String id;
        private String tripId;
        private int baseVersion;
        private JsonNode event;
        private String reason;
        private List<Change> changes;
        private TripResult candidate;
        private SummaryDelta summaryDelta;
    }
}
