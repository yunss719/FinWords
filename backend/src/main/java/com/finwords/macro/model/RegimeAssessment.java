package com.finwords.macro.model;

import java.util.List;

public record RegimeAssessment(
        String code,          // GOLDILOCKS, REFLATION, STAGFLATION_WATCH, RECESSION_RISK, INSUFFICIENT_DATA
        String title,
        String summary,
        String tone,          // POSITIVE, WARNING, RISK, NEUTRAL
        int riskScore,        // 0 (안정) ~ 100 (경계)
        List<String> keyDrivers,
        int coveragePct       // 판정에 쓰는 지표 중 실제로 수집한 비중 (가중치 기준, 0 ~ 100)
) {}
