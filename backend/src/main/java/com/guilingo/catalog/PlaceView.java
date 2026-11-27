package com.guilingo.catalog;

import java.util.List;

public record PlaceView(
        String id,
        String name,
        String region,
        LocationView location,
        List<String> tags,
        String setting,
        int suggestedStayMinutes,
        Integer estimatedFeePerPersonFen,
        List<SourceView> sources
) {
}
