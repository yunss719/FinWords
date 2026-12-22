package com.finwords.macro.model;

import java.util.Map;

public record CoupledReaction(
        String id,              // LIQUIDITY, REAL_YIELD, INFLATION, USD_FX, CREDIT_RISK, RISK_APPETITE
        String label,
        String indicatorKey,
        String formattedValue,
        String changeLabel,
        int liveLevel,          // -100 ~ +100 (실제 최신 지표의 상대 위치)
        String lowLabel,
        String highLabel,
        boolean higherIsRisk,   // true면 상승 시 주의/부담 색상, false면 하락 시 주의
        Map<String, Double> weights, // driverId -> weight
        IndicatorHelp help,
        String asOfDate // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
) {}
