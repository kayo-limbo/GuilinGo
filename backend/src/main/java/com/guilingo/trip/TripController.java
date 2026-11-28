package com.guilingo.trip;

import com.guilingo.common.ApiException;
import com.guilingo.common.ApiSuccess;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
import com.guilingo.travel.TravelData;
import com.guilingo.catalog.DemoData;
import java.util.ArrayList;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class TripController {
    private final PlanService plans;
    private final EditService edits;
    private final ReplanService replans;
    private final TravelData travel;

    public TripController(PlanService plans, EditService edits, ReplanService replans, TravelData travel) {
        this.plans = plans;
        this.edits = edits;
        this.replans = replans;
        this.travel = travel;
    }

    @PostMapping("/api/v1/trips/plan")
    public ApiSuccess<PlanService.PlanResult> plan(@RequestBody PlanService.PlanRequest request) {
        if (request.getPrompt() == null || request.getPrompt().isBlank()) {
            throw new ApiException(400, "INVALID_REQUEST", "请求字段不完整", false, Map.of(
                    "fields", List.of(Map.of("path", "prompt", "message", "请填写出行需求"))
            ));
        }
        return ok(plans.plan(request));
    }

    @PostMapping("/api/v1/trips/edit")
    public ApiSuccess<TripModels.TripResult> edit(@RequestBody EditService.EditBody request) {
        return ok(edits.edit(request));
    }

    @PostMapping("/api/v1/trips/replan")
    public ApiSuccess<ReplanService.Proposal> replan(@RequestBody ReplanService.ReplanBody request) {
        return ok(replans.replan(request));
    }

    @PostMapping("/api/v1/weather/refresh")
    public ApiSuccess<Map<String, Object>> weather(@RequestBody WeatherRequest request) {
        if (request.region() == null || !TravelData.REGIONS.contains(request.region())) {
            throw TripInput.invalid("region", "请选择桂林城区或阳朔");
        }
        List<String> dates = TripInput.dates(request.fromDate(), request.toDate(), "toDate", 31);
        var session = travel.session();
        long start = System.nanoTime();
        var reports = dates.stream().map(date -> session.weather(request.region(), date)).toList();
        var run = PlanService.weatherRun(reports, (int) ((System.nanoTime() - start) / 1_000_000));
        var warnings = new ArrayList<Issue>();
        if (travel.demo()) {
            warnings.add(demoWarning());
        }
        reports.stream().filter(report -> "unavailable".equals(report.getStatus())).forEach(report ->
                warnings.add(Issue.of("WEATHER_UNKNOWN", report.getDate() + " 暂无天气预报", "pending", List.of())));
        return new ApiSuccess<>(Ids.requestId(), Map.of("weather", reports, "toolRuns", List.of(run)), warnings);
    }

    private <T> ApiSuccess<T> ok(T data) {
        TripModels.TripResult result = null;
        if (data instanceof PlanService.PlanResult plan) {
            result = plan.getResult();
        } else if (data instanceof TripModels.TripResult trip) {
            result = trip;
        } else if (data instanceof ReplanService.Proposal proposal) {
            result = proposal.getCandidate();
        }
        var warnings = new ArrayList<Issue>();
        if (travel.demo() || (result != null && containsDemo(result))) {
            warnings.add(demoWarning());
        }
        if (!travel.demo() && result != null) {
            result.getIssues().stream().filter(issue -> List.of("WEATHER_UNKNOWN", "ROUTE_UNKNOWN", "COST_UNKNOWN")
                    .contains(issue.code())).forEach(warnings::add);
        }
        return new ApiSuccess<>(Ids.requestId(), data, warnings);
    }

    private static boolean containsDemo(TripModels.TripResult result) {
        return result.getPlaces().stream().anyMatch(place -> DemoData.hasDemoSource(place.sources()))
                || result.getTrip().getDays().stream().flatMap(day -> day.getItems().stream()).anyMatch(item ->
                    DemoData.hasDemoSource(item.getSources()) || item.getIncomingLeg() != null
                            && item.getIncomingLeg().getSource() != null && item.getIncomingLeg().getSource().startsWith("演示"));
    }

    private static Issue demoWarning() {
        return Issue.of("DEMO_DATA", "当前结果包含演示数据", "warning", List.of());
    }

    public record WeatherRequest(String region, String fromDate, String toDate) {
    }
}
