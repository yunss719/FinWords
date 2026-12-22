package com.finwords.macro.model;

public record SimulatorFactor(
        String id,              // POLICY_RATE, OIL_SUPPLY, TRADE_TARIFF, LABOR_STRESS, MARKET_FEAR
        String label,
        String indicatorKey,
        String formattedValue,
        String changeLabel,
        int liveShock,          // -100 ~ +100 (최근 60일 변동성 대비 Z-score 정규화)
        String lowLabel,
        String highLabel,
        IndicatorHelp help,
        String asOfDate // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
) {}
