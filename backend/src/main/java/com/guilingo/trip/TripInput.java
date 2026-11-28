package com.guilingo.trip;

import com.fasterxml.jackson.databind.JsonNode;
import com.guilingo.common.ApiException;
import com.guilingo.travel.TravelData;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.DateTimeException;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.guilingo.trip.TripModels.*;

final class TripInput {
    private static final Set<String> ITEM_STATUSES = Set.of("planned", "in_progress", "completed");
    private static final Set<String> COST_CATEGORIES = Set.of("admission", "local_transport", "food", "experience", "other");

    private TripInput() {}

    static void snapshot(Trip trip, int baseVersion) {
        if (trip == null || trip.getId() == null || trip.getId().isBlank() || trip.getVersion() < 1 || baseVersion < 1) {
            throw invalid("trip", "请提供有效的行程和版本");
        }
        if (baseVersion != trip.getVersion()) {
            throw new ApiException(409, "STALE_TRIP_VERSION", "行程版本已变化，请使用最新行程", true,
                    Map.of("currentVersion", trip.getVersion()));
        }
        var dates = dates(trip.getStartDate(), trip.getEndDate(), "trip.endDate", 14);
        if (trip.getPartySize() < 1 || trip.getPartySize() > 100 || trip.getPreferences() == null
                || trip.getPreferences().getTransportMode() == null
                || !TravelData.MODES.contains(trip.getPreferences().getTransportMode())
                || trip.getPreferences().getMaxWalkingMetersPerDay() != null && trip.getPreferences().getMaxWalkingMetersPerDay() < 0) {
            throw invalid("trip.preferences", "人数、交通方式或步行限制无效");
        }
        if (trip.getOrigin() == null || trip.getOrigin().getLocation() == null) {
            throw invalid("trip.origin", "行程缺少出发点坐标");
        }
        var budget = trip.getBudget();
        if (budget == null || budget.getIncludedCategories() == null
                || budget.getIncludedCategories().stream().anyMatch(category -> category == null || !COST_CATEGORIES.contains(category))
                || budget.getSpentOutsidePlanFen() < 0 || budget.getLimitFen() != null && budget.getLimitFen() < 0
                || budget.getRemainingLimitFen() != null && budget.getRemainingLimitFen() < 0) {
            throw invalid("trip.budget", "费用类别或预算金额无效");
        }
        if (trip.getDays() == null || trip.getDays().size() != dates.size()) {
            throw invalid("trip.days", "每天应提供一条日程");
        }
        var ids = new HashSet<String>();
        for (int i = 0; i < dates.size(); i++) {
            TripDay day = trip.getDays().get(i);
            if (day == null || !dates.get(i).equals(day.getDate()) || day.getItems() == null || day.getItems().size() > 50) {
                throw invalid("trip.days", "日程日期或活动列表无效");
            }
            for (TripItem item : day.getItems()) {
                if (item == null || item.getId() == null || item.getId().isBlank() || !ids.add(item.getId())
                        || item.getPlaceId() == null || item.getPlaceId().isBlank() || item.getStayMinutes() < 1
                        || item.getStayMinutes() > 1440 || item.getStatus() == null || !ITEM_STATUSES.contains(item.getStatus())
                        || item.getCosts() == null || item.getCosts().stream().anyMatch(cost -> cost == null
                            || cost.getCategory() == null || !COST_CATEGORIES.contains(cost.getCategory())
                            || cost.getAmountFen() != null && cost.getAmountFen() < 0)
                        || item.getIncomingLeg() != null && item.getIncomingLeg().getDurationMinutes() != null
                            && (item.getIncomingLeg().getDurationMinutes() < 0 || item.getIncomingLeg().getDurationMinutes() > 1440)
                        || !onDate(item.getStartsAt(), day.getDate())) {
                    throw invalid("trip.days.items", "活动的地点、时间、状态或费用无效");
                }
            }
        }
    }

    static boolean onDate(String startsAt, String date) {
        try {
            return startsAt != null && OffsetDateTime.parse(startsAt).toLocalDate().toString().equals(date);
        } catch (DateTimeException error) {
            return false;
        }
    }

    static List<String> dates(String from, String to, String field, int maxDays) {
        LocalDate first = date(from, field);
        LocalDate last = date(to, field);
        long span = ChronoUnit.DAYS.between(first, last);
        if (span < 0 || span >= maxDays) {
            throw invalid(field, "日期范围无效，最多 " + maxDays + " 天");
        }
        return first.datesUntil(last.plusDays(1)).map(LocalDate::toString).toList();
    }

    private static LocalDate date(String value, String field) {
        try {
            if (value != null && value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                return LocalDate.parse(value);
            }
        } catch (DateTimeException ignored) {
            // The API uses a single validation response for malformed dates.
        }
        throw invalid(field, "日期须为 YYYY-MM-DD");
    }

    static String text(JsonNode node, String field, String scope, boolean required) {
        JsonNode value = node.path(field);
        if (!required && (value.isMissingNode() || value.isNull())) {
            return null;
        }
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw invalid(scope + "." + field, "请提供有效的文本值");
        }
        return value.textValue();
    }

    static int nonnegative(JsonNode value, String field) {
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 0) {
            throw invalid(field, "请输入非负整数");
        }
        return value.intValue();
    }

    static ApiException invalid(String field, String message) {
        return new ApiException(400, "INVALID_REQUEST", message, false,
                Map.of("fields", List.of(Map.of("path", field, "message", message))));
    }
}
