package com.guilingo.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guilingo.catalog.PlaceView;
import com.guilingo.trip.PlanService.Constraints;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

class MockPlanner {
    private static final Pattern DATE = Pattern.compile("(?<![0-9])([0-9]{4})[-年]([0-9]{1,2})[-月]([0-9]{1,2})日?(?![0-9])");
    private static final Pattern PEOPLE = Pattern.compile("([0-9]+|[一二两三四五六七八九十])\\s*(?:个?人|位)");
    private static final Pattern DAYS = Pattern.compile("([0-9]+|[一二两三四五六七八九十])\\s*(?:日游|天)");
    private static final Pattern BUDGET = Pattern.compile("预算(?:总共|控制在|不超过|为|约|在|[：:])?\\s*([0-9]{1,7})\\s*(?:元|块)");
    private final ObjectMapper mapper;

    MockPlanner(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    JsonNode propose(String prompt, Constraints confirmed, AgentTools.Session session) {
        var output = mapper.createObjectNode();
        var inferred = output.putObject("inferred");
        var dates = DATE.matcher(prompt);
        if (dates.find()) {
            inferred.put("startDate", date(dates));
            if (dates.find()) {
                inferred.put("endDate", date(dates));
            }
        }
        String start = confirmed.getStartDate() == null ? inferred.path("startDate").asText(null) : confirmed.getStartDate();
        if (start != null && !inferred.hasNonNull("endDate")) {
            int duration = number(DAYS, prompt);
            if (duration >= 1 && duration <= 14) {
                try {
                    inferred.put("endDate", LocalDate.parse(start).plusDays(duration - 1).toString());
                } catch (java.time.DateTimeException ignored) {
                    // The planner validates explicit dates before using them.
                }
            }
        }
        int people = number(PEOPLE, prompt);
        if (people > 0) {
            inferred.put("partySize", people);
        }
        var budget = BUDGET.matcher(prompt);
        if (budget.find()) {
            inferred.put("limitFen", Integer.parseInt(budget.group(1)) * 100);
        }
        var preferences = inferred.putObject("preferences");
        if (prompt.contains("自驾")) {
            preferences.put("transportMode", "driving");
        } else if (prompt.contains("全程步行") || prompt.contains("只步行")) {
            preferences.put("transportMode", "walking");
        } else if (prompt.contains("公交") || prompt.contains("公共交通")) {
            preferences.put("transportMode", "transit");
        }
        if (prompt.contains("慢慢") || prompt.contains("轻松") || prompt.contains("悠闲")) {
            preferences.put("pace", "relaxed");
        } else if (prompt.contains("紧凑")) {
            preferences.put("pace", "packed");
        }
        var interests = preferences.putArray("interests");
        List.of("山水", "历史文化", "美食", "非遗").stream().filter(prompt::contains).forEach(interests::add);
        if (interests.isEmpty()) {
            preferences.remove("interests");
        }

        String requestedRegion = prompt.contains("阳朔") && !prompt.contains("桂林城区") ? "yangshuo" : null;
        var catalog = session.search(null, null);

        var visits = output.putArray("visits");
        String end = confirmed.getEndDate() == null ? inferred.path("endDate").asText(null) : confirmed.getEndDate();
        if (start == null || end == null) {
            return output;
        }
        var origin = confirmed.getOrigin();
        String originId = origin == null ? null : origin.getPlaceId();
        String home = catalog.stream().filter(place -> place.id().equals(originId)).map(PlaceView::region)
                .findFirst().orElse("guilin_urban");
        List<String> desired = confirmed.getPreferences() != null && confirmed.getPreferences().getInterests() != null
                && !confirmed.getPreferences().getInterests().isEmpty() ? confirmed.getPreferences().getInterests()
                : List.of("山水", "历史文化");
        var candidates = catalog.stream()
                .filter(place -> place.suggestedStayMinutes() > 0 && !place.id().equals(originId))
                .filter(place -> prompt.contains(place.name()) || requestedRegion == null || requestedRegion.equals(place.region()))
                .sorted(Comparator.comparingInt((PlaceView place) -> {
                    if (prompt.contains(place.name())) {
                        return -1000 + Math.min(990, prompt.indexOf(place.name()));
                    }
                    int match = (int) place.tags().stream().filter(tag -> desired.contains(tag) || prompt.contains(tag)).count();
                    return -10 * match + (home.equals(place.region()) ? 0 : 3);
                })).toList();
        boolean mentionsPlaces = candidates.stream().anyMatch(place -> prompt.contains(place.name()));
        if (mentionsPlaces) {
            candidates = candidates.stream().filter(place -> prompt.contains(place.name())).toList();
        }
        LocalDate day;
        LocalDate last;
        try {
            day = LocalDate.parse(start);
            last = LocalDate.parse(end);
        } catch (java.time.DateTimeException error) {
            return output;
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(day, last) + 1;
        if (days < 1 || days > 14) {
            return output;
        }
        int perDay = days == 1 || !mentionsPlaces ? 2 : Math.max(1, (int) Math.ceil(candidates.size() / (double) days));
        int max = Math.min(candidates.size(), (int) days * perDay);
        for (int i = 0; i < max; i++) {
            PlaceView place = candidates.get(i);
            var visit = visits.addObject();
            visit.put("date", day.plusDays(i / perDay).toString());
            visit.put("placeId", place.id());

        }
        return output;
    }

    private static String date(java.util.regex.Matcher match) {
        try {
            return LocalDate.of(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                    Integer.parseInt(match.group(3))).toString();
        } catch (java.time.DateTimeException error) {
            return null;
        }
    }

    private static int number(Pattern pattern, String prompt) {
        var match = pattern.matcher(prompt);
        if (!match.find()) {
            return 0;
        }
        String value = match.group(1);
        if (value.length() == 1 && !Character.isDigit(value.charAt(0))) {
            return switch (value) {
                case "两" -> 2;
                default -> "一二三四五六七八九十".indexOf(value) + 1;
            };
        }
        if (value.length() > 5) {
            return 0;
        }
        return Integer.parseInt(value);
    }
}
