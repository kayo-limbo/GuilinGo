package com.guilingo.trip;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guilingo.catalog.PlaceView;
import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import lombok.Data;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static com.guilingo.trip.TripModels.*;

@Service
public class EditService {
    private final PlaceLookup places;
    private final TripRules rules;
    private final PlanService plans;
    private final ObjectMapper mapper;

    public EditService(PlaceLookup places, TripRules rules, PlanService plans, ObjectMapper mapper) {
        this.places = places;
        this.rules = rules;
        this.plans = plans;
        this.mapper = mapper;
    }

    public TripResult edit(EditBody request) {
        if (request.getBaseVersion() != request.getTrip().getVersion()) {
            throw new ApiException(409, "STALE_TRIP_VERSION", "行程版本已变化，请按最新行程重新编辑", true, Map.of("currentVersion", request.getTrip().getVersion()));
        }
        Trip trip = mapper.convertValue(request.getTrip(), Trip.class);
        apply(trip, request.getOperation());
        trip.setVersion(trip.getVersion() + 1);
        trip.setUpdatedAt(Ids.now());
        rules.recomputeBudget(trip);
        return plans.toResult(trip);
    }

    private void apply(Trip trip, JsonNode operation) {
        String type = text(operation, "type");
        switch (type) {
            case "set_lock" -> update(trip, text(operation, "itemId"), item -> item.setLocked(operation.path("locked").asBoolean()));
            case "set_status" -> update(trip, text(operation, "itemId"), item -> {
                List<String> order = List.of("planned", "in_progress", "completed");
                String status = text(operation, "status");
                if (order.indexOf(status) != order.indexOf(item.getStatus()) + 1) {
                    throw new ApiException(422, "TRIP_CONFLICT", "状态只能按计划中、进行中、已完成向前推进", false, Map.of(
                            "issues", List.of(Issue.of("INVALID_STATUS_TRANSITION", "请按计划中、进行中、已完成的顺序更新状态", "blocking", List.of(item.getId()), "status"))
                    ));
                }
                item.setStatus(status);
            });
            case "remove" -> remove(trip, text(operation, "itemId"));
            case "replace" -> replace(trip, text(operation, "itemId"), text(operation, "placeId"));
            case "add" -> add(trip, text(operation, "placeId"), text(operation, "targetDate"), nullable(operation, "beforeItemId"));
            case "move" -> move(trip, text(operation, "itemId"), text(operation, "targetDate"), nullable(operation, "beforeItemId"));
            default -> throw new ApiException(400, "INVALID_REQUEST", "不支持的编辑操作", false, null);
        }
    }

    private void update(Trip trip, String itemId, java.util.function.Consumer<TripItem> change) {
        Located located = locate(trip, itemId);
        change.accept(located.item());
    }

    private void remove(Trip trip, String itemId) {
        Located located = locate(trip, itemId);
        if (rules.isProtected(located.item())) {
            throw protectedFailure(located.item().getId());
        }
        located.day().getItems().remove(located.itemIndex());
        reconnect(trip, located.dayIndex(), located.itemIndex());
    }

    private void replace(Trip trip, String itemId, String placeId) {
        PlaceView place = requirePlace(placeId);
        Located located = locate(trip, itemId);
        if (rules.isProtected(located.item())) {
            throw protectedFailure(located.item().getId());
        }
        located.day().getItems().set(located.itemIndex(), plans.blankItem(place, Ids.id("item"), located.item().getStartsAt(), trip.getPartySize()));
        reconnect(trip, located.dayIndex(), located.itemIndex());
        reconnect(trip, located.dayIndex(), located.itemIndex() + 1);
    }

    private void add(Trip trip, String placeId, String targetDate, String beforeItemId) {
        PlaceView place = requirePlace(placeId);
        int dayIndex = dayIndex(trip, targetDate);
        TripDay day = trip.getDays().get(dayIndex);
        if (beforeItemId != null && day.getItems().stream().noneMatch(item -> item.getId().equals(beforeItemId))) {
            throw missing(beforeItemId);
        }
        String startsAt = beforeItemId == null ? appendStart(trip, targetDate) : day.getItems().stream().filter(item -> item.getId().equals(beforeItemId)).findFirst().map(TripItem::getStartsAt).orElse(targetDate + "T09:00:00+08:00");
        TripItem item = plans.blankItem(place, Ids.id("item"), startsAt, trip.getPartySize());
        if (beforeItemId == null) {
            day.getItems().add(item);
        } else {
            int index = indexOf(day, beforeItemId);
            day.getItems().add(index, item);
        }
        int itemIndex = indexOf(day, item.getId());
        reconnect(trip, dayIndex, itemIndex);
        reconnect(trip, dayIndex, itemIndex + 1);
    }

    private void move(Trip trip, String itemId, String targetDate, String beforeItemId) {
        Located located = locate(trip, itemId);
        if (rules.isProtected(located.item())) {
            throw protectedFailure(located.item().getId());
        }
        if (itemId.equals(beforeItemId)) {
            throw new ApiException(400, "INVALID_REQUEST", "不能把活动移动到自己前面", false, Map.of(
                    "fields", List.of(Map.of("path", "operation.beforeItemId", "message", "不能把活动移动到自己前面"))
            ));
        }
        int targetIndex = dayIndex(trip, targetDate);
        TripDay target = trip.getDays().get(targetIndex);
        located.day().getItems().remove(located.itemIndex());
        if (beforeItemId != null && target.getItems().stream().noneMatch(item -> item.getId().equals(beforeItemId))) {
            located.day().getItems().add(located.itemIndex(), located.item());
            throw missing(beforeItemId);
        }
        if (beforeItemId == null) {
            target.getItems().add(located.item());
        } else {
            target.getItems().add(indexOf(target, beforeItemId), located.item());
        }
        reconnect(trip, located.dayIndex(), located.itemIndex());
        Located next = locate(trip, itemId);
        reconnect(trip, next.dayIndex(), next.itemIndex());
        reconnect(trip, next.dayIndex(), next.itemIndex() + 1);
    }

    private void reconnect(Trip trip, int dayIndex, int itemIndex) {
        if (dayIndex < 0 || dayIndex >= trip.getDays().size()) {
            return;
        }
        TripDay day = trip.getDays().get(dayIndex);
        if (itemIndex < 0 || itemIndex >= day.getItems().size()) {
            return;
        }
        TripItem item = day.getItems().get(itemIndex);
        if (rules.isProtected(item)) {
            return;
        }
        TripItem previous = previous(trip, dayIndex, itemIndex);
        if (previous == null && dayIndex > 0) {
            item.setIncomingLeg(null);
            return;
        }
        item.setIncomingLeg(plans.unknownLeg(trip.getPreferences().getTransportMode()));
    }

    private TripItem previous(Trip trip, int dayIndex, int itemIndex) {
        if (itemIndex > 0) {
            return trip.getDays().get(dayIndex).getItems().get(itemIndex - 1);
        }
        for (int index = dayIndex - 1; index >= 0; index--) {
            List<TripItem> items = trip.getDays().get(index).getItems();
            if (!items.isEmpty()) {
                return items.get(items.size() - 1);
            }
        }
        return null;
    }

    private String appendStart(Trip trip, String targetDate) {
        TripDay day = trip.getDays().stream().filter(candidate -> candidate.getDate().equals(targetDate)).findFirst().orElseThrow();
        if (day.getItems().isEmpty()) {
            return targetDate + "T09:00:00+08:00";
        }
        TripItem last = day.getItems().get(day.getItems().size() - 1);
        return Ids.plusMinutes(OffsetDateTime.parse(last.getStartsAt()).toString(), last.getStayMinutes());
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
        throw missing(itemId);
    }

    private int dayIndex(Trip trip, String date) {
        for (int index = 0; index < trip.getDays().size(); index++) {
            if (trip.getDays().get(index).getDate().equals(date)) {
                return index;
            }
        }
        throw new ApiException(400, "INVALID_REQUEST", "目标日期不在行程内", false, Map.of(
                "fields", List.of(Map.of("path", "operation.targetDate", "message", "目标日期不在行程内"))
        ));
    }

    private int indexOf(TripDay day, String itemId) {
        for (int index = 0; index < day.getItems().size(); index++) {
            if (day.getItems().get(index).getId().equals(itemId)) {
                return index;
            }
        }
        return -1;
    }

    private PlaceView requirePlace(String placeId) {
        return places.findPlace(placeId).orElseThrow(() -> new ApiException(404, "PLACE_NOT_FOUND", "地点不在目录中", false, Map.of("placeId", placeId)));
    }

    private ApiException missing(String itemId) {
        return new ApiException(400, "INVALID_REQUEST", "行程中没有这个活动", false, Map.of(
                "fields", List.of(Map.of("path", "operation.itemId", "message", "找不到活动 " + itemId))
        ));
    }

    private ApiException protectedFailure(String itemId) {
        return new ApiException(422, "TRIP_CONFLICT", "该活动已锁定或已经开始，解锁后才能修改", false, Map.of(
                "issues", List.of(Issue.of("PROTECTED_ITEM_CONFLICT", "请先解锁，再调整地点、时间或顺序。进行中和已完成的活动不能这样修改。", "blocking", List.of(itemId)))
        ));
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private String nullable(JsonNode node, String field) {
        return text(node, field);
    }

    private record Located(int dayIndex, int itemIndex, TripDay day, TripItem item) {
    }

    @Data
    public static class EditBody {
        private Trip trip;
        private int baseVersion;
        private JsonNode operation;
    }
}
