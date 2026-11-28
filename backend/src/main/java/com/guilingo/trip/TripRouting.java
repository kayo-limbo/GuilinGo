package com.guilingo.trip;

import com.guilingo.catalog.LocationView;
import com.guilingo.catalog.PlaceView;
import com.guilingo.common.Ids;
import com.guilingo.travel.TravelData;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.HashMap;

import static com.guilingo.trip.TripModels.*;

@Component
class TripRouting {
    private final PlaceLookup places;
    private final TripRules rules;
    private final TravelData data;

    TripRouting(PlaceLookup places, TripRules rules, TravelData data) {
        this.places = places;
        this.rules = rules;
        this.data = data;
    }

    ToolRun reconnect(Trip before, Trip next, boolean reschedule) {
        long started = System.nanoTime();
        var oldConnections = new HashMap<String, Connection>();
        before.getDays().forEach(day -> connections(day, (item, edge) -> oldConnections.put(item.getId(), edge)));
        var session = data.session();
        boolean updated = false;
        boolean incomplete = false;
        for (TripDay day : next.getDays()) {
            var newConnections = new HashMap<String, Connection>();
            connections(day, (item, edge) -> newConnections.put(item.getId(), edge));
            boolean dayChanged = false;
            TripItem previous = null;
            for (TripItem item : day.getItems()) {
                Connection edge = newConnections.get(item.getId());
                if (!edge.equals(oldConnections.get(item.getId()))) {
                    LocationView from = edge.previousPlace() == null
                            ? (day.getDate().equals(next.getStartDate()) ? next.getOrigin().getLocation() : null)
                            : location(edge.previousPlace());
                    var quote = from == null ? null : session.route(from, location(item.getPlaceId()),
                            next.getPreferences().getTransportMode());
                    TravelData.applyRoute(item, quote, next.getPartySize());
                    updated = true;
                    dayChanged = true;
                    incomplete |= quote == null || "unavailable".equals(quote.leg().getStatus())
                            || TravelData.missingGeometry(quote.leg());
                }
                if (reschedule && dayChanged && previous != null && !rules.isProtected(item)) {
                    String earliest = Ids.plusMinutes(previous.getStartsAt(), previous.getStayMinutes() + minutes(item.getIncomingLeg()));
                    if (OffsetDateTime.parse(item.getStartsAt()).isBefore(OffsetDateTime.parse(earliest))) {
                        item.setStartsAt(earliest);
                    }
                }
                previous = item;
            }
        }
        var run = new ToolRun();
        run.setTool("getRoute");
        run.setStatus(!updated ? "skipped" : incomplete ? "partial" : "success");
        run.setMessage(updated ? "已重算受影响的交通路段" : "没有需要重算的交通路段");
        run.setDurationMs((int) ((System.nanoTime() - started) / 1_000_000));
        return run;
    }

    private static void connections(TripDay day, java.util.function.BiConsumer<TripItem, Connection> action) {
        TripItem previous = null;
        for (TripItem item : day.getItems()) {
            action.accept(item, new Connection(day.getDate(), previous == null ? null : previous.getId(),
                    previous == null ? null : previous.getPlaceId(), item.getPlaceId()));
            previous = item;
        }
    }

    private LocationView location(String placeId) {
        return places.findPlace(placeId).map(PlaceView::location).orElse(null);
    }

    private static int minutes(RouteLeg leg) {
        return leg == null || leg.getDurationMinutes() == null ? 0 : leg.getDurationMinutes();
    }

    private record Connection(String date, String previousId, String previousPlace, String place) {}
}
