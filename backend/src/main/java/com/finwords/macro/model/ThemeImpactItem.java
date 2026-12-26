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
        String changePeriod,    // 비교 기간. 정상이면 "1D", 중간 거래일이 빠졌으면 "12/22 대비"
        double ma20GapPct,
        Map<String, Double> weights, // driverId or reactionId -> sensitivity (-1.0 ~ +1.0)
        IndicatorHelp help,
        boolean demo,
        String asOfDate, // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
        boolean cached,
        String fetchedAt // 마지막 정상 수집 시각 (ISO-8601 KST)
) {}
