package com.guilingo.trip;

import com.guilingo.common.ApiException;
import com.guilingo.common.ApiSuccess;
import com.guilingo.common.Ids;
import com.guilingo.common.Issue;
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
    private final TripRules rules;

    public TripController(PlanService plans, EditService edits, ReplanService replans, TripRules rules) {
        this.plans = plans;
        this.edits = edits;
        this.replans = replans;
        this.rules = rules;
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
        if (request.toDate().compareTo(request.fromDate()) < 0) {
            throw new ApiException(400, "INVALID_REQUEST", "结束日期不能早于开始日期", false, Map.of(
                    "fields", List.of(Map.of("path", "toDate", "message", "结束日期不能早于开始日期"))
            ));
        }
        if (!plans.mock()) {
            throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "暂时无法获取天气预报", true, Map.of("tool", "getWeather"));
        }
        List<TripModels.WeatherReport> weather = Ids.eachDate(request.fromDate(), request.toDate()).stream()
                .map(date -> rules.mockWeather(request.region(), date))
                .toList();
        TripModels.ToolRun toolRun = new TripModels.ToolRun();
        toolRun.setTool("getWeather");
        toolRun.setStatus("success");
        toolRun.setMessage("已查询" + ("yangshuo".equals(request.region()) ? "阳朔" : "桂林城区") + "演示天气");
        toolRun.setDurationMs(8);
        return ok(Map.of("weather", weather, "toolRuns", List.of(toolRun)));
    }

    private <T> ApiSuccess<T> ok(T data) {
        List<Issue> warnings = plans.mock()
                ? List.of(Issue.of("DEMO_DATA", "当前为演示数据", "warning", List.of()))
                : List.of();
        return new ApiSuccess<>(Ids.requestId(), data, warnings);
    }

    public record WeatherRequest(String region, String fromDate, String toDate) {
    }
}
