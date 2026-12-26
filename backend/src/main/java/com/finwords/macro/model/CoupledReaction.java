package com.finwords.macro.model;

import java.util.Map;

public record CoupledReaction(
        String id,              // LIQUIDITY, REAL_YIELD, INFLATION, USD_FX, CREDIT_RISK, RISK_APPETITE
        String label,
        String indicatorKey,
        String formattedValue,
        String changeLabel,
        int percentile1Y,       // 최근 1년 중 위치 (0 ~ 100)
        String signal,          // 절대 위험 기준 (국면 판정과 동일): POSITIVE, NEUTRAL, WARNING, RISK
        String signalText,
        String signalRule,      // 절대 기준 설명
        String changeDirection, // UP, DOWN, FLAT(평소보다 작은 변화)
        String statusText,      // 위치 x 방향 상태 배지
        String lowLabel,
        String highLabel,
        boolean higherIsRisk,   // true면 상승 시 주의/부담 색상, false면 하락 시 주의
        Map<String, Double> weights, // driverId -> weight
        IndicatorHelp help,
        String asOfDate, // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
        boolean cached,
        String fetchedAt // 마지막 정상 수집 시각 (ISO-8601 KST)
) {}
