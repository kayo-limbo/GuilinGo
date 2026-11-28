package com.guilingo.trip;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.guilingo.agent.AgentPlanner;
import com.guilingo.catalog.LocationView;
import com.guilingo.catalog.PlaceView;
import com.guilingo.common.ApiException;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import lombok.Data;
import com.guilingo.travel.TravelData;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.guilingo.trip.TripModels.*;

@Service
public class PlanService {
    private static final List<String> DEFAULT_CATEGORIES = List.of("admission", "local_transport", "food", "experience");
    private final PlaceLookup places;
    private final TripRules rules;
    private final TravelData travel;
    private final AgentPlanner agent;

    public PlanService(PlaceLookup places, TripRules rules, AgentPlanner agent, TravelData travel) {
        this.places = places;
        this.rules = rules;
        this.travel = travel;
        this.agent = agent;
    }

    public PlanResult plan(PlanRequest request) {
        if (agent.enabled()) {
            return agent.plan(request, this);
        }
        Constraints constraints = request.getConstraints();
        List<Question> questions = new ArrayList<>();
        if (constraints == null || constraints.getStartDate() == null) {
            questions.add(new Question("startDate", "请确认出发日期"));
        }
        if (constraints == null || constraints.getEndDate() == null) {
            questions.add(new Question("endDate", "请确认结束日期"));
        }
        if (constraints == null || constraints.getPartySize() == null) {
            questions.add(new Question("partySize", "请确认出行人数"));
        }
        if (constraints == null || constraints.getOrigin() == null) {
            questions.add(new Question("origin", "请在地图或列表中选择出发点"));
        }
        if (!questions.isEmpty()) {
            PlanResult result = new PlanResult();
            result.setOutcome("clarification");
            result.setQuestions(questions);
            return result;
        }
        String startDate = constraints.getStartDate();
        String endDate = constraints.getEndDate();
        int partySize = constraints.getPartySize();
        Origin origin = constraints.getOrigin();
        List<String> dates = TripInput.dates(startDate, endDate, "constraints.endDate", 14);
        if (partySize < 1 || partySize > 100) {
            throw TripInput.invalid("constraints.partySize", "出行人数须为 1 到 100");
        }
        if (origin.getPlaceId() == null && origin.getLocation() == null) {
            throw TripInput.invalid("constraints.origin", "请提供可定位的出发点");
        }
        if (origin.getPlaceId() != null && places.findPlace(origin.getPlaceId()).isEmpty()) {
            throw new ApiException(404, "PLACE_NOT_FOUND", "出发点不在地点目录中", false, Map.of("placeId", origin.getPlaceId()));
        }
        if (!mock()) {
            throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "请在服务端启用行程规划模型", true, Map.of("tool", "deepseek"));
        }
        boolean sample = "2026-12-05".equals(startDate) && "2026-12-06".equals(endDate) && partySize == 2 && "place_guilin_station".equals(origin.getPlaceId());
        Trip trip = newTrip(constraints, sample);
        List<String> ids = sample ? List.of("item_demo_01", "item_demo_02", "item_demo_03") : List.of(Ids.id("item"), Ids.id("item"), Ids.id("item"));
        trip.getDays().get(0).getItems().add(elephant(ids.get(0), dates.get(0), partySize, sample));
        trip.getDays().get(0).getItems().add(jingjiang(ids.get(1), dates.get(0), partySize, sample));
        if (dates.size() > 1) {
            trip.getDays().get(1).getItems().add(westStreet(ids.get(2), dates.get(1)));
        }
        rules.recomputeBudget(trip);
        PlanResult result = new PlanResult();
        result.setOutcome("planned");
        result.setResult(toResult(trip, planRuns(dates.size() > 1)));
        return result;
    }

    public Trip newTrip(Constraints constraints, boolean sample) {
        String startDate = constraints.getStartDate();
        String endDate = constraints.getEndDate();
        Origin origin = constraints.getOrigin();
        PlaceView catalogOrigin = origin.getPlaceId() == null ? null : places.findPlace(origin.getPlaceId()).orElse(null);
        Trip trip = new Trip();
        trip.setId(sample ? "trip_demo_01" : Ids.id("trip"));
        trip.setVersion(1);
        trip.setStartDate(startDate);
        trip.setEndDate(endDate);
        trip.setPartySize(constraints.getPartySize());
        if (catalogOrigin != null) {
            Origin resolved = new Origin();
            resolved.setPlaceId(catalogOrigin.id());
            resolved.setName(catalogOrigin.name());
            resolved.setLocation(catalogOrigin.location());
            trip.setOrigin(resolved);
        } else {
            trip.setOrigin(origin);
        }
        Preferences preferences = new Preferences();
        Preferences inputPreferences = constraints.getPreferences();
        preferences.setInterests(inputPreferences != null && inputPreferences.getInterests() != null ? inputPreferences.getInterests() : List.of("山水", "历史文化"));
        preferences.setTransportMode(inputPreferences != null && inputPreferences.getTransportMode() != null ? inputPreferences.getTransportMode() : "transit");
        preferences.setPace(inputPreferences != null && inputPreferences.getPace() != null ? inputPreferences.getPace() : "relaxed");
        if (inputPreferences != null) {
            preferences.setMaxWalkingMetersPerDay(inputPreferences.getMaxWalkingMetersPerDay());
        }
        trip.setPreferences(preferences);
        Budget budget = new Budget();
        budget.setLimitFen(constraints.getBudget() == null ? null : constraints.getBudget().getLimitFen());
        budget.setIncludedCategories(constraints.getBudget() != null && constraints.getBudget().getIncludedCategories() != null
                ? constraints.getBudget().getIncludedCategories() : new ArrayList<>(DEFAULT_CATEGORIES));
        trip.setBudget(budget);
        trip.setUpdatedAt(Ids.MOCK_TIME);
        Ids.eachDate(startDate, endDate).forEach(date -> {
            TripDay day = new TripDay();
            day.setDate(date);
            trip.getDays().add(day);
        });
        return trip;
    }

    public TripResult toResult(Trip trip) {
        return toResult(trip, List.of(validationRun(trip)));
    }

    public TripResult toResult(Trip trip, List<ToolRun> toolRuns) {
        TripResult result = new TripResult();
        result.setTrip(trip);
        result.setPlaces(rules.placesForTrip(trip));
        result.setIssues(rules.collectIssues(trip));
        long weatherStarted = System.nanoTime();
        List<WeatherReport> weather = weatherFor(trip);
        result.setWeather(weather);
        var runs = new ArrayList<>(toolRuns);
        if (runs.stream().noneMatch(run -> "getWeather".equals(run.getTool()))) {
            runs.add(weatherRun(weather, (int) ((System.nanoTime() - weatherStarted) / 1_000_000)));
        }
        result.setToolRuns(runs);
        if (!mock()) {
            weather.stream().filter(report -> "unavailable".equals(report.getStatus())).forEach(report ->
                    result.getIssues().add(Issue.of("WEATHER_UNKNOWN", report.getDate() + " 暂无该区域天气预报", "pending", List.of())));
        }
        return result;
    }

    public TripItem blankItem(PlaceView place, String id, String startsAt, int partySize) {
        TripItem item = new TripItem();
        item.setId(id);
        item.setPlaceId(place.id());
        item.setStartsAt(startsAt);
        item.setStayMinutes(place.suggestedStayMinutes());
        item.setIncomingLeg(unknownLeg("transit"));
        item.setCosts(costsFor(place, partySize));
        Opening opening = new Opening();
        opening.setStatus("unknown");
        item.setOpening(opening);
        item.setStatus("planned");
        item.setReason("已加入" + place.name() + "，开放状态待确认。");
        item.setCultureTags(new ArrayList<>(place.tags()));
        item.setSources(new ArrayList<>(place.sources()));
        return item;
    }

    public RouteLeg unknownLeg(String mode) {
        RouteLeg leg = new RouteLeg();
        leg.setMode(mode);
        leg.setPath(new ArrayList<>());
        leg.setStatus("unavailable");
        return leg;
    }

    public boolean mock() {
        return travel.demo();
    }

    private List<Cost> costsFor(PlaceView place, int partySize) {
        Cost admission = new Cost();
        admission.setCategory("admission");
        Integer perPerson = place.estimatedFeePerPersonFen();
        admission.setAmountFen(perPerson == null || (long) perPerson * partySize > Integer.MAX_VALUE
                ? null : perPerson * partySize);
        Cost transport = new Cost();
        transport.setCategory("local_transport");
        return List.of(admission, transport);
    }

    private TripItem elephant(String id, String date, int partySize, boolean sample) {
        TripItem item = new TripItem();
        item.setId(id);
        item.setPlaceId("place_elephant_hill");
        item.setStartsAt(Ids.atTime(date, "09:00:00"));
        item.setStayMinutes(90);
        RouteLeg leg = new RouteLeg();
        leg.setMode("transit");
        leg.setDurationMinutes(25);
        leg.setDistanceMeters(6200);
        leg.setWalkingDistanceMeters(800);
        leg.setPath(List.of(new LocationView(110.2894, 25.3298), new LocationView(110.2968, 25.2465)));
        leg.setStatus("available");
        leg.setSource("演示路线");
        leg.setFetchedAt(Ids.MOCK_TIME);
        item.setIncomingLeg(leg);
        item.setCosts(List.of(cost("local_transport", scale(600, partySize, sample)), cost("admission", scale(11000, partySize, sample)), cost("food", null)));
        Opening opening = new Opening();
        opening.setStatus("open");
        opening.setSource("景区公示");
        opening.setFetchedAt(Ids.MOCK_TIME);
        item.setOpening(opening);
        item.setStatus("planned");
        item.setReason("从出发点出发，先看临江的喀斯特地标，节奏留有空隙。");
        item.setCultureTags(List.of("山水"));
        item.setSources(places.findPlace("place_elephant_hill").map(PlaceView::sources).orElse(List.of()));
        return item;
    }

    private TripItem jingjiang(String id, String date, int partySize, boolean sample) {
        TripItem item = new TripItem();
        item.setId(id);
        item.setPlaceId("place_jingjiang");
        item.setStartsAt(Ids.atTime(date, "11:30:00"));
        item.setStayMinutes(120);
        RouteLeg leg = new RouteLeg();
        leg.setMode("transit");
        leg.setDurationMinutes(30);
        leg.setDistanceMeters(4500);
        leg.setWalkingDistanceMeters(600);
        leg.setPath(List.of(new LocationView(110.2968, 25.2465), new LocationView(110.2975, 25.2834)));
        leg.setStatus("available");
        leg.setSource("演示路线");
        leg.setFetchedAt(Ids.MOCK_TIME);
        item.setIncomingLeg(leg);
        item.setCosts(List.of(cost("local_transport", scale(400, partySize, sample)), cost("admission", scale(800, partySize, sample))));
        Opening opening = new Opening();
        opening.setStatus("unknown");
        item.setOpening(opening);
        item.setStatus("planned");
        item.setLocked(true);
        item.setReason("同日衔接王城，补上历史文化主题。样例中该项为锁定项。");
        item.setCultureTags(List.of("历史文化"));
        item.setSources(places.findPlace("place_jingjiang").map(PlaceView::sources).orElse(List.of()));
        return item;
    }

    private TripItem westStreet(String id, String date) {
        TripItem item = new TripItem();
        item.setId(id);
        item.setPlaceId("place_west_street");
        item.setStartsAt(Ids.atTime(date, "10:00:00"));
        item.setStayMinutes(150);
        item.setCosts(List.of(cost("food", null)));
        Opening opening = new Opening();
        opening.setStatus("open");
        opening.setSource("街区公开信息");
        opening.setFetchedAt(Ids.MOCK_TIME);
        item.setOpening(opening);
        item.setStatus("planned");
        item.setReason("第二天转到阳朔，具体出发点还未确认。");
        item.setCultureTags(List.of("美食"));
        item.setSources(places.findPlace("place_west_street").map(PlaceView::sources).orElse(List.of()));
        return item;
    }

    private Cost cost(String category, Integer amount) {
        Cost cost = new Cost();
        cost.setCategory(category);
        cost.setAmountFen(amount);
        return cost;
    }

    private int scale(int amount, int partySize, boolean sample) {
        return sample ? amount : Math.round(amount * partySize / 2.0f);
    }

    private List<ToolRun> planRuns(boolean secondDay) {
        ToolRun placesRun = run("searchPlaces", "success", "已从本地目录筛选桂林城区和阳朔地点", 12);
        ToolRun weather = run("getWeather", "success", "已查询演示天气", 8);
        ToolRun route = run("getRoute", secondDay ? "partial" : "success", secondDay ? "首日路线已生成，次日出发点未确认" : "首日路线已生成", 15);
        ToolRun validate = run("validateTrip", "success", "已完成约束校验", 6);
        return List.of(placesRun, weather, route, validate);
    }

    ToolRun validationRun(Trip trip) {
        boolean blocking = rules.collectIssues(trip).stream().anyMatch(issue -> "blocking".equals(issue.severity()));
        return run("validateTrip", blocking ? "partial" : "success", blocking ? "校验发现阻塞问题" : "已完成约束校验", 1);
    }

    private ToolRun run(String tool, String status, String message, int duration) {
        ToolRun toolRun = new ToolRun();
        toolRun.setTool(tool);
        toolRun.setStatus(status);
        toolRun.setMessage(message);
        toolRun.setDurationMs(duration);
        return toolRun;
    }

    private List<WeatherReport> weatherFor(Trip trip) {
        var session = travel.session();
        List<WeatherReport> reports = new ArrayList<>();
        for (TripDay day : trip.getDays()) {
            var regions = new java.util.LinkedHashSet<String>();
            for (TripItem item : day.getItems()) {
                places.findPlace(item.getPlaceId()).ifPresent(place -> regions.add(place.region()));
            }
            if (regions.isEmpty()) {
                regions.add("guilin_urban");
            }
            regions.forEach(region -> reports.add(session.weather(region, day.getDate())));
        }
        return reports;
    }

    static ToolRun weatherRun(List<WeatherReport> reports, int durationMs) {
        var run = new ToolRun();
        run.setTool("getWeather");
        long available = reports.stream().filter(report -> "available".equals(report.getStatus())).count();
        run.setStatus(available == 0 ? "failed" : available < reports.size() ? "partial" : "success");
        run.setMessage(available == reports.size() ? "已查询天气预报" : "部分或全部日期暂无天气预报");
        run.setDurationMs(durationMs);
        return run;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PlanRequest {
        private String prompt;
        private Constraints constraints;
    }

    @Data
    public static class Constraints {
        private String startDate;
        private String endDate;
        private Integer partySize;
        private Origin origin;
        private Preferences preferences;
        private BudgetInput budget;
    }

    @Data
    public static class BudgetInput {
        private Integer limitFen;
        private List<String> includedCategories;
    }

    @Data
    public static class Question {
        private final String field;
        private final String message;
    }

    @Data
    public static class PlanResult {
        private String outcome;
        private TripResult result;
        private List<Question> questions;
    }
}
