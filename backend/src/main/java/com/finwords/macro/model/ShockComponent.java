package com.finwords.macro.model;

/** 원인 점수를 만든 자료 하나. 오래된 주간·월간 자료는 decayWeight만큼만 반영됩니다. */
public record ShockComponent(
        String indicatorKey,
        String label,
        String cadence,           // 일간, 주간, 월간
        String asOfDate,          // 마지막 관측일 (yyyy-MM-dd), 샘플 데이터면 null
        Integer daysSinceRelease, // 발표 후 지난 날짜 (추정), 샘플 데이터면 null
        double decayWeight,       // 0 ~ 1 (1이면 축소 없음)
        double rawScore,          // 축소 전 점수
        double effectiveScore,    // 축소 후 점수
        String excludedReason     // 점수를 0으로 두고 계산에서 뺀 이유 ("미수집", "월물 교체"), 반영했으면 null
) {}
