package com.guilingo;

import com.guilingo.auth.AuthService;
import com.guilingo.catalog.CatalogService;
import com.guilingo.catalog.CultureView;
import com.guilingo.catalog.LocationView;
import com.guilingo.catalog.PlaceView;
import com.guilingo.common.ApiException;
import com.guilingo.trip.PlanService;
import com.guilingo.trip.SavedTripService;
import com.guilingo.trip.TripModels.Origin;
import com.guilingo.trip.TripModels.Preferences;
import com.guilingo.trip.TripModels.Trip;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class BackendTest {
    @Autowired
    private PlanService plans;
    @Autowired
    private AuthService auth;
    @Autowired
    private CatalogService catalog;
    @Autowired
    private SavedTripService savedTrips;

    @Test
    void sampleTripUsesCatalogFromDatabase() {
        PlanService.PlanRequest request = new PlanService.PlanRequest();
        request.setPrompt("两个人在桂林玩两天");
        PlanService.Constraints constraints = new PlanService.Constraints();
        constraints.setStartDate("2026-12-05");
        constraints.setEndDate("2026-12-06");
        constraints.setPartySize(2);
        Origin origin = new Origin();
        origin.setPlaceId("place_guilin_station");
        origin.setName("桂林站");
        origin.setLocation(new LocationView(110.2894, 25.3298));
        constraints.setOrigin(origin);
        Preferences preferences = new Preferences();
        preferences.setInterests(java.util.List.of("山水", "历史文化"));
        preferences.setTransportMode("transit");
        preferences.setPace("relaxed");
        constraints.setPreferences(preferences);
        PlanService.BudgetInput budget = new PlanService.BudgetInput();
        budget.setLimitFen(80000);
        budget.setIncludedCategories(java.util.List.of("admission", "local_transport", "food", "experience"));
        constraints.setBudget(budget);
        request.setConstraints(constraints);

        PlanService.PlanResult result = plans.plan(request);
        assertEquals("planned", result.getOutcome());
        assertEquals("trip_demo_01", result.getResult().getTrip().getId());
        assertEquals(12800, result.getResult().getTrip().getBudget().getKnownTotalFen());
        assertTrue(result.getResult().getTrip().getBudget().isHasUnknownCosts());
        assertTrue(result.getResult().getTrip().getDays().get(0).getItems().get(1).isLocked());
    }

    @Test
    void registerAndRejectDuplicateUsername() {
        AuthService.AuthSession session = auth.register("Siqi", "secret-pass");
        assertEquals("siqi", session.user().username());
        com.guilingo.common.ApiException duplicate = assertThrows(com.guilingo.common.ApiException.class, () -> auth.register("siqi", "another-pass"));
        assertEquals(409, duplicate.status());
        assertEquals("siqi", auth.me(session.token()).username());
    }

    @Test
    void accountPlaceCultureAndSavedTripCanBeChanged() {
        AuthService.AuthSession session = auth.register("crud_user", "secret-pass");
        assertThrows(ApiException.class, () -> auth.requireUserFromHeader(null));

        PlaceView created = catalog.createPlace(new CatalogService.PlaceInput(
                "测试巷",
                "guilin_urban",
                new CatalogService.LocationInput(110.30, 25.27),
                List.of("历史文化"),
                "outdoor",
                45,
                0,
                List.of()
        ));
        PlaceView renamed = catalog.updatePlace(created.id(), new CatalogService.PlaceInput(
                "测试巷二",
                "guilin_urban",
                new CatalogService.LocationInput(110.30, 25.27),
                List.of("历史文化"),
                "outdoor",
                45,
                0,
                List.of()
        ));
        assertEquals("测试巷二", renamed.name());
        assertEquals("测试巷二", catalog.findPlace(created.id()).orElseThrow().name());

        CultureView entry = catalog.createCulture(new CatalogService.CultureInput(
                "history",
                "测试条目",
                "简介",
                "故事",
                "建议",
                List.of(created.id()),
                "2026-11-27",
                List.of()
        ));
        ApiException inUse = assertThrows(ApiException.class, () -> catalog.deletePlace(created.id()));
        assertEquals(409, inUse.status());
        assertEquals("PLACE_IN_USE", inUse.code());
        catalog.deleteCulture(entry.id());
        catalog.deletePlace(created.id());
        assertTrue(catalog.findPlace(created.id()).isEmpty());

        Trip trip = new Trip();
        trip.setId("trip_saved_01");
        trip.setVersion(1);
        trip.setStartDate("2026-12-05");
        trip.setEndDate("2026-12-06");
        trip.setPartySize(2);
        trip.setDays(new ArrayList<>());
        Origin origin = new Origin();
        origin.setPlaceId("place_guilin_station");
        origin.setName("桂林站");
        origin.setLocation(new LocationView(110.2894, 25.3298));
        trip.setOrigin(origin);
        savedTrips.create(session.user().id(), trip);
        assertEquals(1, savedTrips.list(session.user().id()).size());

        Trip loaded = savedTrips.get(session.user().id(), "trip_saved_01");
        loaded.setPartySize(3);
        Trip updated = savedTrips.update(session.user().id(), "trip_saved_01", loaded);
        assertEquals(2, updated.getVersion());
        assertEquals(3, updated.getPartySize());
        ApiException stale = assertThrows(ApiException.class, () -> savedTrips.update(session.user().id(), "trip_saved_01", trip));
        assertEquals("STALE_TRIP_VERSION", stale.code());

        auth.changePassword(session.token(), "secret-pass", "new-secret");
        assertThrows(ApiException.class, () -> auth.login("crud_user", "secret-pass"));
        auth.login("crud_user", "new-secret");
        auth.deleteAccount(session.token(), "new-secret");
        assertThrows(ApiException.class, () -> auth.me(session.token()));
        ApiException missing = assertThrows(ApiException.class, () -> savedTrips.get(session.user().id(), "trip_saved_01"));
        assertEquals("TRIP_NOT_FOUND", missing.code());
    }
}
