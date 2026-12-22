package com.finwords.macro.model;

import java.util.List;

public record HistoryResponse(
        String key,
        String label,
        String unit,
        String range,
        boolean demo,
        List<IndicatorPoint> points
) {}
