package com.finwords.macro.model;

public record IndicatorSnapshot(
        String key,
        String label,
        String category,
        String source,
        double value,
        String formattedValue,
        double changeValue,
        String changeLabel,
        String unit,
        String signal,       // POSITIVE, NEUTRAL, WARNING, RISK
        String signalText,
        int percentile1Y,    // 0 ~ 100
        String description,
        String updatedAt,
        boolean demo,
        IndicatorHelp help,
        String asOfDate // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
) {}
