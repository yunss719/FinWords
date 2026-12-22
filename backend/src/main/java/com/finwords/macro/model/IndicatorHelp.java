package com.finwords.macro.model;

import java.util.List;

public record IndicatorHelp(
        String title,
        String summary,
        String whenHigh,
        String whenLow,
        List<String> causalLinks,
        String stockImpact
) {}
