package com.guilingo.trip;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.trip.TripModels.Trip;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class SavedTripService {
    private final SavedTripRepository trips;
    private final ObjectMapper objectMapper;

    public SavedTripService(SavedTripRepository trips, ObjectMapper objectMapper) {
        this.trips = trips;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Trip create(String userId, Trip trip) {
        if (trip.getId() == null || trip.getId().isBlank()) {
            trip.setId(Ids.id("trip"));
        }
        prepare(trip, true);
        String key = key(userId, trip.getId());
        if (trips.existsById(key)) {
            throw new ApiException(409, "TRIP_EXISTS", "这个行程已经保存过", false, Map.of("tripId", trip.getId()));
        }
        SavedTripEntity entity = new SavedTripEntity();
        entity.setId(key);
        entity.setUserId(userId);
        entity.setCreatedAt(trip.getUpdatedAt());
        write(entity, trip);
        trips.save(entity);
        return trip;
    }

    @Transactional(readOnly = true)
    public List<TripSummary> list(String userId) {
        return trips.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(entity -> new TripSummary(
                        entity.getTripId(),
                        entity.getVersion(),
                        entity.getStartDate(),
                        entity.getEndDate(),
                        entity.getPartySize(),
                        entity.getUpdatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public Trip get(String userId, String tripId) {
        return read(require(userId, tripId));
    }

    @Transactional
    public Trip update(String userId, String tripId, Trip trip) {
        SavedTripEntity entity = requireForWrite(userId, tripId);
        if (trip.getId() != null && !trip.getId().isBlank() && !trip.getId().equals(tripId)) {
            invalid("id", "路径里的行程编号和请求体不一致");
        }
        trip.setId(tripId);
        if (trip.getVersion() != entity.getVersion()) {
            throw new ApiException(409, "STALE_TRIP_VERSION", "行程版本已变化，请先读取最新保存的行程再修改", true, Map.of(
                    "currentVersion", entity.getVersion()
            ));
        }
        prepare(trip, false);
        trip.setVersion(entity.getVersion() + 1);
        trip.setUpdatedAt(Ids.now());
        write(entity, trip);
        trips.save(entity);
        return trip;
    }

    @Transactional
    public void delete(String userId, String tripId) {
        trips.delete(requireForWrite(userId, tripId));
    }

    private SavedTripEntity require(String userId, String tripId) {
        return trips.findById(key(userId, tripId)).orElseThrow(() -> notFound(tripId));
    }

    private SavedTripEntity requireForWrite(String userId, String tripId) {
        return trips.findLockedById(key(userId, tripId)).orElseThrow(() -> notFound(tripId));
    }

    private ApiException notFound(String tripId) {
        return new ApiException(404, "TRIP_NOT_FOUND", "没有找到这份已保存的行程", false, Map.of("tripId", tripId));
    }

    private void prepare(Trip trip, boolean creating) {
        if (trip.getId() == null || !trip.getId().matches("[A-Za-z0-9_]{1,64}")) {
            invalid("id", "行程编号只能是字母、数字或下划线");
        }
        if (trip.getStartDate() == null || trip.getStartDate().isBlank()) {
            invalid("startDate", "请填写开始日期");
        }
        if (trip.getEndDate() == null || trip.getEndDate().isBlank()) {
            invalid("endDate", "请填写结束日期");
        }
        LocalDate start = parseDate("startDate", trip.getStartDate());
        LocalDate end = parseDate("endDate", trip.getEndDate());
        if (end.isBefore(start)) {
            invalid("endDate", "结束日期不能早于开始日期");
        }
        if (trip.getPartySize() < 1) {
            invalid("partySize", "人数需要是正整数");
        }
        if (trip.getDays() == null) {
            trip.setDays(new ArrayList<>());
        }
        if (creating) {
            if (trip.getVersion() < 1) {
                trip.setVersion(1);
            }
            trip.setUpdatedAt(Ids.now());
        }
    }

    private LocalDate parseDate(String path, String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            invalid(path, "日期格式应为 YYYY-MM-DD");
            throw new IllegalStateException(exception);
        }
    }

    private void write(SavedTripEntity entity, Trip trip) {
        entity.setTripId(trip.getId());
        entity.setVersion(trip.getVersion());
        entity.setStartDate(trip.getStartDate());
        entity.setEndDate(trip.getEndDate());
        entity.setPartySize(trip.getPartySize());
        entity.setUpdatedAt(trip.getUpdatedAt());
        try {
            entity.setPayload(objectMapper.writeValueAsString(trip));
        } catch (JsonProcessingException exception) {
            invalid("trip", "行程内容无法保存");
        }
    }

    private Trip read(SavedTripEntity entity) {
        try {
            return objectMapper.readValue(entity.getPayload(), Trip.class);
        } catch (JsonProcessingException exception) {
            throw new ApiException(500, "INTERNAL_ERROR", "已保存的行程无法读取", false, null);
        }
    }

    private String key(String userId, String tripId) {
        return userId + ":" + tripId;
    }

    private void invalid(String path, String message) {
        throw new ApiException(400, "INVALID_REQUEST", "请求字段不完整", false, Map.of(
                "fields", List.of(Map.of("path", path, "message", message))
        ));
    }

    public record TripSummary(
            String id,
            int version,
            String startDate,
            String endDate,
            int partySize,
            String updatedAt
    ) {
    }
}
