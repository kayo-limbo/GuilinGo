package com.guilingo.catalog;

import java.util.List;

public record CultureView(
        String id,
        String theme,
        String title,
        String summary,
        String story,
        String experience,
        Object image,
        List<String> placeIds,
        List<SourceView> sources,
        String checkedOn
) {
}
