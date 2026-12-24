package com.finwords.macro.model;

import java.util.List;

public record SimulatorFactor(
        String id,              // POLICY_RATE, OIL_SUPPLY, TRADE_TARIFF, LABOR_STRESS, MARKET_FEAR
        String label,
        String indicatorKey,
        String formattedValue,
        String changeLabel,
        int liveShock,          // -100 ~ +100 (최근 60일 변동성 대비 Z-score 정규화)
        int effectiveShock,     // 오래된 주간·월간 자료의 비중을 줄인 점수
        int dailyShock,         // 일간 자료만의 점수 (실제 1D 등락과 비교할 때 사용)
        List<ShockComponent> components,
        String lowLabel,
        String highLabel,
        IndicatorHelp help,
        String asOfDate, // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
        boolean cached,
        String fetchedAt // 마지막 정상 수집 시각 (ISO-8601 KST)
) {}
