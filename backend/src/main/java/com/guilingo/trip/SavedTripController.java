package com.guilingo.trip;

import com.guilingo.auth.AuthService;
import com.guilingo.auth.UserEntity;
import com.guilingo.common.ApiException;
import com.guilingo.common.ApiSuccess;
import com.guilingo.common.Ids;
import com.guilingo.trip.SavedTripService.TripSummary;
import com.guilingo.trip.TripModels.Trip;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class SavedTripController {
    private final AuthService auth;
    private final SavedTripService savedTrips;

    public SavedTripController(AuthService auth, SavedTripService savedTrips) {
        this.auth = auth;
        this.savedTrips = savedTrips;
    }

    @PostMapping("/api/v1/trips")
    public ApiSuccess<Map<String, Trip>> create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Trip trip
    ) {
        if (trip == null) {
            throw new ApiException(400, "INVALID_REQUEST", "请求字段不完整", false, Map.of(
                    "fields", List.of(Map.of("path", "trip", "message", "请提交要保存的行程"))
            ));
        }
        UserEntity user = auth.requireUserFromHeader(authorization);
        return ok(Map.of("trip", savedTrips.create(user.getId(), trip)));
    }

    @GetMapping("/api/v1/trips")
    public ApiSuccess<Map<String, List<TripSummary>>> list(@RequestHeader(value = "Authorization", required = false) String authorization) {
        UserEntity user = auth.requireUserFromHeader(authorization);
        return ok(Map.of("trips", savedTrips.list(user.getId())));
    }

    @GetMapping("/api/v1/trips/{tripId}")
    public ApiSuccess<Map<String, Trip>> get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tripId
    ) {
        UserEntity user = auth.requireUserFromHeader(authorization);
        return ok(Map.of("trip", savedTrips.get(user.getId(), tripId)));
    }

    @PutMapping("/api/v1/trips/{tripId}")
    public ApiSuccess<Map<String, Trip>> update(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tripId,
            @RequestBody Trip trip
    ) {
        if (trip == null) {
            throw new ApiException(400, "INVALID_REQUEST", "请求字段不完整", false, Map.of(
                    "fields", List.of(Map.of("path", "trip", "message", "请提交要保存的行程"))
            ));
        }
        UserEntity user = auth.requireUserFromHeader(authorization);
        return ok(Map.of("trip", savedTrips.update(user.getId(), tripId, trip)));
    }

    @DeleteMapping("/api/v1/trips/{tripId}")
    public ApiSuccess<Map<String, Boolean>> delete(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tripId
    ) {
        UserEntity user = auth.requireUserFromHeader(authorization);
        savedTrips.delete(user.getId(), tripId);
        return ok(Map.of("deleted", true));
    }

    private <T> ApiSuccess<T> ok(T data) {
        return new ApiSuccess<>(Ids.requestId(), data, List.of());
    }
}
