package com.finwords.macro.model;

import java.util.Map;

public record ThemeImpactItem(
        String id,
        String group,           // GICS or THEME
        String name,
        String ticker,
        String formattedPrice,
        double change1DPct,
        String change1DLabel,
        double ma20GapPct,
        Map<String, Double> weights, // driverId or reactionId -> sensitivity (-1.0 ~ +1.0)
        IndicatorHelp help,
        boolean demo
) {}
