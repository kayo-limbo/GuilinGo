package com.guilingo.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.guilingo.catalog.CatalogService;
import com.guilingo.trip.PlanService;
import com.guilingo.trip.TripRules;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "GUILINGO_AGENT_MODE=mock",
        "spring.datasource.url=jdbc:h2:mem:guilingo_agent;MODE=MySQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class AgentIntegrationTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private AgentTools tools;
    @Autowired private CatalogService catalog;
    @Autowired private TripRules rules;
    @Autowired private PlanService plans;

    @Test
    void asksOnlyForMissingDates() throws Exception {
        mvc.perform(post("/api/v1/trips/plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("prompt", "两人从桂林站出发，想去象鼻山。"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.outcome").value("clarification"))
                .andExpect(jsonPath("$.data.questions[*].field", contains("startDate", "endDate")));
    }

    @Test
    void resolvesExplicitOriginBeforeTheModelAsksQuestions() throws Exception {
        DeepSeek model = mock(DeepSeek.class);
        when(model.complete(anyString(), any(), anyList(), any(), anyLong())).thenAnswer(call -> {
            Map<?, ?> input = call.getArgument(1);
            PlanService.Constraints confirmed = (PlanService.Constraints) input.get("confirmed");
            assertEquals("place_guilin_station", confirmed.getOrigin().getPlaceId());
            return mapper.readTree("""
                    {"inferred":{"partySize":2},"visits":[]}
                    """);
        });
        var agent = new AgentPlanner(model, tools, catalog, rules, mapper, "deepseek");
        var request = new PlanService.PlanRequest();
        request.setPrompt("两人从「桂林站」出发，想去象鼻山，出发日期还没决定。");

        assertEquals(List.of("startDate", "endDate"),
                agent.plan(request, plans).getQuestions().stream().map(PlanService.Question::getField).toList());
    }

    @Test
    void keepsModelArrivalClaimsOutOfTheFinalReasons() throws Exception {
        DeepSeek model = mock(DeepSeek.class);
        when(model.complete(anyString(), any(), anyList(), any(), anyLong())).thenAnswer(call -> {
            BiFunction<String, JsonNode, Object> invoke = call.getArgument(3);
            invoke.apply("searchPlaces", mapper.createObjectNode());
            invoke.apply("searchCulture", mapper.createObjectNode().put("theme", "history"));
            return mapper.readTree("""
                    {"inferred":{"startDate":"2026-12-05","endDate":"2026-12-06","partySize":2},
                     "visits":[
                       {"date":"2026-12-05","placeId":"place_jingjiang","cultureId":"culture_jingjiang"},
                       {"date":"2026-12-06","placeId":"place_west_street","cultureId":"culture_jingjiang",
                        "reason":"从靖江王城乘公交前往约需3小时，中午前后到达。"}
                     ]}
                    """);
        });
        var agent = new AgentPlanner(model, tools, catalog, rules, mapper, "deepseek");
        var request = new PlanService.PlanRequest();
        request.setPrompt("两人从桂林站出发，想去靖江王城和阳朔西街。");
        var result = agent.plan(request, plans).getResult();

        assertTrue(result.getTrip().getDays().get(0).getItems().get(0).getReason().contains("靖江王城与明代藩王"));
        var westStreet = result.getTrip().getDays().get(1).getItems().get(0);
        assertEquals("2026-12-06T09:00:00+08:00", westStreet.getStartsAt());
        assertNull(westStreet.getIncomingLeg());
        assertEquals("安排游览阳朔西街，体验美食、街区。当天出发点和到访前路线待确认。", westStreet.getReason());
    }

    @Test
    void plansNamedVisitsAndProposesLocalRainReplacement() throws Exception {
        String prompt = "2026-12-05 从桂林站出发，两人玩两天，游览象鼻山和阳朔西街，预算800元。";
        byte[] response = mvc.perform(post("/api/v1/trips/plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("prompt", prompt, "constraints", Map.of("partySize", 3)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0].code").value("DEMO_DATA"))
                .andExpect(jsonPath("$.data.result.trip.partySize").value(3))
                .andExpect(jsonPath("$.data.result.trip.budget.limitFen").value(80000))
                .andExpect(jsonPath("$.data.result.trip.days[0].items[0].placeId").value("place_elephant_hill"))
                .andExpect(jsonPath("$.data.result.trip.days[1].items[0].placeId").value("place_west_street"))
                .andExpect(jsonPath("$.data.result.toolRuns[*].tool", contains("searchPlaces", "getWeather", "getRoute", "validateTrip")))
                .andReturn().getResponse().getContentAsByteArray();
        JsonNode trip = mapper.readTree(response).path("data").path("result").path("trip");
        ObjectNode first = (ObjectNode) trip.path("days").path(0).path("items").path(0);
        first.put("locked", true);
        Map<String, Object> event = Map.of("type", "weather_changed", "date", "2026-12-06", "region", "yangshuo");
        byte[] proposalResponse = mvc.perform(post("/api/v1/trips/replan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("trip", trip, "baseVersion", 1, "event", event))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[0].code").value("DEMO_DATA"))
                .andExpect(jsonPath("$.data.baseVersion").value(1))
                .andExpect(jsonPath("$.data.candidate.trip.version").value(2))
                .andExpect(jsonPath("$.data.changes[*].kind", contains("kept", "replaced")))
                .andExpect(jsonPath("$.data.candidate.trip.days[1].items[0].placeId").value("place_xu_beihong_residence"))
                .andReturn().getResponse().getContentAsByteArray();
        JsonNode candidate = mapper.readTree(proposalResponse).path("data").path("candidate").path("trip");
        assertEquals(first, candidate.path("days").path(0).path("items").path(0));

        ((ObjectNode) trip.path("days").path(1).path("items").path(0)).put("locked", true);
        mvc.perform(post("/api/v1/trips/replan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("trip", trip, "baseVersion", 1, "event", event))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.candidate.trip.days[1].items[0].placeId").value("place_west_street"))
                .andExpect(jsonPath("$.data.candidate.issues[?(@.code == 'WEATHER_IMPACT')]").isNotEmpty());
    }

    @Test
    void editRecomputesAnInsertedLegAndKeepsTheOriginalVersionOnFailure() throws Exception {
        JsonNode trip = sampleTrip();
        String westStreet = trip.path("days").path(1).path("items").path(0).path("id").asText();
        Map<String, String> operation = Map.of("type", "move", "itemId", westStreet, "targetDate", "2026-12-05");
        mvc.perform(post("/api/v1/trips/edit").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("trip", trip, "baseVersion", 1, "operation", operation))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.trip.version").value(2))
                .andExpect(jsonPath("$.data.trip.days[0].items[1].placeId").value("place_west_street"))
                .andExpect(jsonPath("$.data.trip.days[0].items[1].incomingLeg.status").value("available"))
                .andExpect(jsonPath("$.data.trip.days[1].items").isEmpty());

        mvc.perform(post("/api/v1/trips/edit").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("trip", trip, "baseVersion", 2, "operation", operation))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("STALE_TRIP_VERSION"));
    }

    @Test
    void budgetProposalPreservesTheSnapshotAndOnlyRemovesAnUnprotectedActivity() throws Exception {
        JsonNode trip = sampleTrip();
        ((ObjectNode) trip.path("days").path(1).path("items").path(0)).put("locked", true);
        Map<String, Object> event = Map.of("type", "budget_changed", "remainingLimitFen", 0);
        mvc.perform(post("/api/v1/trips/replan").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("trip", trip, "baseVersion", 1, "event", event))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.candidate.trip.version").value(2))
                .andExpect(jsonPath("$.data.candidate.trip.days[0].items").isEmpty())
                .andExpect(jsonPath("$.data.candidate.trip.days[1].items[0].locked").value(true))
                .andExpect(jsonPath("$.data.changes[*].kind", contains("removed", "kept")));
    }

    private JsonNode sampleTrip() throws Exception {
        byte[] response = mvc.perform(post("/api/v1/trips/plan").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("prompt",
                                "2026-12-05 从桂林站出发，两人玩两天，游览象鼻山和阳朔西街，预算800元。"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return mapper.readTree(response).path("data").path("result").path("trip");
    }

    @Test
    void returnsBudgetConflictInsteadOfAnOverBudgetPlan() throws Exception {
        mvc.perform(post("/api/v1/trips/plan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("prompt",
                                "2026-12-05 从桂林站出发，两人玩一天，去象鼻山，预算1元。"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("TRIP_CONFLICT"))
                .andExpect(jsonPath("$.error.details.issues[0].code").value("OVER_BUDGET"));
    }
}
