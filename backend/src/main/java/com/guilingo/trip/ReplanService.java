package com.guilingo.trip;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guilingo.agent.AgentPlanner;
import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import lombok.Data;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static com.guilingo.trip.TripModels.*;

@Service
public class ReplanService {
    private final TripRules rules;
    private final PlanService plans;
    private final ObjectMapper mapper;
    private final AgentPlanner agent;
    private final TripRouting routing;

    public ReplanService(TripRules rules, PlanService plans, ObjectMapper mapper, AgentPlanner agent, TripRouting routing) {
        this.rules = rules;
        this.plans = plans;
        this.mapper = mapper;
        this.agent = agent;
        this.routing = routing;
    }

    public Proposal replan(ReplanBody request) {
        TripInput.snapshot(request.getTrip(), request.getBaseVersion());
        Trip original = request.getTrip();
        Trip next = mapper.convertValue(original, Trip.class);
        JsonNode event = request.getEvent();
        if (event == null || !event.isObject()) {
            throw TripInput.invalid("event", "请提供调整事件");
        }
        String type = TripInput.text(event, "type", "event", true);
        if ("budget_changed".equals(type) && !event.has("remainingLimitFen") && !event.has("spentOutsidePlanFen")) {
            throw new ApiException(400, "INVALID_REQUEST", "预算变更至少提供一项", false, Map.of(
                    "fields", List.of(Map.of("path", "event", "message", "请提供剩余额度或计划外支出"))
            ));
        }
        AgentPlanner.WeatherAdjustment adjustment = "weather_changed".equals(type)
                ? agent.adjustWeather(original, next, event, plans) : null;
        var runs = new ArrayList<ToolRun>();
        if (adjustment == null) {
            apply(next, event, type);
            if (!"delayed".equals(type)) {
                runs.add(routing.reconnect(original, next, false));
            }
            rules.recomputeBudget(next);
            rules.requireFeasible(next);
            runs.add(plans.validationRun(next));
        } else {
            runs.addAll(adjustment.runs());
        }
        next.setVersion(next.getVersion() + 1);
        next.setUpdatedAt(Ids.now());
        TripResult candidate = plans.toResult(next, runs);
        if (adjustment != null) {
            candidate.getIssues().addAll(adjustment.issues());
        }
        Proposal proposal = new Proposal();
        proposal.setId(Ids.id("proposal"));
        proposal.setTripId(next.getId());
        proposal.setBaseVersion(request.getBaseVersion());
        proposal.setEvent(event);
        proposal.setReason(adjustment == null ? reason(event, original, next) : adjustment.reason());
        proposal.setChanges(rules.diffTrip(original, next));
        if (adjustment != null) {
            for (Change change : proposal.getChanges()) {
                if ("replaced".equals(change.getKind())) {
                    rules.items(next).stream().filter(item -> item.getId().equals(change.getAfterItemId()))
                            .findFirst().ifPresent(item -> change.setReason(item.getReason()));
                }
            }
        }
        proposal.setCandidate(candidate);
        proposal.setSummaryDelta(rules.summaryDelta(original, next));
        return proposal;
    }

    private void apply(Trip trip, JsonNode event, String type) {
        switch (type) {
            case "place_unavailable" -> {
                TripInput.text(event, "reason", "event", false);
                unavailable(trip, TripInput.text(event, "itemId", "event", true));
            }
            case "delayed" -> {
                int minutes = TripInput.nonnegative(event.path("minutes"), "event.minutes");
                if (minutes < 1 || minutes > 1440) {
                    throw TripInput.invalid("event.minutes", "延误须为 1 到 1440 分钟");
                }
                delay(trip, TripInput.text(event, "date", "event", true), minutes,
                        TripInput.text(event, "itemId", "event", false));
            }
            case "budget_changed" -> adjustBudget(trip, event);
            default -> throw TripInput.invalid("event.type", "不支持的重规划事件");
        }
    }

    private void unavailable(Trip trip, String itemId) {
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
    }

    private void delay(Trip trip, String date, int minutes, String itemId) {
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
        for (int index = startIndex; index < day.getItems().size(); index++) {
            TripItem item = day.getItems().get(index);
            String earliest;
            if (index == startIndex && itemId == null) {
                earliest = Ids.plusMinutes(item.getStartsAt(), minutes);
            } else {
                TripItem previous = day.getItems().get(index - 1);
                RouteLeg leg = item.getIncomingLeg();
                int travelMinutes = leg == null || leg.getDurationMinutes() == null ? 0 : leg.getDurationMinutes();
                int delay = index == startIndex ? minutes : 0;
                earliest = Ids.plusMinutes(previous.getStartsAt(), previous.getStayMinutes() + travelMinutes + delay);
            }
            if (!OffsetDateTime.parse(earliest).isAfter(OffsetDateTime.parse(item.getStartsAt()))) {
                break;
            }
            if (rules.isProtected(item)) {
                throw new ApiException(422, "TRIP_CONFLICT", "顺延会改动受保护的活动", false, Map.of(
                        "issues", List.of(Issue.of("PROTECTED_ITEM_CONFLICT", "锁定、进行中或已完成的活动不能被顺延。", "blocking", List.of(item.getId())))
                ));
            }
            item.setStartsAt(earliest);
        }
    }

    private void adjustBudget(Trip trip, JsonNode event) {
        if (event.has("remainingLimitFen")) {
            trip.getBudget().setRemainingLimitFen(event.get("remainingLimitFen").isNull() ? null
                    : TripInput.nonnegative(event.get("remainingLimitFen"), "event.remainingLimitFen"));
        }
        if (event.has("spentOutsidePlanFen")) {
            trip.getBudget().setSpentOutsidePlanFen(TripInput.nonnegative(event.get("spentOutsidePlanFen"), "event.spentOutsidePlanFen"));
        }
        rules.recomputeBudget(trip);
        var removable = rules.items(trip).stream().filter(item -> !rules.isProtected(item) && includedCost(trip, item) > 0)
                .sorted(Comparator.comparingLong((TripItem item) -> includedCost(trip, item)).reversed()).toList();
        for (TripItem item : removable) {
            if (!overBudget(trip) || rules.items(trip).size() <= 1) {
                break;
            }
            locate(trip, item.getId()).day().getItems().remove(item);
            rules.recomputeBudget(trip);
        }
    }

    private static boolean overBudget(Trip trip) {
        Budget budget = trip.getBudget();
        return (budget.getLimitFen() != null && budget.getKnownTotalFen() > budget.getLimitFen())
                || (budget.getKnownRemainingFen() != null && budget.getKnownRemainingFen() < 0);
    }

    private static long includedCost(Trip trip, TripItem item) {
        return item.getCosts().stream().filter(cost -> cost.getAmountFen() != null
                        && trip.getBudget().getIncludedCategories().contains(cost.getCategory()))
                .mapToLong(Cost::getAmountFen).sum();
    }

    private String reason(JsonNode event, Trip original, Trip next) {
        return switch (event.path("type").asText()) {
            case "place_unavailable" -> (event.path("reason").isMissingNode() || event.path("reason").isNull() ? "用户标记该次到访暂时不可用" : "原因：" + event.path("reason").asText()) + "。已保留其余活动，并标出需要重新确认的路段。";
            case "delayed" -> "已处理延误。";
            case "budget_changed" -> rules.items(original).size() == rules.items(next).size()
                    ? "已按新的预算重新计算已知费用。" : "为满足新的预算，提议移除部分尚未开始且未锁定的活动。";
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
